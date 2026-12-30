'use strict';

/** While the card is open, it follows whether the TV reaches the app. */
const APP_MILLIS = 2000;
const KEY_BYTES = 16;

let appKey = ''; // Of the link between the app and the TV. The same one as long as the page is open, for a second press.
let ticket = Promise.resolve(''); // For sending the key. It works once.

const newAppKey = () => btoa(String.fromCharCode(...crypto.getRandomValues(new Uint8Array(KEY_BYTES))))
  .replaceAll('+', '-').replaceAll('/', '_').replaceAll('=', '');

const askForTicket = async () => (await ask('sign-in')).text();

/** Only the app with this name can open the link, so no other one gets the key. */
function readyLink() {
  appKey ||= newAppKey();
  ticket = askForTicket().catch(() => '');
  const missing = encodeURIComponent('https://github.com/valeng/loopivy/releases/latest');
  at('app-link').href = `intent://link/${appKey}#Intent;scheme=loopivy;package=${texts.app};S.browser_fallback_url=${missing};end`;
}

/** The browser follows the link meanwhile, and the page can end up in the background. */
async function tellTv() {
  try {
    const text = JSON.stringify({ ticket: await ticket, app: appKey });
    const answer = await ask('app', { method: 'POST', body: seal(text, key), keepalive: true });
    if (answer.status === 422) showAppPart('app-scan'); // The TV has another key by now.
  } catch {
    at('app-state').textContent = texts.gone;
  }
  readyLink();
}

function showAppPart(shown) {
  ['app-android', 'app-scan', 'app-steps'].forEach((id) => { at(id).hidden = id !== shown; });
}

async function followApp() {
  while (!at('app').hidden) {
    try {
      const answer = await ask('app');
      const state = answer.ok ? await answer.json() : 'none';
      const words = { here: texts.appHere, away: texts.appAway, phone_too_old: texts.appPhoneTooOld, tv_too_old: texts.appTvTooOld };
      at('app-state').textContent = words[state] ?? '';
    } catch { /* The page says by itself that the TV is away. */ }
    await new Promise((resolve) => setTimeout(resolve, APP_MILLIS));
  }
}

at('app-open').addEventListener('click', () => {
  const isOpen = !at('app').hidden;
  showCard('app');
  if (!/Android/.test(navigator.userAgent)) return showAppPart('app-android');
  if (!key) return showAppPart('app-scan');
  showAppPart('app-steps');
  readyLink();
  if (!isOpen) followApp();
});
at('app-link').addEventListener('click', tellTv);
