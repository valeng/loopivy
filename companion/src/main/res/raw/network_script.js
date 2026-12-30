'use strict';

/** Longer than that, and the user sees that the TV waits for the computer. */
const SLOW_MILLIS = 500;

let place = ''; // The open folder, such as 'nas.local/Films'. Empty for the list of computers.
let askedFor = ''; // The way to the video that the page asks about: whether to copy it, or to play it from there.
let looks = 0; // Only the last one counts: a computer can be slow, and the user goes on.

/** Shows what the TV finds at [wanted]. [from] is the folder that the user comes back from. */
async function openPlace(wanted, from) {
  const look = (looks += 1);
  const slow = setTimeout(() => showPlace(wanted, opening(wanted)), SLOW_MILLIS);
  const found = await lookAt(wanted);
  clearTimeout(slow);
  if (look !== looks) return;
  showPlace(found.path, found.status, found.entries);
  at('place-again').hidden = !found.failed || Boolean(found.signIn);
  at('sign-in').hidden = !found.signIn || !key;
  at('sign-in-scan').hidden = !found.signIn || Boolean(key);
  if (!found.signIn) at('sign-in').reset();
  goOnAt(from);
  if (!wanted && !found.failed) findOthers(look, found.entries.length > 1);
}

/** Puts the user on the entry for [path], or at the top without one. */
function goOnAt(path) {
  const start = [...at('entries').querySelectorAll('button')].find(({ value }) => value === path) || at('network');
  start.focus({ preventScroll: true });
  start.scrollIntoView({ block: 'nearest' });
}

/** The TV asks the home network who shares folders. That takes a few seconds, and nobody has to wait for it. */
async function findOthers(look, hasSome) {
  at('place-status').textContent = hasSome ? texts.networkLookingMore : texts.networkLooking;
  const { status, entries, failed } = await lookAt('', 'found');
  if (look !== looks) return;
  if (failed) {
    at('place-status').textContent = status;
    return;
  }
  const here = at('entries').contains(document.activeElement) && document.activeElement.value;
  showPlace('', entries.length === 1 ? texts.networkNone : status, entries);
  if (here !== false) goOnAt(here);
}

const opening = (wanted) => texts.networkOpening.replace('%s', wanted.split('/')[0]);

async function lookAt(wanted, list = 'computers') {
  const failed = (status) => ({ path: wanted, status, entries: [], failed: true });
  try {
    const answer = await ask(wanted ? 'folder' : list, { headers: { 'X-Loopivy-Place': encodeURIComponent(wanted) } });
    // The TV says what is wrong.
    if (answer.status === 401) return { ...failed(await answer.text()), signIn: true };
    if (answer.status === 422) return failed(await answer.text());
    if (!answer.ok) return failed(texts.gone);
    return wanted ? folderOf(await answer.json()) : computersOf(await answer.json());
  } catch {
    return failed(texts.gone);
  }
}

const computersOf = (listed) => ({
  path: '',
  status: '',
  entries: [...listed.map(computerOf), entryOf('add', texts.networkType, '', askForAddress)],
});

/** Not every computer tells a name, and then it goes by its address. */
function computerOf({ address, name }) {
  const entry = entryOf('computer', name, address, () => openPlace(address));
  if (name !== address) {
    const second = document.createElement('div');
    second.className = 'address';
    second.textContent = address;
    entry.firstChild.append(second);
  }
  return entry;
}

/** The TV opens the closest folder that is there, so [path] can be another one than the wanted one. */
function folderOf({ path, folders, videos }) {
  const entries = [
    ...folders.map((name) => entryOf('folder', name, `${path}/${name}`, () => openPlace(`${path}/${name}`))),
    ...videos.map((video) => videoOf(video, `${path}/${video.file}`)),
  ];
  return { path, status: entries.length ? '' : texts.networkEmpty, entries };
}

/** The name and the size together tell well enough whether it is on the TV already. */
function videoOf({ name, bytes }, path) {
  const entry = entryOf('video', name, path, () => askHow(name, path));
  const size = document.createElement('div');
  size.className = 'size';
  size.textContent = sizeOf(bytes);
  entry.firstChild.append(size);
  const same = JSON.parse(shownOnTv).filter((clip) => clip.name === name && clip.bytes === bytes);
  const isCopied = same.some(({ spot }) => spot === 'tv');
  if (isCopied || same.some(({ spot }) => spot.startsWith('computer'))) {
    const status = document.createElement('div');
    status.className = 'status';
    status.textContent = isCopied ? texts.added : texts.networkPlays;
    entry.className = 'added';
    entry.firstChild.append(status);
  }
  return entry;
}

