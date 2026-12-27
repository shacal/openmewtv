import { test } from 'node:test'
import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { gzipSync } from 'node:zlib'
import { run, timestamp } from './import.mjs'

const cli = fileURLToPath(new URL('./import.mjs', import.meta.url))
const select = ['--ids', 'sample1,hls-demo']
const apply = ['--serial', 'private-device', '--apply']
function fixture(t, xml, gzip = false) {
  const dir = mkdtempSync(import.meta.dirname + '/fixture-')
  t.after(() => rmSync(dir, { recursive: true }))
  const file = dir + '/private.xml' + (gzip ? '.gz' : '')
  writeFileSync(file, gzip ? gzipSync(xml) : xml)
  return file
}

function programme(body, id = 'sample1') {
  return `<programme channel="${id}" start="20261227013000 +0200" stop="20261227001500 +0000">${body}</programme>`
}
const title = '<title lang="fi">private-title</title>'

async function collect(file, ...args) {
  const batches = []
  await run([file, ...select, ...args, ...apply], (cmd, argv, opts) => {
    assert.equal(cmd, 'adb')
    assert.equal(opts.stdio, 'pipe')
    assert.deepEqual(argv.slice(0, -1), [
      '-s', 'private-device', 'shell', 'am', 'broadcast', '--include-stopped-packages',
      '-n', 'fi.rembo.etvinput/.GuideReceiver', '-a', 'fi.rembo.etvinput.GUIDE', '--es', 'guide_b64',
    ])
    const encoded = argv.at(-1)
    assert.ok(encoded.length <= 32768)
    const batch = JSON.parse(Buffer.from(encoded, 'base64').toString('utf8'))
    assert.ok(batch.length <= 40)
    batches.push(batch)
    return 'Broadcast completed: result=-1, data="ok"\n'
  })
  return batches
}

test('gzip, exact IDs, Finnish aliases, independent field selection and untagged opt-in', async t => {
  const body = '<title lang="sv">Hej</title><title>Hi</title><desc>Here</desc>' +
    '<desc lang="fin">Yksi &amp; kaksi</desc><title lang="FI-fi"><![CDATA[Öitä]]></title>' +
    '<desc lang="sv">Där</desc>'
  const file = fixture(t, '<tv>' + programme(body) + programme(title, 'hls-demo') +
    programme(title, 'Sample1') + programme(title, 'custom:sample1') +
    programme('<title lang="sv">Bara</title>') + '</tv>', true)
  const [events] = await collect(file)
  assert.deepEqual(events[0], {
    id: 'sample1', start: Date.UTC(2026, 11, 26, 23, 30), end: Date.UTC(2026, 11, 27, 0, 15),
    title: 'Öitä', description: 'Yksi & kaksi',
  })
  assert.equal(events.length, 2)
  assert.equal(events[1].id, 'hls-demo')
  assert.equal(events[1].description, '')
  const [[und]] = await collect(file, '--lang', 'und')
  assert.deepEqual([und.title, und.description], ['Hi', 'Here'])
  const [[sv]] = await collect(file, '--lang', 'sv')
  assert.deepEqual([sv.title, sv.description], ['Hej', 'Där'])
})

test('timestamps validate calendar dates and offsets', () => {
  assert.equal(timestamp('202402292330 -0330'), Date.UTC(2024, 2, 1, 3))
  assert.equal(timestamp('20240229233000'), Date.UTC(2024, 1, 29, 23, 30))
  for (const bad of ['20230229000000', '20240101240000', '20240101000000 +0160', '']) {
    assert.throws(() => timestamp(bad))
  }
})

test('both batch limits account for UTF-8 bytes and JSON escaping', async t => {
  const small = fixture(t, '<tv>' + programme(title).repeat(81) + '</tv>')
  assert.deepEqual((await collect(small)).map(b => b.length), [40, 40, 1])
  const big = programme(title + '<desc lang="fi">' + '雪"'.repeat(2000) + '</desc>')
  const batches = await collect(fixture(t, '<tv>' + big.repeat(17) + '</tv>'))
  assert.ok(batches.length > 1)
  assert.equal(batches.flat().length, 17)
})

test('invalid input fails before any broadcast', async t => {
  let calls = 0
  for (const xml of [
    '<!DOCTYPE tv [<!ENTITY x "private">]><tv/>',
    '<tv>' + programme(title).repeat(41) + '<broken></tv>',
    '<tv>' + programme(title).replace('001500', '000000').replace('+0000', '+0300') + '</tv>',
    '<tv>' + programme(title.replace('private-title', 'x'.repeat(257))) + '</tv>',
    '<tv/><tv/>', '<tv>&unknown;</tv>', '<wrong/>',
  ]) {
    await assert.rejects(run([fixture(t, xml), ...select, ...apply], () => calls++))
  }
  const damaged = fixture(t, '', true)
  const gzip = gzipSync('<tv>' + programme(title).repeat(1000) + '</tv>')
  gzip[gzip.length - 8] ^= 1
  writeFileSync(damaged, gzip)
  await assert.rejects(run([damaged, ...select, ...apply], () => calls++))
  assert.equal(calls, 0)
})

test('CLI defaults to dry run and redacts errors', t => {
  const file = fixture(t, '<tv>' + programme(title) + '</tv>')
  const invoke = args => spawnSync(process.execPath, [cli, ...args], {
    encoding: 'utf8', env: { PATH: '' },
  })
  const dry = invoke([file, ...select])
  assert.equal(dry.status, 0)
  assert.equal(dry.stdout, 'Dry run: 1 events in 1 batches.\n')
  for (const args of [[file, ...select, '--apply'], [file, ...select, ...apply.slice(0, 2)],
    [file, '--ids', 'a,,b'], [file, '--private'], [file + '.missing', ...select],
    [fixture(t, '<tv>&private;</tv>'), ...select]]) {
    const result = invoke(args)
    assert.equal(result.status, 1)
    assert.doesNotMatch(result.stdout + result.stderr, /private|sample1/)
  }
})

test('stop on missing success or child error without exposing argv', async t => {
  const file = fixture(t, '<tv>' + programme(title).repeat(41) + '</tv>')
  for (const result of ['result=-10', 'result=0', '', null]) {
    let calls = 0
    await assert.rejects(run([file, ...select, ...apply], (_, argv) => {
      calls++
      if (result === null) throw new Error(argv.join(' '))
      return result
    }), error => !/private|guide_b64/.test(error.message))
    assert.equal(calls, 1)
  }
})
