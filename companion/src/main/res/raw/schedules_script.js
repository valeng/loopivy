'use strict';

const schedules = listOnTv({
  name: 'schedule',
  route: 'schedules',
  gone: texts.scheduleGone,
  about: ({ isSaved }) => ({ new: !isSaved }),
  draw: drawSchedule,
  drawAll: () => at('schedules').replaceChildren(...schedules.all.map(scheduleRow)),
  others: () => playlists.all,
});

/** What a schedule can play: the playlists that have clips, then the clips. */
const playables = () => [
  ...playlists.all.filter(({ clips }) => clips.length).map(({ id, name, clips }) => ({ id, name, clip: clips[0] })),
  ...clipsOnTv().map(({ id, name }) => ({ id, name, clip: id })),
];
/** What there is to play in the schedule, in its order. */
const playablesOf = ({ wallpapers }) => wallpapers.map((wanted) => playables().find(({ id }) => id === wanted)).filter(Boolean);

const OCCASIONS = { ANY: texts.scheduleAny, IDLE: texts.scheduleIdle, PLAYING: texts.schedulePlaying };
/** From the TV when they are first needed, because it takes a moment. */
let appsOnTv = [];
let isFindingApps = false;

/** The occasions, and then the apps. The chosen ones that are not on the TV any more are there to be taken out. */
function occasions(apps) {
  const gone = apps.filter((app) => !appsOnTv.some(({ id }) => id === app));
  return [...Object.entries(OCCASIONS), ...gone.map((id) => [id, id])].map(([id, name]) => ({ id, name })).concat(appsOnTv);
}

async function findApps() {
  if (isFindingApps || appsOnTv.length) return;
  isFindingApps = true;
  try {
    const answer = await fetch('apps', { headers: { 'X-Loopivy-Session': session } });
    if (answer.ok) appsOnTv = (await answer.json()).apps;
  } catch { /* The page says by itself that the TV is away. */ }
  isFindingApps = false;
  if (appsOnTv.length && schedules.edited) drawSchedule(schedules.edited);
}

function drawOccasion({ occasion, apps }) {
  if (apps.length || at('schedule-occasion').open) findApps();
  const isChosen = (id) => id === occasion || apps.includes(id);
  const rows = occasions(apps);
  const names = rows.filter(({ id }) => isChosen(id)).map(({ name }) => name).join(', ');
  at('schedule-occasion').firstElementChild.textContent = `${texts.scheduleOccasion} ${names}`;
  drawRowsToTap(at('schedule-occasions'), rows, tapOccasion, (id) => (isChosen(id) ? '✓' : null));
}

/** The TV does the same: an app ends another occasion, and without any app left it is any occasion again. */
function tapOccasion(id) {
  if (id in OCCASIONS) return schedules.order({ do: 'occasion', occasion: id }, { occasion: id, apps: [] });
  const apps = toggled(schedules.edited.apps, id);
  schedules.order({ do: 'app', app: id }, { apps, occasion: apps.length ? 'APP' : 'ANY' });
}

at('schedule-occasion').addEventListener('toggle', ({ target }) => { if (target.open) findApps(); });

function scheduleRow(schedule) {
  const chosen = playablesOf(schedule);
  const name = chosen.map((one) => one.name).join(', ') || texts.scheduleNothing;
  const row = textRow(schedule.when, schedule.on ? `${texts.scheduleOn}: ${name}` : name);
  if (schedule.on) row.className = 'added';
  row.prepend(pictureOf(chosen[0]?.clip || ''));
  row.append(schedules.editButton(schedule, schedule.when));
  return row;
}

function drawSchedule(schedule) {
  const { id, start, end, days, months, when, on, isSaved } = schedule;
  const chosen = playablesOf(schedule).map((one) => one.id);
  at('schedule-on').hidden = !on;
  at('schedule-when').textContent = when;
  at('schedule-when').hidden = !when;
  drawRowsToTap(at('schedule-choices'), playables(), tapWallpaper, (one) => (chosen.includes(one) ? chosen.indexOf(one) + 1 : null));
  drawTime(at('schedule-start'), start);
  drawTime(at('schedule-end'), end);
  drawOccasion(schedule);
  drawChips('day', days);
  drawChips('month', months);
  at('schedule-first').hidden = schedules.all.findIndex((one) => one.id === id) < 1;
  at('schedule-delete').hidden = !isSaved;
}

function tapWallpaper(id) {
  schedules.order({ do: 'wallpaper', wallpaper: id }, { wallpapers: toggled(schedules.edited.wallpapers, id) });
}

const twoDigits = (number) => String(number).padStart(2, '0');
const minuteIn = ({ value }) => (value ? value.slice(0, 2) * 60 + Number(value.slice(3, 5)) : null);

/** Leaves a time alone that is right already, because someone may be typing in it. */
function drawTime(input, minute) {
  if (minuteIn(input) !== minute) input.value = `${twoDigits(Math.floor(minute / 60))}:${twoDigits(minute % 60)}`;
}

for (const part of ['start', 'end']) {
  at(`schedule-${part}`).addEventListener('change', ({ target }) => {
    const minute = minuteIn(target);
    if (minute === null) drawTime(target, schedules.edited[part]);
    else if (minute !== schedules.edited[part]) schedules.order({ do: part, minute }, { [part]: minute });
  });
}

/** Seven days from a Monday, or the first of each month. The browser knows their names in the language of the page. */
const DATES = {
  day: { options: { weekday: 'short' }, dates: Array.from({ length: 7 }, (_, index) => Date.UTC(2024, 0, index + 1)) },
  month: { options: { month: 'short' }, dates: Array.from({ length: 12 }, (_, index) => Date.UTC(2024, index, 1)) },
};
for (const [kind, { options, dates }] of Object.entries(DATES)) {
  const names = new Intl.DateTimeFormat(document.documentElement.lang, { ...options, timeZone: 'UTC' });
  at(`schedule-${kind}s`).append(...dates.map((date, index) => {
    const button = document.createElement('button');
    Object.assign(button, { type: 'button', value: index + 1, textContent: names.format(date) });
    button.addEventListener('click', () => toggleChip(kind, index + 1));
    return button;
  }));
}

function drawChips(kind, chosen) {
  at(`schedule-${kind}s`).querySelectorAll('button').forEach((button) => {
    button.setAttribute('aria-pressed', chosen.includes(Number(button.value)));
  });
}

function toggleChip(kind, number) {
  schedules.order({ do: kind, [kind]: number }, { [`${kind}s`]: toggled(schedules.edited[`${kind}s`], number) });
}

at('schedule-new').addEventListener('click', () => schedules.openNew({ wallpapers: [], start: 0, end: 0, days: [], months: [], occasion: 'ANY', apps: [], when: '', on: false }));
at('schedule-first').addEventListener('click', () => schedules.order({ do: 'first' }));
at('schedule-delete').addEventListener('click', () => {
  if (!confirm(texts.scheduleDelete)) return;
  schedules.order({ do: 'delete' });
  history.back();
});
