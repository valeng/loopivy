'use strict';

const playlists = listOnTv({
  name: 'playlist',
  route: 'playlists',
  gone: texts.playlistGone,
  about: ({ name }) => ({ name }),
  draw: drawPlaylist,
  drawAll({ newName }) {
    at('playlist-new').value = newName;
    at('playlists').replaceChildren(...playlists.all.map(playlistRow));
  },
});

function playlistRow(playlist) {
  const { name, clips, random, playing, chosen } = playlist;
  const several = random ? texts.playlistRandom : texts.playlistOrder;
  const count = (clips.length === 1 ? texts.playlistOne : several).replace('%s', clips.length);
  const row = textRow(name, signOf(playing, chosen) || count);
  if (playing) row.className = 'added';
  row.prepend(pictureOf(clips[0] || ''));
  row.append(playlists.editButton(playlist, name));
  return row;
}

function drawPlaylist({ name, clips, random, playing, chosen, isSaved }) {
  const things = clipsOnTv().map((clip) => ({ id: clip.id, name: clip.name, clip: clip.id }));
  drawRowsToTap(at('playlist-clips'), things, tapClip, (id) => {
    const index = clips.indexOf(id);
    return index < 0 ? null : (random ? '\u2713' : index + 1);
  });
  if (document.activeElement !== at('playlist-name')) at('playlist-name').value = name;
  at('playlist-sign').hidden = !playing && !chosen;
  at('playlist-sign').className = playing ? 'added' : '';
  at('playlist-sign').firstChild.textContent = signOf(playing, chosen);
  at('playlist-play').hidden = chosen || !clips.length;
  at('playlist-random').checked = random;
  at('playlist-random').parentNode.hidden = clips.length < 2;
  at('playlist-delete').hidden = !isSaved;
}

function tapClip(id) {
  const { clips } = playlists.edited;
  playlists.order({ do: 'clip', clip: id }, { clips: clips.includes(id) ? clips.filter((clip) => clip !== id) : [...clips, id] });
}

at('playlist-new').addEventListener('click', ({ target }) => {
  at('playlist-name').value = target.value;
  playlists.openNew({ name: target.value, clips: [], random: false, playing: false, chosen: false });
});
at('playlist-name').addEventListener('change', ({ target }) => {
  const { edited } = playlists;
  const name = target.value.trim();
  if (!name) target.value = edited.name;
  else if (edited.isSaved || edited.clips.length) playlists.order({ do: 'name', name }, { name });
  else edited.name = name; // Goes along with the first clip.
});
at('playlist-random').addEventListener('change', ({ target }) => playlists.order({ do: 'random', random: target.checked }, { random: target.checked }));
at('playlist-play').addEventListener('click', () => playlists.order({ do: 'play' }));
at('playlist-delete').addEventListener('click', () => {
  if (!confirm(texts.playlistDelete.replace('%s', playlists.edited.name))) return;
  playlists.order({ do: 'delete' });
  history.back();
});
