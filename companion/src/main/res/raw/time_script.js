'use strict';

/** Times are in microseconds, as the TV counts them. */
const SECOND = 1e6;
const STEP = SECOND / 10;

const clock = (time) => {
  const tenths = Math.round(time / STEP);
  return `${Math.floor(tenths / 600)}:${(tenths % 600 / 10).toFixed(1).padStart(4, '0')}`;
};

/** NaN when it is no time. Many languages write a comma for the decimal point. */
const timeIn = (minutes, seconds) =>
  (minutes || seconds ? (Number(minutes) * 60 + Number(seconds.replace(',', '.'))) * SECOND : NaN);

/** Safari leaves a field active when a button is pressed, so what was typed there would not count yet. */
const finishTyping = () => document.activeElement?.blur();

function timeField(name, inputMode, enterKeyHint) {
  const field = document.createElement('input');
  Object.assign(field, { inputMode, enterKeyHint, autocomplete: 'off', maxLength: 5 });
  field.setAttribute('aria-label', name);
  // So that typing replaces it. Some browsers put the cursor somewhere after the focus, so the press selects it again.
  for (const event of ['focus', 'click']) field.addEventListener(event, () => field.select());
  return field;
}

/**
 * Lets the user type the time of [id]. Minutes and seconds are apart, because the number keys of a phone have no colon.
 * [take] gets the time when the user is done with both, so that half a time moves nothing. Returns what shows a time.
 */
function typedTime(id, take) {
  const group = at(`${id}-time`);
  const minutes = timeField(texts.minutes, 'numeric', 'next');
  const seconds = timeField(texts.seconds, 'decimal', 'done');
  let shown = '';
  const show = () => { [minutes.value, seconds.value] = shown.split(':'); };

  group.append(minutes, ':', seconds);
  group.addEventListener('focusout', ({ relatedTarget }) => {
    if (group.contains(relatedTarget)) return;
    const time = timeIn(minutes.value, seconds.value);
    if (`${minutes.value}:${seconds.value}` !== shown && time >= 0) take(time);
    show();
  });
  group.addEventListener('keydown', (event) => {
    if (event.key !== 'Enter') return;
    event.preventDefault(); // It would send the form.
    if (event.target === minutes) seconds.focus();
    else finishTyping();
  });
  return (time) => {
    shown = time;
    show();
  };
}
