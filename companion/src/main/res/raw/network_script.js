'use strict';

/** Longer than that, and the user sees that the TV waits for the computer. */
const SLOW_MILLIS = 500;

let place = ''; // The open folder, such as 'nas.local/Films'. Empty for the list of computers.
let looks = 0; // Only the last one counts: a computer can be slow, and the user goes on.

/** Shows what the TV finds at [wanted]. [from] is the folder that the user comes back from. */
async function openPlace(wanted, from) {
  const look = (looks += 1);
  const slow = setTimeout(() => showPlace(wanted, texts.networkOpening.replace('%s', wanted.split('/')[0])), SLOW_MILLIS);
  const found = await lookAt(wanted);
  clearTimeout(slow);
  if (look !== looks) return;
  showPlace(found.path, found.status, found.entries);
  at('place-again').hidden = !found.failed;
  const start = [...at('entries').querySelectorAll('button')].find(({ value }) => value === from);
  (start || at('network')).focus({ preventScroll: true });
  (start || at('network')).scrollIntoView({ block: 'nearest' });
}

async function lookAt(wanted) {
  const failed = (status) => ({ path: wanted, status, entries: [], failed: true });
  try {
    const headers = { 'X-Loopivy-Session': session, 'X-Loopivy-Place': encodeURIComponent(wanted) };
    const answer = await fetch(wanted ? 'folder' : 'computers', { headers });
    if (answer.status === 422) return failed(await answer.text()); // The TV says what is wrong.
    if (!answer.ok) return failed(texts.gone);
    return wanted ? folderOf(await answer.json()) : computersOf(await answer.json());
  } catch {
    return failed(texts.gone);
  }
}

const computersOf = (known) => ({
  path: '',
  status: known.length ? '' : texts.networkNone,
  entries: known.map((name) => entryOf('computer', name, name, () => openPlace(name))),
});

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
  const entry = entryOf('video', name, path, () => copyVideo(name, path));
  const size = document.createElement('div');
  size.className = 'size';
  size.textContent = sizeOf(bytes);
  entry.firstChild.append(size);
  if (JSON.parse(shownOnTv).some((clip) => clip.name === name && clip.bytes === bytes)) {
    const status = document.createElement('div');
    status.className = 'status';
    status.textContent = texts.added;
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
  at('place-again').hidden = true;
  at('entries').replaceChildren(...entries);
}

async function copyVideo(name, path) {
  showCard('');
  await sendAll([[name, (row) => askFor('copy', path, row, texts.getting)]], texts.linkStay);
}

/** Where it was last time, because the next video is often in the same folder. */
at('network-open').addEventListener('click', () => {
  showCard('network');
  openPlace(place);
});
at('place-up').addEventListener('click', () => openPlace(place.split('/').slice(0, -1).join('/'), place));
at('place-again').addEventListener('click', () => openPlace(place));
