'use strict';

const texts = document.body.dataset;
const at = (id) => document.getElementById(id);

/** Kept in the browser, so that this phone stays linked to the TV. */
const saved = {
  read(name) { try { return localStorage.getItem(name) || ''; } catch { return ''; } },
  write(name, value) { try { localStorage.setItem(name, value); } catch { /* A private tab: scan again. */ } },
};
const REFRESH_MILLIS = 3000;
const MAX_MISSED = 10;
let session = saved.read('session');
let key = saved.read('key'); // For what only the TV may read. It came with the QR code and is never sent.
let request = null; // The upload that is running.
let cancelled = false;
let sending = false;
let shownOnTv = '[]';

function show(part, message = '') {
  at('connect').hidden = part !== 'connect';
  const inside = isTrimming() || isInList();
  at('top').hidden = part === 'add' && inside;
  at('add').hidden = part !== 'add' || inside;
  lists.forEach(({ name, edited }) => { at(name).hidden = part !== 'add' || !edited; });
  at('trim').hidden = part !== 'add' || !isTrimming();
  at('message').hidden = !message;
  at('message').textContent = message;
}

function link(newSession, newKey) {
  session = newSession;
  key = newKey;
  saved.write('session', session);
  saved.write('key', key);
}

/** A code that the user typed comes without a key. */
async function connect(code, newKey = '') {
  try {
    const answer = await fetch('session', { method: 'POST', headers: { 'X-Loopivy-Code': code.replace(/[^a-z0-9]/gi, '') } });
    if (!answer.ok) return show('connect', texts.codeWrong);
    link(await answer.text(), newKey);
    await refresh();
  } catch {
    show('connect', texts.unlinked);
  }
}

/** Shows what is on the TV, or what to do when the TV does not answer. While clips are sent, they have the word. */
async function refresh() {
  const used = session;
  const before = changes;
  if (!used || sending) return;
  try {
    const signal = AbortSignal.timeout?.(REFRESH_MILLIS);
    const [clips, storage, version, ...found] = await Promise.all(['clips', 'storage', 'version', ...lists.map(({ route }) => route)].map(async (route) => {
      const answer = await fetch(route, { headers: { 'X-Loopivy-Session': used }, signal });
      return answer.ok ? answer.json() : null;
    }));
    if (used !== session || sending || before !== changes) return;
    if (version !== texts.version) return location.reload(); // The TV has another version of the page after an update.
    if (clips && storage && !found.includes(null)) {
      showOnTv(clips);
      showStorage(storage);
      lists.forEach((list, index) => list.show(found[index]));
      show('add');
      return keepVideo();
    }
    link('', '');
    show('connect', texts.unlinked);
  } catch {
    if (used === session && !sending) show('away', texts.gone);
  }
}

/** What a clip or a playlist is, now and when no schedule is on. Empty when it is neither. */
function signOf(isNow, isChosen) {
  if (isNow) return isChosen ? texts.wallpaper : texts.scheduled;
  return isChosen ? texts.unscheduled : '';
}

/** Where the video is when it is not on the TV, or how much it takes there. */
function spotOf(clip) {
  const elsewhere = {
    drive: texts.onDrive,
    drive_away: texts.driveAway,
    computer: texts.onComputer,
    computer_away: texts.computerAway,
    phone: texts.onPhone,
    phone_away: texts.phoneAway,
  };
  return elsewhere[clip.spot] ?? `${(clip.bytes / 1e6).toFixed(1)} MB`;
}

function showOnTv(clips) {
  const now = JSON.stringify(clips);
  if (now === shownOnTv) return;
  shownOnTv = now;
  at('on-tv-empty').hidden = clips.length > 0;
  at('on-tv').replaceChildren(...clips.map((clip) => {
    const row = textRow(clip.name, signOf(clip.wallpaper, clip.chosen) || spotOf(clip));
    if (clip.wallpaper) row.className = 'added';
    row.prepend(pictureOf(clip.id));
    row.append(trimButton(clip, row));
    return row;
  }));
  loadPictures(clips);
}

