/**
 * The service worker: claim one prepared application, open the employer's real
 * form, let the injected filler do the typing, then report what happened.
 *
 * It runs on a one-minute alarm. A task is claimed under a ten-minute lease on
 * the server, so a browser that closes mid-form does not strand it: the sweep
 * puts it back.
 *
 * There is no credential store here and no CAPTCHA code. The extension uses the
 * session already signed in on the Pelagic site, and a challenge is a reason to
 * stop and bring the tab forward, not something to defeat.
 */
'use strict';

const ALARM = 'pelagic-tick';
const CONTEXT_MENU = 'pelagic-show-panel';
const DEFAULT_API = 'http://localhost:8080';
const DEFAULT_SITE = 'http://localhost:5173';
const SUBMISSION_TEXT = /(thank you for applying|application (was |has been )?(submitted|received)|we('| ha)ve received your application|your application (has been|was) (received|submitted))/;
const SUBMISSION_URL = /(thank-you|thank_you|confirmation|applied|submitted)/;

let ticking = false;

/* ------------------------------------------------------------------ config */

async function config() {
  const stored = await chrome.storage.local.get(['apiBase', 'siteUrl']);
  return {
    apiBase: (stored.apiBase || DEFAULT_API).replace(/\/+$/, ''),
    siteUrl: (stored.siteUrl || DEFAULT_SITE).replace(/\/+$/, ''),
  };
}

async function token() {
  const stored = await chrome.storage.session.get('token');
  return stored.token || null;
}

async function sessionValue(key) {
  const stored = await chrome.storage.session.get(key);
  return stored[key] || null;
}

/**
 * A blocked flag is a pause, not a tombstone. If the person closed the tab, the
 * form is no longer waiting for them, so the next tick should be allowed to run.
 */
async function liveBlocked() {
  const blocked = await sessionValue('blocked');
  if (!blocked) {
    return null;
  }
  const tab = await chrome.tabs.get(blocked.tabId).catch(() => null);
  if (!tab) {
    await chrome.storage.session.remove('blocked');
    return null;
  }
  return blocked;
}

async function setStatus(value) {
  await chrome.storage.session.set({ lastResult: { ...value, at: Date.now() } });
}

function authError(message) {
  const error = new Error(message || 'Your Pelagic session has ended. Open the site and sign in again.');
  error.code = 'AUTH';
  return error;
}

/* --------------------------------------------------------------------- api */

async function api(path, authToken, init = {}) {
  const { apiBase } = await config();
  const headers = { ...(init.headers || {}) };
  if (authToken) {
    headers.Authorization = `Bearer ${authToken}`;
  }
  if (init.body) {
    headers['Content-Type'] = 'application/json';
  }
  const response = await fetch(apiBase + path, { ...init, headers });
  if (response.status === 401) {
    throw authError();
  }
  if (response.status === 204) {
    return null;
  }
  const data = await response.json().catch(() => ({}));
  if (!response.ok) {
    const error = new Error(data.message || data.error || `Request failed (${response.status})`);
    error.status = response.status;
    throw error;
  }
  return data;
}

async function resumePdf(authToken, packet) {
  const { apiBase } = await config();
  const response = await fetch(apiBase + '/api/generate-pdf', {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${authToken}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({
      resumeText: packet.resumeContent,
      resumeName: packet.resumeName || 'resume.pdf',
    }),
  });
  if (response.status === 401) {
    throw authError();
  }
  if (!response.ok) {
    throw new Error('The résumé PDF could not be generated.');
  }
  return toBase64(await response.arrayBuffer());
}

function toBase64(buffer) {
  const bytes = new Uint8Array(buffer);
  let binary = '';
  const chunk = 0x8000;
  for (let index = 0; index < bytes.length; index += chunk) {
    binary += String.fromCharCode.apply(null, bytes.subarray(index, index + chunk));
  }
  return btoa(binary);
}

/* ------------------------------------------------------------------- tabs */

function delay(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

function waitForComplete(tabId, timeoutMs) {
  return new Promise((resolve) => {
    let done = false;
    const finish = () => {
      if (done) {
        return;
      }
      done = true;
      chrome.tabs.onUpdated.removeListener(listener);
      clearTimeout(timer);
      resolve();
    };
    const listener = (id, info) => {
      if (id === tabId && info.status === 'complete') {
        finish();
      }
    };
    chrome.tabs.onUpdated.addListener(listener);
    const timer = setTimeout(finish, timeoutMs);
    chrome.tabs.get(tabId).then((tab) => {
      if (tab && tab.status === 'complete') {
        finish();
      }
    }).catch(finish);
  });
}

async function close(tabId) {
  try {
    await chrome.tabs.remove(tabId);
  } catch {
    // The tab is already gone; nothing to clean up.
  }
}

async function confirmSubmission(tabId, baseline) {
  const beforeText = ((baseline && baseline.text) || '').toLowerCase();
  const before = {
    textConfirmed: SUBMISSION_TEXT.test(beforeText),
    url: ((baseline && baseline.url) || '').toLowerCase(),
  };
  await delay(1500);
  await waitForComplete(tabId, 15000);
  const [injected] = await chrome.scripting.executeScript({
    target: { tabId },
    func: (textSource, urlSource, beforeSubmit) => {
      const text = (document.body && document.body.innerText ? document.body.innerText : '').toLowerCase();
      const url = location.href.toLowerCase();
      const textPattern = new RegExp(textSource);
      const urlPattern = new RegExp(urlSource);
      // A success line that was already on the page before the click is not
      // evidence of this submission. A confirmation URL has to be a new URL,
      // not the application page's own path happening to contain "applied".
      const confirmed = (textPattern.test(text) && !beforeSubmit.textConfirmed)
        || (url !== beforeSubmit.url && urlPattern.test(url));
      const alerts = Array.from(document.querySelectorAll('[role="alert"], [aria-invalid="true"], .error, .alert-danger, .text-danger'))
        .filter((el) => el && el.offsetParent !== null)
        .map((el) => (el.innerText || el.textContent || '').trim())
        .filter(Boolean);
      return { confirmed, alerts };
    },
    args: [SUBMISSION_TEXT.source, SUBMISSION_URL.source, before],
  });
  const result = injected.result || {};
  if (result.alerts && result.alerts.length) {
    return { ok: false, reason: String(result.alerts[0]).slice(0, 300) };
  }
  if (result.confirmed) {
    return { ok: true };
  }
  return {
    ok: false,
    reason: 'The submit was clicked but no new confirmation appeared. Check the site before retrying.',
  };
}

/* ------------------------------------------------------------------- work */

async function report(authToken, taskId, outcome, reason) {
  const init = { method: 'POST' };
  if (outcome !== 'submitted') {
    init.body = JSON.stringify({ reason: reason || 'The form could not be completed.' });
  }
  return api(`/api/automation/tasks/${taskId}/${outcome}`, authToken, init);
}

async function focusBlocked(tabId, taskId, reason) {
  await chrome.storage.session.set({ blocked: { tabId, taskId, reason, at: Date.now() } });
  try {
    await chrome.tabs.update(tabId, { active: true });
  } catch {
    // The tab may have been closed by the person; the flag is still useful.
  }
  await setStatus({ kind: 'attention', text: reason, taskId });
}

async function runTask(authToken, claimed, profile) {
  const task = claimed.task;
  const packet = claimed.application.packet;
  let tab = null;
  try {
    if (!packet.jobUrl) {
      throw new Error('The application packet has no job link.');
    }
    await setStatus({ kind: 'working', text: `Filling ${packet.jobTitle} at ${packet.company}.`, taskId: task.id });
    tab = await chrome.tabs.create({ url: packet.jobUrl, active: false });
    await waitForComplete(tab.id, 30000);

    const resumeBase64 = await resumePdf(authToken, packet);
    await chrome.scripting.executeScript({ target: { tabId: tab.id }, files: ['filler.js'] });
    const [injected] = await chrome.scripting.executeScript({
      target: { tabId: tab.id },
      func: (context) => globalThis.PelagicFiller.run(context),
      args: [{
        packet,
        profile,
        resumeBase64,
        resumeName: packet.resumeName || 'resume.pdf',
      }],
    });
    const outcome = injected.result || { status: 'failed', reason: 'The form filler did not answer.' };

    if (outcome.status === 'clicked') {
      const check = await confirmSubmission(tab.id, outcome.beforeSubmit);
      if (check.ok) {
        await report(authToken, task.id, 'submitted');
        await close(tab.id);
        await setStatus({
          kind: 'submitted',
          text: `Sent ${packet.jobTitle} at ${packet.company}.`,
          taskId: task.id,
        });
      } else {
        await report(authToken, task.id, 'blocked', check.reason);
        await focusBlocked(tab.id, task.id, check.reason);
      }
      return;
    }

    if (outcome.status === 'blocked') {
      await report(authToken, task.id, 'blocked', outcome.reason);
      await focusBlocked(tab.id, task.id, outcome.reason);
      return;
    }

    const reason = outcome.reason || 'The form could not be completed.';
    await report(authToken, task.id, 'failed', reason);
    await close(tab.id);
    await setStatus({ kind: 'failed', text: reason, taskId: task.id });
  } catch (error) {
    if (tab) {
      await close(tab.id);
    }
    if (error.code === 'AUTH') {
      throw error;
    }
    const reason = 'The extension could not complete the form: ' + error.message;
    await report(authToken, task.id, 'failed', reason).catch(() => {});
    await setStatus({ kind: 'error', text: reason, taskId: task.id });
  }
}

async function tick() {
  if (ticking) {
    return;
  }
  ticking = true;
  try {
    const authToken = await token();
    if (!authToken) {
      await setStatus({ kind: 'auth', text: 'Connect this browser to your Pelagic account.' });
      return;
    }
    const blocked = await liveBlocked();
    if (blocked) {
      await setStatus({ kind: 'attention', text: blocked.reason, taskId: blocked.taskId });
      return;
    }

    const subscription = await api('/api/subscription', authToken);
    if (!subscription.automationEnabled) {
      await setStatus({ kind: 'off', text: 'Automation is off for this account.' });
      return;
    }
    const profile = await api('/api/application-profile', authToken);
    if (!profile.complete) {
      await setStatus({
        kind: 'profile',
        text: 'The application answers are incomplete.',
        missing: profile.missing,
      });
      return;
    }

    const claimed = await api('/api/automation/tasks/claim', authToken, { method: 'POST' });
    if (!claimed) {
      await setStatus({
        kind: 'idle',
        text: 'Nothing is waiting to be sent.',
        remaining: subscription.remaining,
      });
      return;
    }
    await runTask(authToken, claimed, profile);
  } catch (error) {
    if (error.code === 'AUTH') {
      await chrome.storage.session.remove('token');
    }
    await setStatus({ kind: 'error', text: error.message });
  } finally {
    ticking = false;
  }
}

/* ---------------------------------------------------------------- connect */

async function siteTabPattern() {
  const { siteUrl } = await config();
  try {
    return new URL(siteUrl).origin + '/*';
  } catch {
    return DEFAULT_SITE + '/*';
  }
}

async function connect() {
  const { siteUrl } = await config();
  const pattern = await siteTabPattern();
  const tabs = await chrome.tabs.query({ url: pattern });
  let tab = tabs[0] || null;
  if (!tab) {
    tab = await chrome.tabs.create({ url: siteUrl, active: true });
    await waitForComplete(tab.id, 20000);
  }

  const [injected] = await chrome.scripting.executeScript({
    target: { tabId: tab.id },
    func: () => localStorage.getItem('token'),
  });
  const found = injected.result;
  if (!found) {
    throw new Error('Sign in on the Pelagic site in this tab, then press Connect again.');
  }
  const account = await api('/api/auth/me', found);
  await chrome.storage.session.set({ token: found });
  return account;
}

/* ---------------------------------------------------------------- capture */

function cleanCapturedJob(job) {
  if (!job || typeof job !== 'object') return null;
  const text = (value, max) => {
    const clean = String(value == null ? '' : value).replace(/\s+/g, ' ').trim();
    return clean ? clean.slice(0, max) : '';
  };
  const jobTitle = text(job.jobTitle, 255);
  const company = text(job.company, 255);
  if (!jobTitle && !company) return null;
  const postedAt = /^\d{4}-\d{2}-\d{2}$/.test(String(job.postedAt || ''))
    ? String(job.postedAt)
    : undefined;
  return {
    jobTitle: jobTitle || undefined,
    company: company || undefined,
    location: text(job.location, 255) || undefined,
    jobUrl: text(job.jobUrl, 1024) || undefined,
    jobDescription: text(job.jobDescription, 100000) || undefined,
    source: text(job.source, 32) || 'CAPTURED',
    easyApply: Boolean(job.easyApply),
    postedAt,
  };
}

async function saveCapturedJob(job) {
  const authToken = await token();
  if (!authToken) {
    throw new Error('Connect this browser first.');
  }
  const clean = cleanCapturedJob(job);
  if (!clean) {
    throw new Error('Could not find a job title or company on this page. Open the posting itself and try again.');
  }

  const result = await api('/api/tracker/import', authToken, {
    method: 'POST',
    body: JSON.stringify({
      source: clean.source || 'CAPTURED',
      jobs: [clean],
    }),
  });
  if (!result.created && !result.updated) {
    const reason = (result.errors && result.errors[0]) || 'The role could not be saved.';
    throw new Error(reason);
  }

  await setStatus({
    kind: 'captured',
    text: `Saved ${clean.jobTitle || clean.company} to the tracker.`,
  });
  return { ...result, job: clean };
}

async function captureJob() {
  if (!(await token())) {
    throw new Error('Connect this browser first.');
  }
  const [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
  if (!tab || !tab.id || !/^https?:/i.test(tab.url || '')) {
    throw new Error('Open a job posting in this tab first.');
  }

  await chrome.scripting.executeScript({ target: { tabId: tab.id }, files: ['capture.js'] });
  const [injected] = await chrome.scripting.executeScript({
    target: { tabId: tab.id },
    func: () => globalThis.PelagicCapture.extract(),
  });
  return saveCapturedJob(injected.result || {});
}

/* -------------------------------------------------------------- job panel */

async function panelState() {
  const { siteUrl } = await config();
  return { connected: Boolean(await token()), siteUrl };
}

async function openPath(path) {
  const { siteUrl } = await config();
  const value = String(path || '');
  if (!value.startsWith('/') || value.startsWith('//')) {
    throw new Error('That is not a Pelagic page.');
  }
  const tab = await chrome.tabs.create({ url: siteUrl.replace(/\/$/, '') + value, active: true });
  return { tabId: tab.id, url: tab.url };
}

async function ensurePanelScripts(tabId) {
  try {
    const reply = await chrome.tabs.sendMessage(tabId, { type: 'pelagic:pingPanel' });
    if (reply && reply.ok) return;
  } catch {
    // No panel yet on this page; inject the content scripts on demand.
  }
  await chrome.scripting.executeScript({
    target: { tabId },
    files: ['capture.js', 'panel-core.js', 'job-panel.js'],
  });
}

async function showPanelInTab(tabId) {
  await ensurePanelScripts(tabId);
  await chrome.tabs.sendMessage(tabId, { type: 'pelagic:showPanel' });
  return true;
}

async function showPanel() {
  const [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
  if (!tab || !tab.id || !/^https?:/i.test(tab.url || '')) {
    throw new Error('Open a job posting in this tab first.');
  }
  return showPanelInTab(tab.id);
}

/* --------------------------------------------------------------- snapshot */

async function snapshot() {
  const authToken = await token();
  const result = {
    token: Boolean(authToken),
    config: await config(),
    account: null,
    subscription: null,
    application: null,
    blocked: await liveBlocked(),
    last: await sessionValue('lastResult'),
    error: null,
  };
  if (!authToken) {
    return result;
  }
  try {
    const [account, subscription, application] = await Promise.all([
      api('/api/auth/me', authToken),
      api('/api/subscription', authToken),
      api('/api/application-profile', authToken),
    ]);
    result.account = account;
    result.subscription = subscription;
    result.application = application;
  } catch (error) {
    if (error.code === 'AUTH') {
      await chrome.storage.session.remove('token');
      result.token = false;
    }
    result.error = error.message;
  }
  return result;
}

/* ---------------------------------------------------------------- messages */

chrome.runtime.onMessage.addListener((message, sender, sendResponse) => {
  const reply = (promise) => {
    promise.then((value) => sendResponse({ ok: true, value })).catch((error) => sendResponse({
      ok: false,
      error: error.message || 'Something went wrong.',
    }));
    return true;
  };

  switch (message && message.type) {
    case 'pelagic:snapshot':
      return reply(snapshot());
    case 'pelagic:connect':
      return reply(connect());
    case 'pelagic:disconnect':
      return reply(chrome.storage.session.remove(['token', 'blocked', 'lastResult']).then(() => true));
    case 'pelagic:run':
      return reply(tick().then(() => snapshot()));
    case 'pelagic:capture':
      return reply(captureJob());
    case 'pelagic:saveCapturedJob':
      return reply(saveCapturedJob(message.job));
    case 'pelagic:panelState':
      return reply(panelState());
    case 'pelagic:openPath':
      return reply(openPath(message.path));
    case 'pelagic:showPanel':
      return reply(showPanel());
    case 'pelagic:toggle':
      return reply((async () => {
        const authToken = await token();
        if (!authToken) {
          throw new Error('Connect this browser first.');
        }
        const subscription = await api('/api/subscription/automation', authToken, {
          method: 'PATCH',
          body: JSON.stringify({ enabled: Boolean(message.enabled) }),
        });
        await setStatus({
          kind: subscription.automationEnabled ? 'idle' : 'off',
          text: subscription.automationEnabled ? 'Automation is on.' : 'Automation is off for this account.',
        });
        return subscription;
      })());
    case 'pelagic:clearBlocked':
      return reply((async () => {
        const blocked = await sessionValue('blocked');
        await chrome.storage.session.remove('blocked');
        if (blocked && blocked.tabId) {
          await close(blocked.tabId);
        }
        return true;
      })());
    case 'pelagic:openBlocked':
      return reply((async () => {
        const blocked = await sessionValue('blocked');
        if (!blocked || !blocked.tabId) {
          throw new Error('There is no form waiting.');
        }
        await chrome.tabs.update(blocked.tabId, { active: true });
        return true;
      })());
    case 'pelagic:saveConfig':
      return reply(chrome.storage.local.set({
        apiBase: String(message.apiBase || DEFAULT_API).replace(/\/+$/, ''),
        siteUrl: String(message.siteUrl || DEFAULT_SITE).replace(/\/+$/, ''),
      }).then(() => config()));
    default:
      return false;
  }
});

/* ----------------------------------------------------------------- alarms */

function ensureAlarm() {
  chrome.alarms.get(ALARM).then((alarm) => {
    if (!alarm) {
      chrome.alarms.create(ALARM, { periodInMinutes: 1 });
    }
  });
}

function ensureContextMenu() {
  chrome.contextMenus.create({
    id: CONTEXT_MENU,
    title: 'Show Pelagic job panel',
    contexts: ['page', 'link'],
  }, () => {
    // The menu already exists after an update; reading lastError clears it.
    void chrome.runtime.lastError;
  });
}

chrome.runtime.onInstalled.addListener(() => {
  ensureAlarm();
  ensureContextMenu();
});
chrome.runtime.onStartup.addListener(() => {
  ensureAlarm();
  ensureContextMenu();
});
chrome.contextMenus.onClicked.addListener((info, tab) => {
  if (info.menuItemId !== CONTEXT_MENU || !tab || !tab.id) return;
  showPanelInTab(tab.id).catch((error) => {
    void setStatus({ kind: 'error', text: error.message });
  });
});
chrome.alarms.onAlarm.addListener((alarm) => {
  if (alarm.name === ALARM) {
    void tick();
  }
});
ensureAlarm();
