'use strict';

/** The lists on the TV that this phone changes. In each, one thing at a time is open, in a part of the page of its own. */
const lists = [];
let changes = 0; // What the TV said before the latest one does not count any more.

const isInList = () => lists.some(({ edited }) => edited);
const clipsOnTv = () => JSON.parse(shownOnTv);
/** What is tapped goes to the end, or out again. */
const toggled = (all, one) => (all.includes(one) ? all.filter((other) => other !== one) : [...all, one]);

/**
 * [name] is the part of the page for the thing that is open, and where its changes go. [route] gives the whole list.
 * [about] goes along with every change. [gone] is for a thing that was deleted on the TV. [draw] shows the thing that is
 * open, and [drawAll] the list, which also depends on [others].
 */
function listOnTv({ name, route, gone, about, draw, drawAll, others = () => [] }) {
  const problem = at(`${name}-problem`);
  let shown = '';
  let opened = null; // As it was before its first change.
  let orders = Promise.resolve(); // One after the other, so that quick taps count in their order.
  let waiting = 0;
  const list = { name, route, all: [], edited: null }; // All as the TV has them. A new one is saved with its first change.
  lists.push(list);

  /** Not while a tap is on its way: the TV does not have it yet. */
  list.show = (found) => {
    const now = JSON.stringify([found, others()]) + shownOnTv;
    if (waiting || now === shown) return;
    shown = now;
    list.all = found[route];
    at(`${route}-part`).hidden = clipsOnTv().length === 0;
    drawAll(found);
    if (!list.edited) return;
    const same = list.all.find(({ id }) => id === list.edited.id);
    if (!same && list.edited.isSaved) return history.back(); // Deleted on the TV.
    list.edited = same ? { ...same, isSaved: true } : opened;
    draw(list.edited);
  };

  list.open = (thing) => {
    opened = thing;
    list.edited = thing;
    problem.hidden = true;
    history.pushState(null, ''); // The phone's own Back closes this, not the page.
    show('add');
    draw(thing);
    scrollTo(0, 0);
  };

  /** Without https, a browser has no crypto.randomUUID. */
  list.openNew = (thing) => {
    const id = [...crypto.getRandomValues(new Uint8Array(16))].map((byte) => byte.toString(16).padStart(2, '0')).join('');
    list.open({ ...thing, id, isSaved: false });
  };

  /** Shows the [change] at once, and has the TV make it. */
  list.order = (what, change = {}) => {
    const body = JSON.stringify({ id: list.edited.id, ...about(list.edited), ...what });
    list.edited = { ...list.edited, ...change };
    draw(list.edited);
    waiting += 1;
    changes += 1;
    problem.hidden = true;
    orders = orders.then(async () => {
      let status = 0;
      try {
        ({ status } = await fetch(name, { method: 'POST', headers: { 'X-Loopivy-Session': session }, body }));
      } catch { /* The TV is away. */ }
      waiting -= 1;
      changes += 1;
      if (status !== 200) {
        problem.textContent = { 404: gone, 507: texts.notSaved }[status] || texts.gone;
        problem.hidden = false;
      }
      if (waiting) return;
      shown = ''; // What did not work out goes back to what the TV has.
      try {
        const answer = await fetch(route, { headers: { 'X-Loopivy-Session': session } });
        if (answer.ok) list.show(await answer.json());
      } catch { /* The page says by itself that the TV is away. */ }
    });
  };

  list.editButton = (thing, text) => {
    const button = document.createElement('button');
    button.type = 'button';
    button.className = 'small';
    button.textContent = texts.edit;
    button.setAttribute('aria-label', texts.editNamed.replace('%s', text));
    button.addEventListener('click', () => list.open({ ...thing, isSaved: true }));
    return button;
  };

  at(name).addEventListener('submit', (event) => {
    event.preventDefault();
    document.activeElement.blur(); // Done on the keyboard.
  });
  at(`${name}-done`).addEventListener('click', () => history.back());
  window.addEventListener('popstate', () => {
    if (!list.edited) return;
    list.edited = null;
    show('add');
  });
  return list;
}

/** A row that is a button as a whole, with room for a mark at its end. [clip] gives the picture, if there is one. */
function rowToTap({ id, name, clip }, onTap) {
  const row = document.createElement('li');
  const button = document.createElement('button');
  Object.assign(button, { type: 'button', value: id });
  const text = document.createElement('span');
  text.className = 'name';
  text.textContent = name;
  const mark = document.createElement('span');
  mark.className = 'mark';
  button.append(...(clip === undefined ? [] : [pictureOf(clip)]), text, mark);
  button.addEventListener('click', onTap);
  row.append(button);
  return row;
}

/** Makes the rows again only when they changed, so that the focus stays. [markOf] gives null for one that is not in. */
function drawRowsToTap(rows, things, onTap, markOf) {
  const wanted = JSON.stringify(things);
  if (rows.dataset.shown !== wanted) {
    rows.dataset.shown = wanted;
    rows.replaceChildren(...things.map((thing) => rowToTap(thing, () => onTap(thing.id))));
  }
  rows.querySelectorAll('button').forEach((button) => {
    const mark = markOf(button.value);
    button.setAttribute('aria-pressed', mark !== null);
    button.lastChild.textContent = mark ?? '';
  });
}