/** The same three parts as in “Manage” on the TV. */
function showStorage({ clips, other, free }) {
  const parts = [['clips', clips, texts.storageClips], ['other', other, texts.storageOther], ['free', free, texts.storageFree]];
  at('bar').replaceChildren(...parts.map(([name, bytes]) => {
    const part = document.createElement('div');
    part.className = name;
    part.style.flexGrow = bytes;
    return part;
  }));
  at('storage').replaceChildren(...parts.map(([name, bytes, text]) => {
    const part = document.createElement('span');
    part.className = name;
    part.textContent = text.replace('%s', sizeOf(bytes));
    return part;
  }));
}

const pictures = new Map(); // By clip: the address of its picture, or '' when it has none.

function pictureOf(id) {
  const picture = document.createElement('div');
  picture.className = 'picture';
  picture.dataset.clip = id;
  if (pictures.get(id)) picture.style.backgroundImage = `url(${pictures.get(id)})`;
  return picture;
}

/** One at a time, because each is work for the TV. A video on its way comes first. */
async function loadPictures(clips) {
  if (loadPictures.running) return;
  loadPictures.running = true;
  for (const { id } of clips) {
    if (sending) break;
    if (pictures.has(id)) continue;
    try {
      const answer = await fetch('picture', { headers: { 'X-Loopivy-Session': session, 'X-Loopivy-Clip': id } });
      pictures.set(id, answer.ok ? URL.createObjectURL(await answer.blob()) : '');
    } catch {
      break;
    }
    document.querySelectorAll(`[data-clip="${CSS.escape(id)}"]`).forEach((picture) => picture.replaceWith(pictureOf(id)));
  }
  loadPictures.running = false;
}

/** Only while someone looks at the page, so a phone in a pocket does not take the TV's code away. */
async function keepWatching() {
  if (!document.hidden) await refresh();
  setTimeout(keepWatching, REFRESH_MILLIS);
}

/** The last word on a transfer. A browser often misses the answer when the TV stops in the middle of an upload. */
async function outcome(onRunning = () => {}) {
  for (let missed = 0; ;) {
    try {
      const answer = await fetch('transfer', { headers: { 'X-Loopivy-Session': session } });
      if (!answer.ok) return { status: 'gone' };
      const transfer = await answer.json();
      if (transfer.status !== 'running') return transfer;
      missed = 0;
      onRunning(transfer);
    } catch {
      missed += 1; // A phone that wakes up needs a moment to find the network again.
      if (missed === MAX_MISSED) return { status: 'gone' };
    }
    await new Promise((resolve) => setTimeout(resolve, 1000));
  }
}

/** What the TV needs before it can get a video from YouTube, by its answer. */
const CARDS = { 428: 'notice', 424: 'part', 501: 'guide' };

/** Shows one card under the link, or none. */
function showCard(name) {
  document.querySelectorAll('.card').forEach((card) => { card.hidden = card.id !== name; });
  if (!name) return;
  at(name).focus({ preventScroll: true });
  at(name).scrollIntoView({ block: 'nearest' });
}

const sizeOf = (bytes) => (bytes < 1e9 ? `${Math.round(bytes / 1e6)} MB` : `${(bytes / 1e9).toFixed(1)} GB`);
const RESOLUTIONS = { 2160: '4K', 4320: '8K' };

/** Lets the user choose from what YouTube has. The sharpest one that fits is chosen at first. */
function askForVersion({ name, versions, room, duration, stills }) {
  at('found').textContent = name;
  at('choices').replaceChildren(...versions.map((version) => {
    const { id, lines, speed } = version;
    const choice = document.createElement('input');
    Object.assign(choice, { type: 'radio', name: 'version', value: id, required: true });
    const label = document.createElement('label');
    label.append(choice, (RESOLUTIONS[lines] || `${lines}p`) + (speed > 30 ? `, ${speed} fps` : ''), document.createElement('span'));
    return label;
  }));
  openExcerpt(duration, stills, () => showSizes(versions, room));
  showCard('versions');
}

