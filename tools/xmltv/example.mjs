// Fixed half-hour boundaries keep repeated imports idempotent.
const slot = 30 * 60 * 1000
const now = Math.floor(Date.now() / slot) * slot
const stamp = i => new Date(now + i * slot).toISOString().slice(0, 19).replace(/\D/g, '') + ' +0000'
const ids = ['hls-demo', 'apple.gear1', 'apple.gear2']
console.log('<tv>')
for (const id of ids) console.log(`<channel id="${id}"><display-name>${id}</display-name></channel>`)
for (const [i, id] of ids.entries()) {
  for (let j = 0; j < 4; j++) {
    console.log(`<programme channel="${id}" start="${stamp(j)}" stop="${stamp(j + 1)}">
  <title lang="sv">Testprogram</title><desc lang="sv">Svensk beskrivning</desc>
  <title lang="fi">Testiohjelma ${i + 1}.${j + 1}</title><desc lang="fi">Suomenkielinen ohjelmakuvaus</desc>
</programme>`)
  }
}
console.log('</tv>')
