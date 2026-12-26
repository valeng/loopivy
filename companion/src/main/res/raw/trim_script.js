'use strict';

/** Times are in microseconds, as the TV counts them. */
const SECOND = 1e6;
const SHORTEST = SECOND / 2;
const STEP = SECOND / 10;
/** How much to play before the end, to see how the loop closes. */
const LEAD = 2 * SECOND;

const video = at('video');
let trim = null; // The clip that is being trimmed.
let dragged = null; // The handle under the finger.
let wantedTime = null; // Where the video goes when it is done with the jump before.

const isTrimming = () => trim !== null;

const clock = (time) => {
  const tenths = Math.round(time / STEP);
  return `${Math.floor(tenths / 600)}:${(tenths % 600 / 10).toFixed(1).padStart(4, '0')}`;
};

const askToTrim = (id) => fetch('trim', { headers: { 'X-Loopivy-Session': session, 'X-Loopivy-Clip': id } });

function trimButton(clip, row) {
  const button = document.createElement('button');
  button.type = 'button';
  button.className = 'small';
  button.textContent = texts.trim;
  button.setAttribute('aria-label', texts.trimNamed.replace('%s', clip.name));
  button.addEventListener('click', async () => {
    button.disabled = true;
    const problem = await openTrim(clip);
    button.disabled = false;
    if (problem) row.querySelector('.status').textContent = problem;
  });
  return button;
}

/** Returns why it did not work, for the user. */
async function openTrim({ id, name }) {
  let answer;
  let points;
  try {
    answer = await askToTrim(id);
    if (!answer.ok) return answer.status === 422 ? await answer.text() : texts.deleted;
    points = await answer.json();
  } catch {
    return texts.gone;
  }
  if (sending) return texts.busy;
  trim = { id, name, ...points, start: points.starts[0], end: points.duration, isExact: false, isNew: true, isLost: false };
  at('trim-name').textContent = name;
  at('marks').firstElementChild.setAttribute('d', points.starts.map((start) => `M${start / points.duration} 0V1`).join(''));
  at('no-picture').hidden = true;
  video.hidden = false;
  video.src = trim.video;
  history.pushState(null, ''); // The phone's own Back closes this, not the page.
  show('add');
  draw();
  play(trim.start);
  scrollTo(0, 0);
  return '';
}

function closeTrim() {
  if (!trim) return;
  trim = null;
  video.pause();
  video.removeAttribute('src');
  video.load(); // Hangs up.
  show('add');
}

/** The address of the video ends with the page on the TV. When that comes back, so does the video. */
async function keepVideo() {
  const open = trim;
  if (!open?.isLost) return;
  open.isLost = false;
  try {
    const answer = await askToTrim(open.id);
    if (!answer.ok || trim !== open) return;
    open.video = (await answer.json()).video;
    open.isNew = true;
    video.src = open.video;
    play(open.start);
  } catch {
    open.isLost = true;
  }
}

function moveStart(time) {
  if (trim.isExact) {
    trim.start = Math.max(trim.starts[0], Math.min(trim.end - SHORTEST, time));
    return;
  }
  const possible = trim.starts.filter((start) => start === trim.starts[0] || start <= trim.end - SHORTEST);
  trim.start = possible.reduce((best, start) => (Math.abs(start - time) < Math.abs(best - time) ? start : best));
}

function moveEnd(time) {
  trim.end = Math.min(trim.duration, Math.max(trim.start + SHORTEST, time));
}

/** To the next place where the clip can start, or the one before. */
function stepStart(step) {
  if (trim.isExact) moveStart(trim.start + step * STEP);
  else moveStart(trim.starts[trim.starts.indexOf(trim.start) + step] ?? trim.start);
}

const handles = {
  start: { move: moveStart, step: stepStart, preview: () => trim.start },
  end: { move: moveEnd, step: (step) => moveEnd(trim.end + step * STEP), preview: () => Math.max(trim.start, trim.end - LEAD) },
};

