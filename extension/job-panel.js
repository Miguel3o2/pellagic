/**
 * The in-page job panel.
 *
 * <p>On a job board or an ATS the panel listens for a click on a job card. Only
 * after that click does it read the visible posting through PelagicCapture. It
 * never crawls, follows a link, or sends a draft until the person presses
 * Save. On a single posting it shows a small Pelagic launcher; the full panel
 * opens from that launcher, from a card click, or from the toolbar.
 */
(() => {
  'use strict';

  if (globalThis.PelagicJobPanelInstalled) {
    return;
  }
  globalThis.PelagicJobPanelInstalled = true;

  const CORE = globalThis.PelagicPanelCore;
  const CAPTURE = globalThis.PelagicCapture;
  if (!CORE || !CAPTURE) {
    return;
  }

  const HOST_ID = 'pelagic-job-panel-root';
  const host = document.createElement('div');
  host.id = HOST_ID;
  host.style.cssText = 'all: initial; position: fixed; inset: 0; z-index: 2147483647; pointer-events: none; display: block;';

  const shadow = host.attachShadow({ mode: 'open' });
  const style = document.createElement('style');
  style.textContent = `
    :host { all: initial; }
    *, *::before, *::after { box-sizing: border-box; }
    .pelagic-root {
      position: fixed;
      inset: 0;
      z-index: 2147483647;
      pointer-events: none;
      color: #eaf4fb;
      font-family: "Plus Jakarta Sans", ui-sans-serif, system-ui, -apple-system, "Segoe UI", sans-serif;
      -webkit-font-smoothing: antialiased;
    }
    .wrap {
      position: fixed;
      right: 18px;
      bottom: 18px;
      pointer-events: auto;
    }
    .card {
      width: 348px;
      max-width: calc(100vw - 28px);
      max-height: min(640px, calc(100vh - 36px));
      overflow: auto;
      background: #0a1620;
      border: 1px solid rgba(255, 255, 255, 0.14);
      border-radius: 16px;
      box-shadow: 0 24px 60px rgba(4, 12, 20, 0.42), inset 0 1px 0 rgba(255, 255, 255, 0.05);
    }
    .head {
      display: flex;
      align-items: center;
      justify-content: space-between;
      padding: 12px 14px;
      border-bottom: 1px solid rgba(255, 255, 255, 0.1);
    }
    .brand { display: flex; align-items: center; gap: 8px; }
    .mark {
      display: grid;
      place-items: center;
      width: 24px;
      height: 24px;
      border-radius: 6px;
      background: #f2a33c;
      color: #0a1620;
      font-weight: 800;
      font-family: "Syne", "Plus Jakarta Sans", system-ui, sans-serif;
      font-size: 13px;
    }
    .wordmark { font-size: 14px; font-weight: 700; letter-spacing: -0.01em; }
    .icon {
      appearance: none;
      border: 0;
      background: transparent;
      color: #9db9c8;
      font: inherit;
      font-size: 22px;
      line-height: 1;
      padding: 0 2px;
      cursor: pointer;
    }
    .icon:hover { color: #ffffff; }
    .body { display: flex; flex-direction: column; gap: 8px; padding: 14px; }
    .eyebrow {
      color: #f2a33c;
      font-size: 10px;
      font-weight: 700;
      letter-spacing: 0.12em;
      text-transform: uppercase;
    }
    .title {
      margin: 0;
      font-size: 18px;
      line-height: 1.2;
      font-weight: 700;
      letter-spacing: -0.02em;
    }
    .company { margin: 0; color: #c7dce8; font-size: 13px; line-height: 1.35; }
    .location { margin: 0; color: #8fb0c2; font-size: 12px; line-height: 1.35; }
    .badges { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 2px; }
    .badge {
      display: inline-flex;
      align-items: center;
      padding: 3px 7px;
      border: 1px solid rgba(255, 255, 255, 0.14);
      border-radius: 999px;
      background: rgba(255, 255, 255, 0.05);
      color: #c7dce8;
      font-size: 10px;
      font-weight: 600;
      line-height: 1.4;
    }
    .badge.source {
      border-color: rgba(51, 182, 214, 0.35);
      background: rgba(51, 182, 214, 0.12);
      color: #9fe3f2;
    }
    .badge.easy { border-color: #f2a33c; background: #f2a33c; color: #0a1620; }
    .badge.muted { color: #8fb0c2; }
    .hint { margin: 2px 0 0; color: #8fb0c2; font-size: 11px; line-height: 1.4; }
    .actions { display: flex; gap: 8px; margin-top: 6px; }
    .primary, .secondary {
      appearance: none;
      border-radius: 8px;
      padding: 9px 12px;
      font: inherit;
      font-size: 12px;
      font-weight: 700;
      cursor: pointer;
    }
    .primary { flex: 1; border: 1px solid #f2a33c; background: #f2a33c; color: #0a1620; }
    .primary:hover { background: #ffb85c; }
    .primary:disabled { cursor: not-allowed; opacity: 0.55; }
    .secondary { border: 1px solid rgba(255, 255, 255, 0.2); background: transparent; color: #eaf4fb; }
    .secondary:hover { border-color: rgba(255, 255, 255, 0.4); }
    .status { margin: 2px 0 0; color: #8fb0c2; font-size: 11px; line-height: 1.4; }
    .status.good { color: #65d6a4; }
    .status.warn { color: #f2c36b; }
    .status.bad { color: #ff9b96; }
    .foot {
      display: flex;
      align-items: flex-start;
      flex-wrap: wrap;
      gap: 8px;
      margin-top: 4px;
      padding-top: 8px;
      border-top: 1px solid rgba(255, 255, 255, 0.08);
    }
    .link {
      appearance: none;
      border: 0;
      background: none;
      padding: 0;
      color: #9fe3f2;
      font: inherit;
      font-size: 11px;
      text-decoration: underline;
      text-underline-offset: 2px;
      cursor: pointer;
    }
    .privacy { flex: 1; min-width: 180px; color: #6f8fa1; font-size: 10px; line-height: 1.35; }
    .launcher {
      appearance: none;
      display: flex;
      align-items: center;
      gap: 8px;
      padding: 8px 12px 8px 8px;
      border: 1px solid rgba(255, 255, 255, 0.16);
      border-radius: 999px;
      background: #0a1620;
      color: #eaf4fb;
      box-shadow: 0 10px 30px rgba(4, 12, 20, 0.3);
      font: inherit;
      cursor: pointer;
    }
    .launcher:hover { border-color: #f2a33c; }
    .launcher .mark { width: 22px; height: 22px; border-radius: 999px; }
    .launcher-label { font-size: 12px; font-weight: 700; }
    .launcher-sub { font-size: 10px; color: #8fb0c2; }
    @media (max-width: 520px) {
      .wrap { right: 8px; left: 8px; bottom: 8px; }
      .card { width: auto; max-width: none; }
    }
  `;

  const root = document.createElement('div');
  root.className = 'pelagic-root';
  shadow.append(style, root);
  (document.documentElement || document.body).appendChild(host);

  const state = {
    mode: 'hidden',
    job: null,
    key: '',
    connected: null,
    siteUrl: '',
    saving: false,
    saved: false,
    result: null,
    error: '',
  };

  let dismissedKey = '';
  let timers = [];

  function send(type, extra) {
    return new Promise((resolve) => {
      try {
        chrome.runtime.sendMessage({ type, ...(extra || {}) }, (response) => {
          if (chrome.runtime.lastError) {
            resolve({ ok: false, error: chrome.runtime.lastError.message });
            return;
          }
          resolve(response || { ok: false, error: 'No reply from Pelagic.' });
        });
      } catch (error) {
        resolve({ ok: false, error: error.message || 'The Pelagic extension was reloaded. Refresh this page.' });
      }
    });
  }

  function element(tag, className, text) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined && text !== null) node.textContent = text;
    return node;
  }

  function badge(parent, text, tone) {
    parent.append(element('span', 'badge' + (tone ? ' ' + tone : ''), text));
  }

  function extractJob() {
    try {
      return CORE.cleanJob(CAPTURE.extract());
    } catch {
      return null;
    }
  }

  function clearTimers() {
    for (const timer of timers) clearTimeout(timer);
    timers = [];
  }

  function loadConnection() {
    send('pelagic:panelState').then((reply) => {
      state.connected = Boolean(reply.ok && reply.value && reply.value.connected);
      state.siteUrl = (reply.ok && reply.value && reply.value.siteUrl) || '';
      if (state.mode === 'panel' || state.mode === 'empty') render();
    });
  }

  function setJob(job) {
    state.job = job;
    state.key = CORE.jobKey(job);
    state.mode = 'panel';
    state.saved = false;
    state.result = null;
    state.error = '';
    render();
    loadConnection();
  }

  function showLauncher() {
    if (state.mode === 'panel' && state.job) return;
    state.mode = 'launcher';
    render();
  }

  function hide() {
    state.mode = 'hidden';
    render();
  }

  function closePanel() {
    dismissedKey = state.key || dismissedKey;
    if (CORE.isJobDetailUrl(location.href)) {
      showLauncher();
    } else {
      hide();
    }
  }

  function detect(fromJobClick) {
    if (document.visibilityState === 'hidden') return;
    const job = extractJob();
    if (!CORE.isPlausibleJob(job)) return;
    const key = CORE.jobKey(job);
    if (!key || key === dismissedKey) return;
    if (state.mode === 'panel' && state.key === key) return;
    if (!fromJobClick && !CORE.isJobDetailUrl(location.href)) return;
    setJob(job);
  }

  function scheduleDetection() {
    clearTimers();
    for (const delay of [300, 900, 1700]) {
      timers.push(setTimeout(() => detect(true), delay));
    }
  }

  function forceShow() {
    clearTimers();
    const job = extractJob();
    if (CORE.isPlausibleJob(job)) {
      dismissedKey = '';
      setJob(job);
      return;
    }
    state.mode = 'empty';
    state.job = null;
    state.key = '';
    state.error = '';
    state.saved = false;
    state.result = null;
    render();
    loadConnection();
  }

  function refreshPanel() {
    const job = extractJob();
    if (CORE.isPlausibleJob(job)) {
      dismissedKey = '';
      setJob(job);
      return;
    }
    state.mode = 'empty';
    state.job = null;
    state.key = '';
    state.error = '';
    state.saved = false;
    state.result = null;
    render();
  }

  function openTracker() {
    send('pelagic:openPath', { path: '/tracker' }).then((reply) => {
      if (!reply.ok) {
        state.error = reply.error || 'The tracker could not be opened.';
        render();
      }
    });
  }

  function saveJob() {
    if (state.saving || state.saved || !state.job || state.connected !== true) return;
    state.saving = true;
    state.error = '';
    render();
    send('pelagic:saveCapturedJob', { job: state.job }).then((reply) => {
      state.saving = false;
      if (reply.ok) {
        state.saved = true;
        state.result = reply.value || {};
      } else {
        state.error = reply.error || 'The role could not be saved.';
        if (/connect this browser|session has ended|sign in again/i.test(state.error)) {
          state.connected = false;
        }
      }
      render();
    });
  }

  function renderLauncher() {
    const wrap = element('div', 'wrap');
    const launcher = element('button', 'launcher');
    launcher.type = 'button';
    launcher.dataset.pelagic = 'launcher';
    launcher.setAttribute('aria-label', 'Open the Pelagic job panel');
    launcher.append(
      element('span', 'mark', 'P'),
      element('span', 'launcher-label', 'Pelagic'),
      element('span', 'launcher-sub', 'save this job')
    );
    launcher.addEventListener('click', () => {
      dismissedKey = '';
      const job = extractJob();
      if (CORE.isPlausibleJob(job)) {
        setJob(job);
        return;
      }
      const sub = launcher.querySelector('.launcher-sub');
      if (sub) sub.textContent = 'Open a job first';
      setTimeout(showLauncher, 1800);
    });
    wrap.append(launcher);
    root.replaceChildren(wrap);
  }

  function renderEmpty() {
    const wrap = element('div', 'wrap');
    const card = element('section', 'card');
    card.setAttribute('role', 'dialog');
    card.setAttribute('aria-label', 'Pelagic job panel');
    const head = element('div', 'head');
    const brand = element('div', 'brand');
    brand.append(element('span', 'mark', 'P'), element('span', 'wordmark', 'Pelagic'));
    const close = element('button', 'icon', '\u00d7');
    close.type = 'button';
    close.dataset.pelagic = 'close';
    close.setAttribute('aria-label', 'Close Pelagic panel');
    close.addEventListener('click', closePanel);
    head.append(brand, close);
    card.append(head);

    const body = element('div', 'body');
    body.append(element('div', 'eyebrow', 'Job details'));
    body.append(element('h2', 'title', 'No job details found'));
    body.append(element('p', 'hint', 'Open the posting itself, then press Refresh. The panel reads only the page in front of you.'));
    const actions = element('div', 'actions');
    const refresh = element('button', 'primary', 'Refresh');
    refresh.type = 'button';
    refresh.dataset.pelagic = 'refresh';
    refresh.addEventListener('click', refreshPanel);
    const open = element('button', 'secondary', 'Open Pelagic');
    open.type = 'button';
    open.dataset.pelagic = 'open';
    open.addEventListener('click', openTracker);
    actions.append(refresh, open);
    body.append(actions);
    body.append(element('p', 'privacy', 'Nothing is sent until you press Save.'));
    card.append(body);
    wrap.append(card);
    root.replaceChildren(wrap);
  }

  function renderPanel() {
    const job = state.job;
    if (!job) {
      renderEmpty();
      return;
    }

    const wrap = element('div', 'wrap');
    const card = element('section', 'card');
    card.setAttribute('role', 'dialog');
    card.setAttribute('aria-label', 'Pelagic job panel');
    const head = element('div', 'head');
    const brand = element('div', 'brand');
    brand.append(element('span', 'mark', 'P'), element('span', 'wordmark', 'Pelagic'));
    const close = element('button', 'icon', '\u00d7');
    close.type = 'button';
    close.dataset.pelagic = 'close';
    close.setAttribute('aria-label', 'Close Pelagic panel');
    close.addEventListener('click', closePanel);
    head.append(brand, close);
    card.append(head);

    const body = element('div', 'body');
    body.append(element('div', 'eyebrow', 'Job details'));
    const title = element('h2', 'title', job.jobTitle || job.company || 'Job details');
    title.dataset.pelagic = 'title';
    body.append(title);
    if (job.company) {
      const company = element('p', 'company', job.company);
      company.dataset.pelagic = 'company';
      body.append(company);
    }
    if (job.location) body.append(element('p', 'location', job.location));

    const badges = element('div', 'badges');
    badge(badges, CORE.sourceLabel(job.source, location.hostname), 'source');
    if (job.easyApply) badge(badges, 'Easy apply', 'easy');
    if (job.postedAt) badge(badges, 'Posted ' + job.postedAt, 'muted');
    body.append(badges);

    if (job.easyApply) {
      body.append(element('p', 'hint', 'Easy apply is a label only. Pelagic does not submit on third-party boards.'));
    }

    const actions = element('div', 'actions');
    const save = element('button', 'primary',
      state.saving ? 'Saving\u2026' : state.saved ? 'Saved to tracker' : 'Save to tracker');
    save.type = 'button';
    save.dataset.pelagic = 'save';
    save.disabled = state.saving || state.saved || state.connected !== true;
    save.addEventListener('click', saveJob);
    const open = element('button', 'secondary', state.saved ? 'Open tracker' : 'Open Pelagic');
    open.type = 'button';
    open.dataset.pelagic = 'open';
    open.addEventListener('click', openTracker);
    actions.append(save, open);
    body.append(actions);

    if (state.connected === null) {
      body.append(element('p', 'status', 'Checking your Pelagic connection\u2026'));
    } else if (state.connected === false && !state.error) {
      body.append(element('p', 'status warn', 'Connect Pelagic from the toolbar to save this role.'));
    }
    if (state.error) body.append(element('p', 'status bad', state.error));
    if (state.saved) {
      const saved = element('p', 'status good',
        state.result && state.result.updated ? 'Updated in your tracker.' : 'Saved to your tracker.');
      saved.dataset.pelagic = 'status';
      body.append(saved);
    }

    const foot = element('div', 'foot');
    const refresh = element('button', 'link', 'Refresh details');
    refresh.type = 'button';
    refresh.dataset.pelagic = 'refresh';
    refresh.addEventListener('click', refreshPanel);
    foot.append(refresh, element('span', 'privacy',
      'Reads this page only after you click. Nothing is sent until you press Save.'));
    body.append(foot);

    card.append(body);
    wrap.append(card);
    root.replaceChildren(wrap);
  }

  function render() {
    if (state.mode === 'launcher') {
      renderLauncher();
    } else if (state.mode === 'panel') {
      renderPanel();
    } else if (state.mode === 'empty') {
      renderEmpty();
    } else {
      root.replaceChildren();
    }
  }

  document.addEventListener('click', (event) => {
    if (event.button !== 0) return;
    const path = event.composedPath ? event.composedPath() : [];
    if (path.includes(host)) return;
    const target = event.target;
    if (!(target instanceof Element)) return;
    if (target.closest('#' + HOST_ID)) return;

    const card = target.closest(CORE.JOB_CARD_SELECTOR);
    const link = card ? null : target.closest('a[href]');
    const explicit = Boolean(card || (link && CORE.isJobLink(link.href)));
    if (!explicit && !CORE.isJobDetailUrl(location.href)) return;

    // A new card or posting link is a new request, even when the same job was
    // closed a moment ago. A stray click on a posting page does not reopen it.
    if (explicit) dismissedKey = '';
    scheduleDetection();
  }, true);

  window.addEventListener('popstate', () => {
    if (CORE.isJobDetailUrl(location.href)) showLauncher();
    else hide();
  });
  window.addEventListener('hashchange', () => {
    if (CORE.isJobDetailUrl(location.href)) showLauncher();
    else hide();
  });

  chrome.runtime.onMessage.addListener((message, sender, sendResponse) => {
    if (message && message.type === 'pelagic:pingPanel') {
      sendResponse({ ok: true });
      return false;
    }
    if (message && message.type === 'pelagic:showPanel') {
      forceShow();
      sendResponse({ ok: true });
      return false;
    }
    return false;
  });

  if (CORE.isJobDetailUrl(location.href)) {
    setTimeout(showLauncher, 500);
  }
})();
