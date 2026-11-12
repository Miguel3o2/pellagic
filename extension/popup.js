'use strict';

const app = document.getElementById('app');
const settings = document.getElementById('settings');
const settingsToggle = document.getElementById('settings-toggle');
const settingsClose = document.getElementById('settings-close');
const settingsSave = document.getElementById('settings-save');
const disconnect = document.getElementById('disconnect');
const apiBaseInput = document.getElementById('api-base');
const siteUrlInput = document.getElementById('site-url');
const settingsNote = document.getElementById('settings-note');
const legalLinks = document.querySelectorAll('[data-legal]');

let state = null;
let notice = null;
let busy = false;

function send(type, extra) {
  return new Promise((resolve) => {
    chrome.runtime.sendMessage({ type, ...(extra || {}) }, (response) => {
      if (chrome.runtime.lastError) {
        resolve({ ok: false, error: chrome.runtime.lastError.message });
        return;
      }
      resolve(response || { ok: false, error: 'No reply from the runner.' });
    });
  });
}

function siteBase() {
  return ((state && state.config && state.config.siteUrl) || 'http://localhost:5173').replace(/\/+$/, '');
}

function updateLegalLinks() {
  legalLinks.forEach((link) => {
    link.href = siteBase() + '/' + link.dataset.legal;
  });
}

function node(tag, className, text) {
  const element = document.createElement(tag);
  if (className) {
    element.className = className;
  }
  if (text !== undefined && text !== null) {
    element.textContent = text;
  }
  return element;
}

function button(label, className, onClick) {
  const element = node('button', className || 'btn', label);
  element.type = 'button';
  element.addEventListener('click', onClick);
  return element;
}

function planName(plan) {
  switch (plan) {
    case 'STARTER':
      return 'Starter';
    case 'PRO':
      return 'Pro';
    case 'FREE':
      return 'Free';
    default:
      return plan || 'Free';
  }
}

function note(text, tone) {
  return node('p', 'note' + (tone ? ' ' + tone : ''), text);
}

function noticeElement() {
  if (!notice) return null;
  const wrap = node('div', 'notice-wrap');
  wrap.append(note(notice.text, notice.tone));
  const href = notice.href;
  if (href) {
    wrap.append(button('Open tracker', 'btn ghost sm', () => {
      chrome.tabs.create({ url: href });
    }));
  }
  return wrap;
}

function renderConnect() {
  app.replaceChildren();
  app.append(node('h2', null, 'Connect this browser'));
  app.append(node('p', 'meta', 'The runner uses the sign-in you already have on the Pelagic site. Open the site in this browser and sign in, then connect.'));
  app.append(button('Connect', 'btn signal wide', async () => {
    if (busy) return;
    busy = true;
    const reply = await send('pelagic:connect');
    busy = false;
    notice = reply.ok ? null : { text: reply.error, tone: 'bad' };
    await refresh();
  }));
  if (notice) {
    app.append(noticeElement());
  } else if (state.error) {
    app.append(note(state.error, 'bad'));
  }
}

