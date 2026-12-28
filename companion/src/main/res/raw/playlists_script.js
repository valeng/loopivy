'use strict';

let playlists = []; // As the TV has them.
let nextName = '';
let shownPlaylists = '';
let edited = null; // The one that is being changed. A new one is saved with its first clip.
let orders = Promise.resolve(); // One after the other, so that quick taps count in their order.
let waiting = 0;

const isInPlaylist = () => edited !== null;
const clipsOnTv = () => JSON.parse(shownOnTv);

/** Not while a tap is on its way: the TV does not have it yet. */
function showPlaylists(found) {
  const now = JSON.stringify(found) + shownOnTv;
  if (waiting || now === shownPlaylists) return;
  shownPlaylists = now;
  playlists = found.playlists;
  nextName = found.newName;
  at('playlists-part').hidden = clipsOnTv().length === 0;
  at('playlists').replaceChildren(...playlists.map(playlistRow));
  if (!edited) return;
  const same = playlists.find(({ id }) => id === edited.id);
  if (!same && edited.isSaved) return history.back(); // Deleted on the TV.
  if (same) edited = { ...same, isSaved: true };
  drawPlaylist();
}

function playlistRow(playlist) {
  const { name, clips, random, playing } = playlist;
  const several = random ? texts.playlistRandom : texts.playlistOrder;
  const row = textRow(name, playing ? texts.wallpaper : (clips.length === 1 ? texts.playlistOne : several).replace('%s', clips.length));
  if (playing) row.className = 'added';
  row.prepend(pictureOf(clips[0] || ''));
  const button = document.createElement('button');
  button.type = 'button';
  button.className = 'small';
  button.textContent = texts.playlistEdit;
  button.setAttribute('aria-label', texts.playlistNamed.replace('%s', name));
  button.addEventListener('click', () => openPlaylist({ ...playlist, isSaved: true }));
  row.append(button);
  return row;
}

function openPlaylist(playlist) {
  edited = playlist;
  at('playlist-problem').hidden = true;
  at('playlist-name').value = edited.name;
  history.pushState(null, ''); // The phone's own Back closes this, not the page.
  show('add');
  drawPlaylist();
  scrollTo(0, 0);
}

function closePlaylist() {
  if (!edited) return;
  edited = null;
  show('add');
}

function drawPlaylist() {
  const { name, clips, random, playing, isSaved } = edited;
  const rows = at('playlist-clips');
  const wanted = JSON.stringify(clipsOnTv().map((clip) => [clip.id, clip.name]));
  if (rows.dataset.shown !== wanted) {
    rows.dataset.shown = wanted;
    rows.replaceChildren(...clipsOnTv().map(clipToTap));
  }
  rows.querySelectorAll('button').forEach((button) => {
    const index = clips.indexOf(button.value);
    button.setAttribute('aria-pressed', index >= 0);
    button.lastChild.textContent = index < 0 ? '' : (random ? '\u2713' : index + 1);
  });
  if (document.activeElement !== at('playlist-name')) at('playlist-name').value = name;
  at('playlist-playing').hidden = !playing;
  at('playlist-play').hidden = playing || !clips.length;
  at('playlist-random').checked = random;
  at('playlist-random').parentNode.hidden = clips.length < 2;
  at('playlist-delete').hidden = !isSaved;
}

function clipToTap({ id, name }) {
  const row = document.createElement('li');
  const button = document.createElement('button');
  Object.assign(button, { type: 'button', value: id });
  const text = document.createElement('span');
  text.className = 'name';
  text.textContent = name;
  const turn = document.createElement('span');
  turn.className = 'turn';
  button.append(pictureOf(id), text, turn);
  button.addEventListener('click', () => {
    const { clips } = edited;
    order({ do: 'clip', clip: id }, { clips: clips.includes(id) ? clips.filter((clip) => clip !== id) : [...clips, id] });
  });
  row.append(button);
  return row;
}

/** Shows the [change] at once, and has the TV make it. */
function order(what, change = {}) {
  const body = JSON.stringify({ id: edited.id, name: edited.name, ...what });
  Object.assign(edited, change);
  drawPlaylist();
  waiting += 1;
  at('playlist-problem').hidden = true;
  orders = orders.then(async () => {
    let status = 0;
    try {
      ({ status } = await fetch('playlist', { method: 'POST', headers: { 'X-Loopivy-Session': session }, body }));
    } catch { /* The TV is away. */ }
    waiting -= 1;
    if (status !== 200) {
      at('playlist-problem').textContent = { 404: texts.playlistGone, 507: texts.playlistFull }[status] || texts.gone;
      at('playlist-problem').hidden = false;
    }
    if (waiting) return;
    shownPlaylists = ''; // What did not work out goes back to what the TV has.
    await refreshPlaylists();
  });
}

async function refreshPlaylists() {
  try {
    const answer = await fetch('playlists', { headers: { 'X-Loopivy-Session': session } });
    if (answer.ok) showPlaylists(await answer.json());
  } catch { /* The page says by itself that the TV is away. */ }
}

at('playlist-new').addEventListener('click', () => {
  // Without https, a browser has no crypto.randomUUID.
  const id = [...crypto.getRandomValues(new Uint8Array(16))].map((byte) => byte.toString(16).padStart(2, '0')).join('');
  openPlaylist({ id, name: nextName, clips: [], random: false, playing: false, isSaved: false });
});
at('playlist-name').addEventListener('change', ({ target }) => {
  const name = target.value.trim();
  if (!name) target.value = edited.name;
  else if (edited.isSaved || edited.clips.length) order({ do: 'name', name }, { name });
  else edited.name = name; // Goes along with the first clip.
});
at('playlist').addEventListener('submit', (event) => {
  event.preventDefault();
  document.activeElement.blur(); // Done on the keyboard.
});
at('playlist-random').addEventListener('change', ({ target }) => order({ do: 'random', random: target.checked }, { random: target.checked }));
at('playlist-play').addEventListener('click', () => order({ do: 'play' }));
at('playlist-delete').addEventListener('click', () => {
  if (!confirm(texts.playlistDelete.replace('%s', edited.name))) return;
  order({ do: 'delete' });
  history.back();
});
at('playlist-done').addEventListener('click', () => history.back());
window.addEventListener('popstate', closePlaylist);
