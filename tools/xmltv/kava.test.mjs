import { test } from 'node:test'
import assert from 'node:assert/strict'
import { convert } from './kava.mjs'

test('extract a selected channel from inert page fragments and convert to UTC', () => {
  const page = JSON.stringify({
    initialChannels: [{ id: 'one', canonical_name: 'station', display_name: 'A & B' }],
    initialProgrammes: { one: [{
      title: 'Title <x>', start_ts: '2026-01-01T10:00:00+02:00', end_ts: '2026-01-01T11:00:00+02:00',
    }] },
  })
  const html = [page.slice(0, 40), page.slice(40)].map(part =>
    '<script>self.__next_f.push(' + JSON.stringify([1, part]) + ')</script>').join('')
  const result = convert(html, ['station=sample1'])
  assert.match(result, /20260101080000 \+0000/)
  assert.match(result, /A &amp; B/)
  assert.match(result, /Title &lt;x&gt;/)
  assert.throws(() => convert(html, ['missing=sample1']))
  assert.throws(() => convert(html, ['station=sample1', 'station=sample1']))
  assert.throws(() => convert('<script>alert(1)</script>', ['station=sample1']))
})
