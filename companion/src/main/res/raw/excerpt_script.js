'use strict';

/** Chooses the part of a YouTube video that the TV gets, over YouTube's own small pictures. Whole seconds are enough. */
const FIRST_LENGTH = 15 * SECOND;
/** A video up to this long is chosen whole at first. */
const SHORT_VIDEO = 60 * SECOND;
/** What the TV gets around the part, because a video can only be cut at some places. */
const AROUND = 5 * SECOND;

let excerpt = null; // The part, or null when YouTube did not say how long the video is.
let held = null; // The handle under the finger, and how far the finger is from its edge.
let wantedStill = null; // The time to show when the picture before is there.
let loadingStill = false;

function openExcerpt(duration, stills, onChange) {
  excerpt = duration ? { duration, stills, onChange, sheets: new Map(), start: 0, end: duration <= SHORT_VIDEO ? duration : FIRST_LENGTH } : null;
  at('excerpt').hidden = !excerpt;
  at('still').hidden = !stills;
  if (!excerpt) return onChange();
  Object.assign(at('still'), { width: stills?.width ?? 0, height: stills?.height ?? 0 });
  drawExcerpt();
  showStill(excerpt.start);
}

const isWhole = () => !excerpt || excerpt.end - excerpt.start >= excerpt.duration;

/** What to ask the TV for. Nothing means the whole video. */
const chosenExcerpt = () => (isWhole() ? {} : { start: excerpt.start, end: excerpt.end });

/** About how large the part is in a video of so many [bytes], and the room for it: the TV keeps what it gets until the clip is written. */
function excerptOf(bytes) {
  if (isWhole()) return { size: bytes, needed: bytes };
  const size = bytes * Math.min(1, (excerpt.end - excerpt.start + AROUND) / excerpt.duration);
  return { size, needed: 2 * size };
}

const inside = (time, first, last) => Math.max(first, Math.min(last, Math.round(time / SECOND) * SECOND));

/** To `move` is for the handles and the buttons. To `type` a time takes it as it is, and the other end makes room. */
const edges = {
  /** The end comes along, so that the user can look for a scene. */
  from: {
    get time() { return excerpt.start; },
    move(time) {
      const length = excerpt.end - excerpt.start;
      excerpt.start = inside(time, 0, excerpt.duration - length);
      excerpt.end = excerpt.start + length;
    },
    type(time) {
      const length = excerpt.end - excerpt.start;
      excerpt.start = inside(time, 0, excerpt.duration - SECOND);
      excerpt.end = Math.min(excerpt.duration, excerpt.start + length);
    },
  },
  to: {
    get time() { return excerpt.end; },
    move(time) { excerpt.end = inside(time, Math.min(excerpt.start + SECOND, excerpt.duration), excerpt.duration); },
    type(time) {
      const length = excerpt.end - excerpt.start;
      excerpt.end = inside(time, SECOND, excerpt.duration);
      if (excerpt.end < excerpt.start + SECOND) excerpt.start = Math.max(0, excerpt.end - length);
    },
  },
};

const wholeSeconds = (time) => clock(time).replace(/\.\d$/, '');

function drawExcerpt() {
  const percent = (time) => `${(time / excerpt.duration) * 100}%`;
  at('reel-frames').style.setProperty('--from', percent(excerpt.start));
  at('reel-frames').style.setProperty('--to', percent(excerpt.end));
  for (const [id, { time, show }] of Object.entries(edges)) {
    const handle = at(id);
    handle.style.left = percent(time);
    handle.setAttribute('aria-valuemin', 0);
    handle.setAttribute('aria-valuemax', Math.round(excerpt.duration / SECOND));
    handle.setAttribute('aria-valuenow', Math.round(time / SECOND));
    handle.setAttribute('aria-valuetext', wholeSeconds(time));
    show(wholeSeconds(time));
  }
  at('excerpt-length').textContent = `${texts.trimLength}: ${wholeSeconds(excerpt.end - excerpt.start)}`;
  excerpt.onChange();
}

function moveEdge(id, time, how = 'move') {
  edges[id][how](time);
  drawExcerpt();
  showStill(edges[id].time);
}

/** One sheet at a time, because each comes through the TV. While one is on its way, only the last wish counts. */
async function showStill(time) {
  wantedStill = time;
  if (loadingStill) return;
  loadingStill = true;
  while (wantedStill !== null && excerpt?.stills) {
    const open = excerpt;
    const { width, height, columns, rows, sheets, every } = open.stills;
    const number = Math.min(Math.floor(wantedStill / every), sheets * columns * rows - 1);
    wantedStill = null;
    const place = number % (columns * rows);
    const sheet = await sheetOf(open, Math.floor(number / (columns * rows)));
    if (open !== excerpt || !sheet) continue;
    const from = [(place % columns) * width, Math.floor(place / columns) * height, width, height];
    at('still').getContext('2d').drawImage(sheet, ...from, 0, 0, width, height);
  }
  loadingStill = false;
}

/** Null when it did not come. The next time asks again. */
async function sheetOf(open, number) {
  if (open.sheets.has(number)) return open.sheets.get(number);
  try {
    const answer = await fetch('stills', { headers: { 'X-Loopivy-Session': session, 'X-Loopivy-Sheet': number } });
    if (!answer.ok) return null;
    const sheet = await createImageBitmap(await answer.blob());
    open.sheets.set(number, sheet);
    return sheet;
  } catch {
    return null;
  }
}

/** The handles are outside the part, so they never cover each other. Anywhere but on the end moves the start. */
function grab(event) {
  const { left, width } = at('reel').getBoundingClientRect();
  const finger = event.clientX - left;
  const placeOf = (id) => (edges[id].time / excerpt.duration) * width;
  const isOn = (id, distance) => distance >= 0 && distance <= at(id).offsetWidth * 1.5;
  const fromStart = finger - placeOf('from');
  const fromEnd = finger - placeOf('to');
  if (isOn('to', fromEnd)) return { id: 'to', distance: fromEnd };
  return { id: 'from', distance: isOn('from', -fromStart) ? fromStart : 0 };
}

function dragEdge(event) {
  const { left, width } = at('reel').getBoundingClientRect();
  moveEdge(held.id, ((event.clientX - left - held.distance) / width) * excerpt.duration);
}

at('reel').addEventListener('pointerdown', (event) => {
  event.currentTarget.setPointerCapture(event.pointerId);
  held = grab(event);
  dragEdge(event);
});
at('reel').addEventListener('pointermove', (event) => { if (held) dragEdge(event); });
at('reel').addEventListener('lostpointercapture', () => { held = null; });
for (const id of ['from', 'to']) {
  edges[id].show = typedTime(id, (time) => moveEdge(id, time, 'type'));
  const stepEdge = (direction) => moveEdge(id, edges[id].time + direction * SECOND);
  at(`${id}-back`).addEventListener('click', () => stepEdge(-1));
  at(`${id}-on`).addEventListener('click', () => stepEdge(1));
  at(id).addEventListener('keydown', (event) => {
    const direction = { ArrowLeft: -1, ArrowDown: -1, ArrowRight: 1, ArrowUp: 1 }[event.key];
    if (!direction) return;
    event.preventDefault(); // It would scroll the page.
    stepEdge(direction);
  });
}