function draw() {
  at('exact').checked = trim.isExact;
  at('exact').disabled = !trim.exact;
  at('exact-no').hidden = trim.exact;
  at('marks').style.visibility = trim.isExact ? 'hidden' : '';
  at('copy-hint').hidden = trim.isExact;
  at('exact-hint').hidden = !trim.isExact;
  const percent = (time) => `${(time / trim.duration) * 100}%`;
  at('frames').style.setProperty('--from', percent(trim.start));
  at('frames').style.setProperty('--to', percent(trim.end));
  for (const id of ['start', 'end']) {
    const handle = at(id);
    handle.style.left = percent(trim[id]);
    handle.setAttribute('aria-valuemin', 0);
    handle.setAttribute('aria-valuemax', Math.round(trim.duration / SECOND));
    handle.setAttribute('aria-valuenow', Math.round(trim[id] / SECOND));
    handle.setAttribute('aria-valuetext', clock(trim[id]));
    at(`${id}-time`).textContent = clock(trim[id]);
  }
  at('length').textContent = `${texts.trimLength}: ${clock(trim.end - trim.start)}`;
}

function jump(time) {
  wantedTime = time;
  if (!video.seeking) goOn();
}

function goOn() {
  if (wantedTime === null) return;
  const time = wantedTime / SECOND;
  wantedTime = null;
  video.currentTime = time;
}

function play(time) {
  jump(time);
  video.play().catch(() => {}); // The first picture is enough when the phone saves power.
}

/** Plays the part as the loop that it will be. */
function keepLooping() {
  requestAnimationFrame(keepLooping);
  if (!trim) return;
  const time = video.currentTime * SECOND;
  at('now').style.left = `${Math.min(100, (time / trim.duration) * 100)}%`;
  if (!dragged && !video.seeking && (time >= trim.end || video.ended)) play(trim.start);
}

function drag(event) {
  const { left, width } = at('track').getBoundingClientRect();
  const time = Math.min(1, Math.max(0, (event.clientX - left) / width)) * trim.duration;
  dragged ??= Math.abs(time - trim.start) < Math.abs(time - trim.end) ? 'start' : 'end';
  handles[dragged].move(time);
  draw();
  jump(trim[dragged]);
}

function step(id, direction) {
  handles[id].step(direction);
  draw();
  play(handles[id].preview());
}

at('track').addEventListener('pointerdown', (event) => {
  event.currentTarget.setPointerCapture(event.pointerId);
  video.pause();
  drag(event);
});
at('track').addEventListener('pointermove', (event) => { if (dragged) drag(event); });
at('track').addEventListener('lostpointercapture', () => {
  if (!dragged) return;
  const { preview } = handles[dragged];
  dragged = null;
  if (trim) play(preview());
});
for (const id of ['start', 'end']) {
  at(`${id}-back`).addEventListener('click', () => step(id, -1));
  at(`${id}-on`).addEventListener('click', () => step(id, 1));
  at(id).addEventListener('keydown', ({ key }) => {
    const direction = { ArrowLeft: -1, ArrowDown: -1, ArrowRight: 1, ArrowUp: 1 }[key];
    if (direction) step(id, direction);
  });
}

at('exact').addEventListener('change', ({ target }) => {
  trim.isExact = target.checked;
  moveStart(trim.start);
  draw();
  play(trim.start);
});

video.addEventListener('seeked', goOn);
video.addEventListener('click', () => (video.paused ? video.play() : video.pause()));
video.addEventListener('loadeddata', () => { if (trim) trim.isNew = false; });
video.addEventListener('error', () => {
  if (!trim) return;
  if (!trim.isNew) {
    trim.isLost = true;
    return;
  }
  video.hidden = true; // This browser does not know the codec. The TV can still cut it.
  at('no-picture').hidden = false;
});

at('leave').addEventListener('click', () => history.back());
window.addEventListener('popstate', closeTrim);
at('save').addEventListener('click', () => {
  const { id, name, start, end, isExact } = trim;
  const body = JSON.stringify({ clip: id, start: Math.round(start), end: Math.round(end), exact: isExact });
  closeTrim();
  history.back();
  sendAll([[name, (row) => askFor('trim', body, row, texts.trimming)]], texts.trimStay);
});
keepLooping();