function entryOf(kind, name, path, onPress) {
  const icon = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  const shape = document.createElementNS('http://www.w3.org/2000/svg', 'use');
  shape.setAttribute('href', `#icon-${kind}`);
  icon.setAttribute('aria-hidden', 'true');
  icon.append(shape);
  const text = document.createElement('div');
  text.className = 'name';
  text.textContent = name;
  const button = document.createElement('button');
  Object.assign(button, { type: 'button', className: kind, value: path });
  button.append(icon, text);
  button.addEventListener('click', onPress);
  const row = document.createElement('li');
  row.append(button);
  return row;
}

function showPlace(path, status, entries = []) {
  place = path;
  at('place').textContent = path.replaceAll('/', ' › ') || texts.networkChoose;
  at('place-up').hidden = !path;
  at('place-status').textContent = status;
  ['place-again', 'new-computer', 'sign-in', 'sign-in-scan', 'how'].forEach((id) => { at(id).hidden = true; });
  at('entries').replaceChildren(...entries);
}

function askForAddress() {
  looks += 1; // Nothing that is still on its way takes the form away.
  showPlace('', '');
  at('place').textContent = texts.networkWhich;
  at('place-up').hidden = false;
  at('new-computer').hidden = false;
  at('computer-address').focus();
}

/** The TV takes the address out of what the user typed, such as a whole path. */
async function openTyped(typed) {
  try {
    const answer = await ask('address', { headers: { 'X-Loopivy-Address': encodeURIComponent(typed) } });
    const text = await answer.text();
    if (answer.ok) return openPlace(text);
    at('place-status').textContent = answer.status === 422 ? text : texts.gone;
  } catch {
    at('place-status').textContent = texts.gone;
  }
}

/** The page has no https, so it encrypts the password by itself. All get the same length, which tells nothing then. */
async function signIn(address, user, password) {
  showPlace(place, opening(place)); // Without the form, so that nobody sends it twice: a computer counts the wrong ones.
  let status = 0;
  try {
    const ticket = await (await ask('sign-in')).text();
    const text = JSON.stringify({ ticket, address, user, password }).padEnd(1024);
    ({ status } = await ask('sign-in', { method: 'POST', body: seal(text, key) }));
  } catch { /* The same as no answer. */ }
  if (status === 200) return openPlace(place);
  const hasOtherKey = status === 422;
  showPlace(place, hasOtherKey ? '' : texts.gone);
  at('sign-in').hidden = hasOtherKey;
  at('sign-in-scan').hidden = !hasOtherKey;
}

const ask = (path, { headers, ...options } = {}) =>
  fetch(path, { ...options, headers: { 'X-Loopivy-Session': session, ...headers } });

/** [place] stays the folder, for the way back and for the next time. */
function askHow(name, path) {
  looks += 1; // Nothing that is still on its way takes the question away.
  showPlace(place, '');
  askedFor = path;
  at('place').textContent = name;
  at('how').hidden = false;
  at('how-copy').focus({ preventScroll: true });
  at('network').scrollIntoView({ block: 'nearest' });
}

/** [way] is 'copy' or 'play'. */
async function addVideo(way) {
  const name = at('place').textContent;
  showCard('');
  await sendAll([[name, (row) => askFor(way, askedFor, row, texts.getting)]], texts.linkStay);
}

/** Where it was last time, because the next video is often in the same folder. */
at('network-open').addEventListener('click', () => {
  showCard('network');
  openPlace(place);
});
at('place-up').addEventListener('click', () => {
  if (at('how').hidden) openPlace(place.split('/').slice(0, -1).join('/'), place);
  else openPlace(place, askedFor);
});
at('how-copy').addEventListener('click', () => addVideo('copy'));
at('how-play').addEventListener('click', () => addVideo('play'));
at('place-again').addEventListener('click', () => openPlace(place));
at('new-computer').addEventListener('submit', (event) => {
  event.preventDefault();
  openTyped(at('computer-address').value);
});
at('sign-in').addEventListener('submit', (event) => {
  event.preventDefault();
  if (at('sign-in').hidden) return; // On its way already.
  const password = at('password').value;
  at('password').value = '';
  signIn(place.split('/')[0], at('user').value.trim(), password);
});
at('password-show').addEventListener('change', ({ target }) => { at('password').type = target.checked ? 'text' : 'password'; });
at('sign-in').addEventListener('reset', () => { at('password').type = 'password'; });