function renderKnown() {
  app.replaceChildren();

  const account = node('div', 'card');
  const head = node('div', 'row');
  head.style.justifyContent = 'space-between';
  head.append(node('strong', null, state.account ? state.account.email : 'Connected'));
  const tag = node('span', 'tag on', 'connected');
  head.append(tag);
  account.append(head);
  if (state.error) {
    account.append(note(state.error, 'bad'));
  }
  app.append(account);

  const capture = node('div', 'card');
  capture.append(node('strong', null, 'Capture this job'));
  capture.append(node('p', 'meta', 'Open a posting, then save it with its source and easy-apply label. The label is for filtering; you still apply on the original site.'));
  const captureButton = button('Capture this job', 'btn signal wide', async () => {
    if (busy) return;
    busy = true;
    render();
    const reply = await send('pelagic:capture');
    busy = false;
    if (reply.ok) {
      const job = reply.value && reply.value.job;
      const label = (job && (job.jobTitle || job.company)) || 'the role';
      notice = {
        text: `Saved ${label} to the tracker.`,
        tone: 'good',
        href: siteBase() + '/tracker',
      };
    } else {
      notice = { text: reply.error, tone: 'bad' };
    }
    await refresh();
  });
  captureButton.disabled = busy;
  capture.append(captureButton);

  const panelButton = button('Show job panel on this page', 'btn ghost wide', async () => {
    if (busy) return;
    busy = true;
    render();
    const reply = await send('pelagic:showPanel');
    busy = false;
    if (reply.ok) {
      window.close();
      return;
    }
    notice = { text: reply.error, tone: 'bad' };
    await refresh();
  });
  panelButton.disabled = busy;
  capture.append(panelButton);
  capture.append(node('p', 'meta', 'On LinkedIn, Indeed, Glassdoor, JobStreet and common company career sites, the panel opens when you click a job card. Use this button on any other page.'));
  app.append(capture);

  if (state.blocked) {
    const card = node('div', 'card');
    card.append(node('strong', null, 'A form needs you'));
    card.append(note(state.blocked.reason, 'warn'));
    const row = node('div', 'row');
    row.append(button('Open the form', 'btn signal', async () => {
      const reply = await send('pelagic:openBlocked');
      if (!reply.ok) {
        notice = { text: reply.error, tone: 'bad' };
        render();
      }
    }));
    row.append(button('Done', 'btn ghost', async () => {
      const reply = await send('pelagic:clearBlocked');
      if (!reply.ok) {
        notice = { text: reply.error, tone: 'bad' };
      }
      await refresh();
    }));
    card.append(row);
    app.append(card);
  }

  if (state.subscription) {
    const subscription = state.subscription;
    const card = node('div', 'card');
    const head = node('div', 'row');
    head.style.justifyContent = 'space-between';
    head.append(node('strong', null, planName(subscription.plan)));
    head.append(node('span', 'tag ' + (subscription.automationEnabled ? 'on' : 'off'),
      subscription.automationEnabled ? 'automation on' : 'automation off'));
    card.append(head);

    const kv = node('dl', 'kv');
    const rows = [
      ['Sent this month', subscription.used.toLocaleString() + ' / ' + subscription.monthlyAllowance.toLocaleString()],
      ['Reserved by the queue', subscription.inFlight.toLocaleString()],
      ['Remaining', subscription.remaining.toLocaleString()],
      ['Today', subscription.dailyUsed.toLocaleString() + ' / ' + subscription.dailyLimit.toLocaleString()],
    ];
    for (const [label, value] of rows) {
      kv.append(node('dt', null, label));
      kv.append(node('dd', null, value));
    }
    card.append(kv);

    const row = node('div', 'row');
    row.style.marginTop = '10px';
    const canToggle = subscription.monthlyAllowance > 0 && !busy;
    const toggleButton = button(
      subscription.automationEnabled ? 'Turn off automation' : 'Turn on automation',
      subscription.automationEnabled ? 'btn ghost' : 'btn signal',
      async () => {
        if (busy) return;
        busy = true;
        const reply = await send('pelagic:toggle', { enabled: !subscription.automationEnabled });
        busy = false;
        notice = reply.ok ? null : { text: reply.error, tone: 'bad' };
        await refresh();
      }
    );
    toggleButton.disabled = !canToggle;
    row.append(toggleButton);
    card.append(row);

    if (subscription.monthlyAllowance === 0) {
      card.append(note('Automated applications are not part of the Free plan.', 'warn'));
    } else if (!subscription.automationEnabled) {
      card.append(note('The account has a plan, but the standing instruction is off. Nothing is sent until it is on.', 'warn'));
    }
    if (subscription.approvalRequired) {
      card.append(note('Review gate on. New packets wait in the dashboard until you release them; this browser cannot claim them first.', 'warn'));
      const queueRow = node('div', 'row');
      queueRow.style.marginTop = '8px';
      queueRow.append(button('Open review queue', 'btn ghost', () => {
        chrome.tabs.create({ url: siteBase() + '/dashboard/automation' });
      }));
      card.append(queueRow);
    }
    app.append(card);
  }

  if (state.application && !state.application.complete) {
    const card = node('div', 'card');
    card.append(node('strong', null, 'Answers still needed'));
    card.append(node('p', 'meta', 'The runner repeats your answers; it does not invent them.'));
    const list = node('ul', 'missing');
    for (const item of state.application.missing) {
      list.append(node('li', null, item));
    }
    card.append(list);
    const row = node('div', 'row');
    row.style.marginTop = '8px';
    row.append(button('Open account answers', 'btn', () => {
      chrome.tabs.create({ url: state.config.siteUrl + '/account' });
    }));
    card.append(row);
    app.append(card);
  }

  if (notice) {
    app.append(noticeElement());
  }

  const working = state.last && state.last.kind === 'working';
  if (state.last && state.last.text) {
    const tone = state.last.kind === 'submitted' || state.last.kind === 'captured' ? 'good'
      : state.last.kind === 'error' ? 'bad'
        : state.last.kind === 'attention' || state.last.kind === 'profile' ? 'warn'
          : null;
    const line = note(state.last.text, tone);
    if (working) {
      line.prepend(node('span', 'spin'));
    }
    app.append(line);
  }

  const canRun = state.subscription
    && state.subscription.automationEnabled
    && state.application
    && state.application.complete
    && !state.blocked
    && !busy;
  const run = button('Run one now', 'btn wide', async () => {
    if (busy) return;
    busy = true;
    render();
    const reply = await send('pelagic:run');
    busy = false;
    notice = reply.ok ? null : { text: reply.error, tone: 'bad' };
    if (reply.ok && reply.value) {
      state = reply.value;
      render();
    } else {
      await refresh();
    }
  });
  run.disabled = !canRun;
  app.append(run);

  app.append(node('p', 'meta', 'It fills and submits one single-page form. A CAPTCHA, a multi-step form or an unanswered required question stops it and brings the tab forward.'));
}

function render() {
  if (!state) {
    return;
  }
  if (!state.token) {
    renderConnect();
    return;
  }
  renderKnown();
}

async function refresh() {
  const reply = await send('pelagic:snapshot');
  if (!reply.ok) {
    app.replaceChildren(note(reply.error, 'bad'));
    return;
  }
  state = reply.value;
  render();
  updateLegalLinks();
  apiBaseInput.value = state.config.apiBase;
  siteUrlInput.value = state.config.siteUrl;
}

legalLinks.forEach((link) => {
  link.addEventListener('click', (event) => {
    event.preventDefault();
    chrome.tabs.create({ url: siteBase() + '/' + link.dataset.legal });
  });
});

settingsToggle.addEventListener('click', () => {
  settings.hidden = !settings.hidden;
  if (!settings.hidden && state) {
    apiBaseInput.value = state.config.apiBase;
    siteUrlInput.value = state.config.siteUrl;
  }
});

settingsClose.addEventListener('click', () => {
  settings.hidden = true;
});

settingsSave.addEventListener('click', async () => {
  settingsNote.textContent = 'Saving…';
  const reply = await send('pelagic:saveConfig', {
    apiBase: apiBaseInput.value.trim(),
    siteUrl: siteUrlInput.value.trim(),
  });
  settingsNote.textContent = reply.ok
    ? 'Saved. The next run uses this address.'
    : reply.error;
  await refresh();
});

disconnect.addEventListener('click', async () => {
  await send('pelagic:disconnect');
  settings.hidden = true;
  await refresh();
});

void refresh();
