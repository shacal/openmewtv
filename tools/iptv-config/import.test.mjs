import assert from 'node:assert/strict'
import { fileURLToPath } from 'node:url'
import test from 'node:test'
import { playlist, run } from './import.mjs'

const file = fileURLToPath(new URL('./channels.example.yaml', import.meta.url))
const args = [file, '--serial', 'emulator-5580', '--apply']
const row = { id: 'A@SD', number: 904, name: "Ääni & TV's (1)+", url: 'https://tv.example/live.m3u8' }
const config = (...channels) => JSON.stringify({ version: 1, channels })

test('matches the receiver format', () => {
  const { encoded } = playlist(config(row))
  assert.equal(Buffer.from(encoded, 'base64').toString(),
    `#EXTM3U\n#EXTINF:-1 tvg-id="A@SD" tvg-chno="904",${row.name}\n${row.url}`)
})

test('strict single YAML document with no tags or aliases', () => {
  const tail = '\nchannels: ' + JSON.stringify([row])
  for (const version of ['2', '"1"', '!!int 1', '!private 1', '&a 1', '*a', '1\nversion: 1', '1\nextra: true']) {
    assert.throws(() => playlist('version: ' + version + tail))
  }
  assert.throws(() => playlist(config(row) + '\n---\n' + config(row)))
  assert.throws(() => playlist(config()))
})

test('validates fields and uniqueness', () => {
  for (const change of [
    { other: true }, { id: undefined }, { id: '@bad' }, { id: 'x'.repeat(65) },
    { number: '904' }, { number: 903 }, { number: 999 }, { number: 10000 },
    { name: 'End ' }, { name: 'A\nB' }, { name: 1 },
  ]) assert.throws(() => playlist(config({ ...row, ...change })))
  for (const url of ['http://tv.example/a.m3u8', ...[
    'tv.local/a', '127.0.0.1/a', 'bad-.example/a', 'tv.example/.a', 'tv.example/a//b',
    'user@tv.example/a', 'tv.example/a?b', 'tv.example:443/a',
  ].map(path => 'https://' + path + '.m3u8')]) assert.throws(() => playlist(config({ ...row, url })))
  const second = { ...row, id: 'a@SD', number: 9999, url: 'https://tv.example/b.m3u8' }
  assert.equal(playlist(config(row, second)).count, 2)
  for (const key of ['id', 'number', 'url']) {
    assert.throws(() => playlist(config(row, { ...second, [key]: row[key] })))
  }
})

test('limits both count and encoded size', () => {
  const rows = Array.from({ length: 65 }, (_, i) => ({
    ...row, id: 'id' + i, number: 1000 + i, url: `https://tv.example/${i}.m3u8`,
  }))
  assert.throws(() => playlist(config(...rows)))
  rows.pop()
  assert.equal(playlist(config(...rows)).count, 64)
  assert.throws(() => playlist(config(...rows.map(r => ({
    ...r, name: '語'.repeat(64), url: r.url.replace('.m3u8', 'a'.repeat(240) + '.m3u8'),
  })))))
})

test('only explicit apply can call adb', () => {
  let calls = 0
  const mock = () => { calls++ }
  assert.match(run([file], mock), /Dry run.*2/)
  for (const flags of [['--apply'], ['--serial', 'x'], ['--serial', '', '--apply'], ['--serial', '-d', '--apply']]) {
    assert.throws(() => run([file, ...flags], mock), /Usage/)
  }
  assert.throws(() => run([file + '.missing', ...args.slice(1)], mock), /^Error: Cannot read or validate IPTV configuration\.$/)
  assert.equal(calls, 0)
})

test('checks the broadcast result and suppresses sensitive errors', () => {
  const result = run(args, (command, argv, options) => {
    assert.equal(command, 'adb')
    assert.deepEqual(argv.slice(0, -1), [
      '-s', 'emulator-5580', 'shell', 'am', 'broadcast', '--include-stopped-packages',
      '-n', 'fi.rembo.etvinput/.InitReceiver', '-a', 'fi.rembo.etvinput.INIT', '--es', 'playlist_b64',
    ])
    assert.match(Buffer.from(argv.at(-1), 'base64').toString(), /gear2\/prog_index/)
    assert.equal(options.stdio[2], 'ignore')
    return 'Broadcast completed: result=-1, data="content://android.media.tv/channel/1"'
  })
  assert.match(result, /Imported 2/)
  for (const mock of [() => 'Broadcast completed: result=0', () => { throw Error('private payload') }]) {
    assert.throws(() => run(args, mock), /^Error: ADB failed or the IPTV receiver did not confirm the import\.$/)
  }
})