/** What each version takes depends on the part. One that does not fit any more cannot stay chosen. */
function showSizes(versions, room) {
  const choices = [...at('choices').querySelectorAll('input')];
  versions.forEach(({ bytes }, index) => {
    const { size, needed } = excerptOf(bytes);
    const isLarge = needed > room;
    const text = size === bytes ? '%s' : texts.versionsAbout;
    choices[index].disabled = isLarge;
    choices[index].parentNode.lastChild.textContent = (isLarge ? `%s, ${texts.versionsFull}` : text).replace('%s', sizeOf(size));
  });
  const best = choices.find(({ disabled }) => !disabled);
  if (best && !choices.some(({ checked, disabled }) => checked && !disabled)) best.checked = true;
  at('versions-none').hidden = Boolean(best);
  at('versions').querySelector('.main').hidden = !best;
}

/** Returns whether the clip is on the TV. */
async function finish(row, onRunning) {
  const transfer = await outcome(onRunning);
  const { status, reason, guide } = transfer;
  if (status === 'found') {
    row.drop();
    askForVersion(transfer);
    return false;
  }
  if (guide) showCard('guide');
  cancelled = status === 'cancelled'; // On the TV. The clips that are still waiting stay here too.
  row.finish(status === 'added' ? 'added' : 'failed', reason || texts[status] || texts.gone);
  return status === 'added';
}

function upload(file, row) {
  return new Promise((resolve) => {
    request = new XMLHttpRequest();
    request.open('POST', 'clips');
    request.setRequestHeader('X-Loopivy-Session', session);
    request.setRequestHeader('X-Loopivy-Name', encodeURIComponent(file.name));
    request.upload.onprogress = (event) => {
      const percent = Math.floor((event.loaded / event.total) * 100);
      row.show(percent, event.loaded < event.total ? `${texts.sending}: ${percent} %` : texts.checking);
    };
    request.onloadend = () => resolve(request.status);
    request.send(file);
  });
}

async function send(file, row) {
  if (cancelled) return row.finish('failed', texts.cancelled);
  const status = await upload(file, row);
  if (cancelled) return row.finish('failed', texts.cancelled);
  if (status === 409) return row.finish('failed', texts.busy);
  await finish(row);
}

/** Has the TV make a clip by itself, and follows it. Returns whether the clip is on the TV. */
async function askFor(path, body, row, doing) {
  let status = 0;
  try {
    ({ status } = await fetch(path, { method: 'POST', headers: { 'X-Loopivy-Session': session }, body }));
  } catch { /* Asking for the outcome would only show the one of the clip before. */ }
  if (CARDS[status]) {
    row.drop();
    showCard(CARDS[status]);
    return false;
  }
  if (status !== 202) {
    row.finish('failed', { 404: texts.deleted, 409: texts.busy, 410: texts.versionsGone }[status] || texts.gone);
    return false;
  }
  return finish(row, ({ percent, looking }) => {
    if (looking) return row.show(0, texts.looking);
    row.show(percent ?? 100, percent === undefined ? texts.checking : `${doing}: ${percent} %`);
  });
}

async function get(path, body, row) {
  if (await askFor(path, body, row, texts.getting)) at('address').value = '';
}

function textRow(name, status) {
  const row = document.createElement('li');
  for (const [part, text] of [['name', name], ['status', status]]) {
    const line = document.createElement('div');
    line.className = part;
    line.textContent = text;
    row.append(line);
  }
  return row;
}

function addRow(name) {
  const row = textRow(name, texts.waiting);
  const status = row.lastChild;
  const bar = document.createElement('progress');
  bar.max = 100;
  bar.value = 0;
  bar.setAttribute('aria-label', name);
  row.append(bar);
  at('clips').append(row);
  return {
    start() {
      row.className = 'now';
    },
    show(percent, text) {
      bar.value = percent;
      bar.style.setProperty('--part', `${percent}%`);
      status.textContent = text;
    },
    drop() {
      row.remove();
    },
    finish(result, text) {
      row.className = result;
      status.textContent = text;
      bar.remove();
    },
  };
}

/** [jobs] are pairs: what to call the clip, and how to send it. */
async function sendAll(jobs, stay) {
  cancelled = false;
  sending = true;
  at('clips').replaceChildren();
  at('stay').textContent = stay;
  showRunning(true);
  const rows = jobs.map(([name, run]) => [run, addRow(name)]);
  at('sending').scrollIntoView({ block: 'nearest' }); // The list or card that it was chosen from can be long.
  for (const [run, row] of rows) {
    row.start();
    await run(row);
  }
  request = null;
  showRunning(false);
  sending = false;
  await refresh();
  at('clips').querySelectorAll('.added').forEach((row) => row.remove()); // The list of the TV has them now.
}

