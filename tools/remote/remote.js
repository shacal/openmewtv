const fi = /^fi(-|$)/i.test(navigator.language);
const t = (en, finnish) => fi ? finnish : en;
document.documentElement.lang = fi ? 'fi' : 'en';
document.title = t('OpenMewTV remote', 'OpenMewTV-kaukosäädin');
const statusLine = document.querySelector('output');
const token = document.querySelector('meta[name=remote-token]').content;
const shortcuts = new Map();
const pending = [];
let sending = false;

function report(message, state = '') {
  statusLine.dataset.state = state;
  statusLine.textContent = message;
}
report(t('Press a key to connect', 'Yhdistä painamalla näppäintä'));

async function press(button) {
  if (pending.length >= 8) return;
  pending.push(button);
  if (sending) return;
  sending = true;
  while (pending.length) {
    const current = pending.shift();
    current.classList.add('pressed');
    report(t('Sending…', 'Lähetetään…'));
    let error;
    try {
      const response = await fetch('/key', {
        method: 'POST', headers: { 'X-Remote-Token': token },
        body: current.value, signal: AbortSignal.timeout(11000),
      });
      if (response.status === 204) {
        report(t('Sent · ', 'Lähetetty · ') + current.ariaLabel, 'ok');
      } else if (response.status === 503) {
        error = t('Check adb and emulator. Press again to retry.', 'Tarkista adb ja emulaattori. Yritä uudelleen.');
      } else if (response.status === 409) {
        error = t('Wrong AVD. Key blocked.', 'Väärä AVD. Painallus estetty.');
      } else if (response.status === 429) {
        error = t('Remote busy. Try again.', 'Säädin on varattu. Yritä uudelleen.');
      } else {
        error = t('Request refused. Reload this page.', 'Pyyntö hylättiin. Päivitä sivu.');
      }
    } catch {
      error = t('Server unreachable. Check the terminal URL.', 'Ei yhteyttä palvelimeen. Tarkista osoite päätteestä.');
    }
    current.classList.remove('pressed');
    if (error) {
      pending.length = 0;
      report(error, 'error');
    }
  }
  sending = false;
}

function add(section, key, label, shortcut, face = label) {
  const button = document.createElement('button');
  button.value = key;
  button.textContent = face;
  button.ariaLabel = label;
  button.title = label + ' · ' + shortcut;
  button.addEventListener('click', () => press(button));
  document.getElementById(section).append(button);
  shortcuts.set(shortcut.toLowerCase(), button);
}

add('pad', 'up', t('Up', 'Ylös'), 'ArrowUp', '▲');
add('pad', 'left', t('Left', 'Vasemmalle'), 'ArrowLeft', '◀');
add('pad', 'ok', 'OK', 'Enter');
add('pad', 'right', t('Right', 'Oikealle'), 'ArrowRight', '▶');
add('pad', 'down', t('Down', 'Alas'), 'ArrowDown', '▼');
add('controls', 'back', t('Back', 'Takaisin'), 'B');
add('controls', 'guide', t('Guide', 'Opas'), 'G');
add('controls', 'tv', 'TV', 'T');
add('controls', 'menu', t('Menu', 'Valikko'), 'M');
add('controls', 'info', t('Info', 'Tiedot'), 'I');
add('controls', 'next', t('Channel up', 'Seuraava kanava'), 'PageUp', t('CH +', 'Kanava +'));
add('controls', 'captions', t('Captions', 'Tekstitys'), 'C');
add('controls', 'audio', t('Audio', 'Ääni'), 'A');
add('controls', 'previous', t('Channel down', 'Edellinen kanava'), 'PageDown', t('CH −', 'Kanava −'));
for (const digit of '1234567890') add('digits', digit, digit, digit);
shortcuts.set('escape', shortcuts.get('b'));
shortcuts.set('+', shortcuts.get('pageup'));
shortcuts.set('-', shortcuts.get('pagedown'));

document.addEventListener('keydown', event => {
  if (event.ctrlKey || event.altKey || event.metaKey || event.isComposing) return;
  if (event.key === 'Enter' && event.target.matches('button, summary')) return;
  const button = shortcuts.get(event.key.toLowerCase());
  if (!button) return;
  event.preventDefault();
  if (!event.repeat) press(button);
});
document.querySelector('summary').textContent = t('Keyboard shortcuts', 'Pikanäppäimet');
document.querySelector('p').textContent = t(
  'Arrows move. Enter selects OK or activates the focused control. Esc/B goes back. G guide · T TV · M menu · I info · C captions · A audio · +/− channel · 0–9 digits',
  'Liiku nuolilla. Enter painaa OK tai aktivoi kohdistetun painikkeen. Esc/B palaa. G opas · T TV · M valikko · I tiedot · C tekstitys · A ääni · +/− kanava · 0–9 numerot',
);
