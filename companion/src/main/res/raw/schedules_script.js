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
let choosingFor = ''; // The schedule that has a wallpaper, and gets another one.

/** What a schedule can play: the playlists that have clips, then the clips. */
const playables = () => [
  ...playlists.all.filter(({ clips }) => clips.length).map(({ id, name, clips }) => ({ id, name, clip: clips[0] })),
  ...clipsOnTv().map(({ id, name }) => ({ id, name, clip: id })),
];
const playableOf = ({ wallpaper }) => playables().find(({ id }) => id === wallpaper);

function scheduleRow(schedule) {
  const playable = playableOf(schedule);
  const name = playable?.name || texts.scheduleNothing;
  const row = textRow(schedule.when, schedule.on ? `${texts.scheduleOn}: ${name}` : name);
  if (schedule.on) row.className = 'added';
  row.prepend(pictureOf(playable?.clip || ''));
  row.append(schedules.editButton(schedule, schedule.when));
  return row;
}

function drawSchedule(schedule) {
  const { id, wallpaper, start, end, days, months, when, on, isSaved } = schedule;
  const playable = playableOf(schedule);
  const isChoosing = !playable || choosingFor === id;
  at('schedule-on').hidden = !on;
  at('schedule-when').textContent = when;
  at('schedule-when').hidden = !when;
  at('schedule-wallpaper').hidden = isChoosing;
  at('schedule-choose').hidden = !isChoosing;
  if (isChoosing) drawRowsToTap(at('schedule-choices'), playables(), chooseWallpaper, (one) => (one === wallpaper ? '\u2713' : null));
  else at('schedule-wallpaper').replaceChildren(chosenRow(playable));
  drawTime(at('schedule-start'), start);
  drawTime(at('schedule-end'), end);
  drawChips('day', days);
  drawChips('month', months);
  at('schedule-first').hidden = schedules.all.findIndex((one) => one.id === id) < 1;
  at('schedule-delete').hidden = !isSaved;
}

function chosenRow({ name, clip }) {
  const row = document.createElement('li');
  const text = document.createElement('div');
  text.className = 'name';
  text.textContent = name;
  const button = document.createElement('button');
  Object.assign(button, { type: 'button', className: 'small', textContent: texts.scheduleChange });
  button.addEventListener('click', () => {
    choosingFor = schedules.edited.id;
    drawSchedule(schedules.edited);
    at('schedule-choices').querySelector('[aria-pressed=true]').focus();
  });
  row.append(pictureOf(clip), text, button);
  return row;
}

function chooseWallpaper(id) {
  choosingFor = '';
  if (id === schedules.edited.wallpaper) drawSchedule(schedules.edited);
  else schedules.order({ do: 'wallpaper', wallpaper: id }, { wallpaper: id });
  at('schedule-wallpaper').querySelector('button').focus();
  scrollTo(0, 0); // The list was long, and the times come next.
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
  const chosen = schedules.edited[`${kind}s`];
  const changed = chosen.includes(number) ? chosen.filter((one) => one !== number) : [...chosen, number];
  schedules.order({ do: kind, [kind]: number }, { [`${kind}s`]: changed });
}

at('schedule-new').addEventListener('click', () => schedules.openNew({ wallpaper: '', start: 0, end: 0, days: [], months: [], when: '', on: false }));
at('schedule-first').addEventListener('click', () => schedules.order({ do: 'first' }));
at('schedule-delete').addEventListener('click', () => {
  if (!confirm(texts.scheduleDelete)) return;
  schedules.order({ do: 'delete' });
  history.back();
});
