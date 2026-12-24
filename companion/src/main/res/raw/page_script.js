'use strict';

const texts = document.body.dataset;
const at = (id) => document.getElementById(id);

/** Kept for this tab only, so that reloading the page does not need a new code. */
const saved = {
  get session() { try { return sessionStorage.getItem('session') || ''; } catch { return ''; } },
  set session(value) { try { sessionStorage.setItem('session', value); } catch { /* A private tab: scan again. */ } },
};
let session = saved.session;
let request = null; // The upload that is running.
let cancelled = false;

function show(part, message = '') {
  at('connect').hidden = part !== 'connect';
  at('add').hidden = part !== 'add';
  at('message').hidden = !message;
  at('message').textContent = message;
}

async function connect(code) {
  try {
    const answer = await fetch('session', { method: 'POST', headers: { 'X-Loopivy-Code': code.replace(/[^a-z0-9]/gi, '') } });
    if (!answer.ok) return show('connect', texts.codeWrong);
    session = await answer.text();
    saved.session = session;
    show('add');
  } catch {
    show('connect', texts.gone);
  }
}

/** The last word on a transfer. A browser often misses the answer when the TV stops in the middle of an upload. */
async function outcome() {
  for (;;) {
    const answer = await fetch('transfer', { headers: { 'X-Loopivy-Session': session } });
    if (!answer.ok) return { status: 'gone', reason: texts.gone };
    const transfer = await answer.json();
    if (transfer.status !== 'running') return transfer;
    await new Promise((resolve) => setTimeout(resolve, 1000));
  }
}

function upload(file, row) {
  return new Promise((resolve) => {
    request = new XMLHttpRequest();
    request.open('POST', 'clips');
    request.setRequestHeader('X-Loopivy-Session', session);
    request.setRequestHeader('X-Loopivy-Name', encodeURIComponent(file.name));
    request.upload.onprogress = (event) => row.progress(event.loaded, event.total);
    request.onloadend = () => resolve(request.status);
    request.send(file);
  });
}

async function send(file, row) {
  if (cancelled) return row.finish('failed', texts.cancelled);
  const status = await upload(file, row);
  if (cancelled) return row.finish('failed', texts.cancelled);
  if (status === 409) return row.finish('failed', texts.busy);
  try {
    const { status: result, reason } = await outcome();
    cancelled = result === 'cancelled'; // On the TV. The clips that are still waiting stay here too.
    row.finish(result === 'added' ? 'added' : 'failed', reason || texts[result] || texts.gone);
    if (result === 'gone') show('connect', texts.gone);
  } catch {
    row.finish('failed', texts.gone);
  }
}

function addRow(file) {
  const row = document.createElement('li');
  const name = document.createElement('div');
  const status = document.createElement('div');
  const bar = document.createElement('progress');
  name.className = 'name';
  name.textContent = file.name;
  status.className = 'status';
  status.textContent = texts.waiting;
  bar.max = 100;
  bar.value = 0;
  bar.setAttribute('aria-label', file.name);
  row.append(name, status, bar);
  at('clips').append(row);
  return {
    progress(sent, size) {
      const percent = Math.floor((sent / size) * 100);
      bar.value = percent;
      status.textContent = sent < size ? `${texts.sending} ${percent} %` : texts.checking;
    },
    finish(result, text) {
      row.className = result;
      status.textContent = text;
      bar.remove();
    },
  };
}

async function sendAll(files) {
  cancelled = false;
  at('clips').replaceChildren();
  at('pick').hidden = true;
  at('running').hidden = false;
  const rows = files.map((file) => [file, addRow(file)]);
  for (const [file, row] of rows) await send(file, row);
  request = null;
  at('pick').hidden = false;
  at('running').hidden = true;
}

at('connect').addEventListener('submit', (event) => {
  event.preventDefault();
  connect(at('code').value);
});
at('files').addEventListener('change', (event) => {
  const files = [...event.target.files];
  event.target.value = ''; // So that the same file can be chosen again.
  if (files.length) sendAll(files);
});
at('cancel').addEventListener('click', () => {
  cancelled = true;
  request?.abort();
});
window.addEventListener('beforeunload', (event) => { if (request) event.preventDefault(); });

/** The QR code opens the page with the code after the #. It works once, so it does not stay in the address. */
async function start() {
  const code = location.hash.slice(1);
  if (code) {
    history.replaceState(null, '', location.pathname);
    return connect(code);
  }
  const known = session && (await outcome().catch(() => ({ status: 'gone' }))).status !== 'gone';
  show(known ? 'add' : 'connect');
}
window.addEventListener('hashchange', start);
start();