function showRunning(running) {
  at('pick').hidden = running;
  at('link').hidden = running;
  at('from-network').hidden = running;
  at('running').hidden = !running;
  at('on-tv').classList.toggle('waiting', running);
}

at('connect').addEventListener('submit', (event) => {
  event.preventDefault();
  connect(at('code').value);
});
at('files').addEventListener('change', (event) => {
  const files = [...event.target.files];
  event.target.value = ''; // So that the same file can be chosen again.
  if (files.length) sendAll(files.map((file) => [file.name, (row) => send(file, row)]), texts.stay);
});
at('link').addEventListener('submit', async (event) => {
  event.preventDefault();
  const link = at('address').value.trim();
  showCard('');
  await sendAll([[link, (row) => get('link', link, row)]], texts.linkStay);
});
at('versions').addEventListener('submit', async (event) => {
  event.preventDefault();
  finishTyping();
  const id = new FormData(event.target).get('version');
  if (!id) return; // The part became too long for the room on the TV just now.
  const choice = JSON.stringify({ id, ...chosenExcerpt() });
  showCard('');
  const known = new Set(JSON.parse(shownOnTv).map(({ id }) => id));
  await sendAll([[at('found').textContent, (row) => get('version', choice, row)]], texts.linkStay);
  // It starts some seconds early, or is a whole video. The exact cut comes now.
  const added = JSON.parse(shownOnTv).find(({ id }) => !known.has(id));
  if (added) await openTrim(added);
});
at('get-none').addEventListener('click', () => {
  showCard('');
  stopTransfer();
});
at('agree').addEventListener('click', async () => {
  try {
    const answer = await fetch('youtube', { method: 'POST', headers: { 'X-Loopivy-Session': session } });
    if (answer.ok) at('link').requestSubmit();
  } catch { /* The page says by itself that the TV is away. */ }
});
document.querySelectorAll('.card .close').forEach((button) => button.addEventListener('click', () => showCard('')));
const stopTransfer = () => fetch('transfer', { method: 'DELETE', headers: { 'X-Loopivy-Session': session } }).catch(() => {});
at('cancel').addEventListener('click', () => {
  if (!request) return stopTransfer();
  cancelled = true;
  request.abort();
});
/**
 * The user writes and submits the report on GitHub. This fills in what helps to find the cause, and shows it first:
 * the TV, the browser and the errors on the page, without the names or links of the clips.
 */
const aboutTv = at('facts').textContent;
const newReport = at('report-write').href;
function fillReport() {
  const shown = document.querySelectorAll('#message:not([hidden]), .failed .status');
  const errors = new Set([...shown].map(({ textContent }) => textContent));
  const facts = [aboutTv, `Phone: ${navigator.userAgent}`, ...errors].join('\n');
  at('facts').textContent = facts;
  at('report-write').href = `${newReport}?body=${encodeURIComponent(`${texts.reportStory}\n\n\n\n\`\`\`\n${facts}\n\`\`\``)}`;
}
document.querySelectorAll('#report summary, #report-write').forEach((part) => part.addEventListener('click', fillReport));
window.addEventListener('beforeunload', (event) => { if (request) event.preventDefault(); });

/** The QR code opens the page with the code and the key after the #. They do not stay in the address. */
async function start() {
  const [code, newKey] = location.hash.slice(1).split('.');
  if (code) {
    history.replaceState(null, '', location.pathname);
    return connect(code, newKey);
  }
  if (!session) return show('connect');
  await refresh();
}
window.addEventListener('hashchange', start);
document.addEventListener('visibilitychange', () => { if (!document.hidden) refresh(); });
/** A phone can drop the page while the TV looks for a video. That look took long, so what it found is not lost. */
async function pickUp() {
  if (!session) return;
  const transfer = await outcome();
  if (transfer.status === 'found' && !sending) askForVersion(transfer);
}
window.addEventListener('load', () => { // After trim.js.
  start().then(() => {
    keepWatching();
    pickUp();
  });
});
