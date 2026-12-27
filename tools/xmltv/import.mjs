import { execFileSync } from 'node:child_process'
import { createReadStream } from 'node:fs'
import { parseArgs } from 'node:util'
import { pipeline } from 'node:stream/promises'
import { createGunzip } from 'node:zlib'
import sax from 'sax'

class ImportError extends Error {}

function check(ok, message = 'Invalid XMLTV data or import limit exceeded.') {
  if (!ok) throw new ImportError(message)
}

function language(tag) {
  const lower = tag?.toLowerCase() ?? 'und'
  return ['fi', 'fin', 'fi-fi'].includes(lower) ? 'fi' : lower
}

function options([file, ...args]) {
  const { values: { ids, lang = 'fi', serial, apply = false } } = parseArgs({
    args, options: {
      ids: { type: 'string' }, lang: { type: 'string' },
      serial: { type: 'string' }, apply: { type: 'boolean' },
    },
  })
  const selected = ids?.split(',')
  check(file && !file.startsWith('-') && selected?.length <= 128 &&
    selected.every(id => /^[A-Za-z0-9][A-Za-z0-9.@_-]{0,63}$/.test(id)) &&
    /^[a-z]{2,3}(-[a-z0-9]{2,8}){0,3}$/i.test(lang) &&
    apply === (serial !== undefined) &&
    (!apply || /^[A-Za-z0-9][A-Za-z0-9._:-]{0,127}$/.test(serial)))
  return { file, selected: new Set(selected), lang: language(lang), serial }
}

export function timestamp(value) {
  const match = /^(\d{4})(\d\d)(\d\d)(\d\d)(\d\d)(\d\d)?(?:\s*([+-])(\d\d)(\d\d)|\s*Z)?$/.exec(value)
  check(match)
  const [, year, month, day, hour, minute, second = '00', sign, oh = '00', om = '00'] = match
  const iso = `${year}-${month}-${day}T${hour}:${minute}:${second}.000Z`
  const date = new Date(iso)
  check(Number.isFinite(date.getTime()) && date.toISOString() === iso &&
    +oh <= 14 && +om < 60 && (+oh < 14 || +om === 0))
  const offset = (+oh * 60 + +om) * (sign === '-' ? -1 : 1)
  return date.getTime() - offset * 60_000
}

// Retain only bounded, ready-to-send batches until XML and gzip validation finish.
function batches() {
  const payloads = []
  let count = 0, total = 0, bytes = 2
  let rows = []
  function flush() {
    if (!rows.length) return
    const payload = Buffer.from('[' + rows.join(',') + ']').toString('base64')
    total += payload.length
    check(payload.length <= 32768 && total <= 32 * 1024 * 1024)
    payloads.push(payload)
    rows = []
    bytes = 2
  }
  return {
    add(event) {
      check(++count <= 50000)
      const row = JSON.stringify(event)
      const size = Buffer.byteLength(row)
      // 24576 UTF-8 bytes encode to 32768 Base64 characters.
      if (rows.length === 40 || bytes + size + 1 > 24576) flush()
      bytes += size + Number(rows.length > 0)
      check(bytes <= 24576)
      rows.push(row)
    },
    finish() {
      flush()
      return { payloads, count }
    },
  }
}

async function readGuide({ file, selected, lang }) {
  const parser = sax.parser(true, { strictEntities: true })
  const output = batches()
  let depth = 0, root = false, attributes = 0, event, field, content
  parser.onerror = parser.ondoctype = parser.onsgmldeclaration = () => check(false)
  parser.onattribute = () => check(++attributes <= 64)
  parser.onopentag = ({ name, attributes: attrs }) => {
    attributes = 0
    check(++depth <= 32)
    if (depth === 1) {
      check(!root && name === 'tv')
      root = true
    } else if (depth === 2 && name === 'programme' && selected.has(attrs.channel)) {
      event = { id: attrs.channel, start: attrs.start, end: attrs.stop, title: '', description: '' }
    } else if (depth === 3 && event && (name === 'title' || name === 'desc') &&
               language(attrs.lang) === lang) {
      field = name === 'title' ? 'title' : 'description'
      content = ''
    }
  }
  parser.ontext = parser.oncdata = text => {
    if (!field) return
    content += text
    check(content.length <= (field === 'title' ? 256 : 4096))
  }
  parser.onclosetag = () => {
    if (depth === 3 && field) {
      event[field] ||= content.trim().replace(/\s+/gu, ' ')
      field = undefined
    }
    if (depth === 2 && event) {
      if (event.title) {
        event.start = timestamp(event.start)
        event.end = timestamp(event.end)
        check(event.end > event.start)
        output.add(event)
      }
      event = undefined
    }
    depth--
  }

  const decoder = new TextDecoder('utf-8', { fatal: true })
  const streams = [createReadStream(file)]
  if (file.endsWith('.gz')) streams.push(createGunzip())
  await pipeline(...streams, async chunks => {
    let bytes = 0
    for await (const chunk of chunks) {
      bytes += chunk.length
      check(bytes <= 512 * 1024 * 1024)
      parser.write(decoder.decode(chunk, { stream: true }))
    }
    parser.write(decoder.decode()).close()
    check(root && depth === 0)
  })
  return output.finish()
}

function broadcast(serial, payload, execute) {
  let response
  try {
    response = execute('adb', [
      '-s', serial, 'shell', 'am', 'broadcast', '--include-stopped-packages',
      '-n', 'fi.rembo.etvinput/.GuideReceiver', '-a', 'fi.rembo.etvinput.GUIDE',
      '--es', 'guide_b64', payload,
    ], { encoding: 'utf8', stdio: 'pipe', timeout: 30000, maxBuffer: 65536 })
  } catch {
    // Child process errors can contain the complete command and payload.
    throw new ImportError('adb failed. Earlier batches may have been applied.')
  }
  check(/^(?:Broadcast completed:\s*)?result=-1(?:,|\s*$)/m.test(response),
    'Guide broadcast was not confirmed. Earlier batches may have been applied.')
}

export async function run(args, execute = execFileSync) {
  let config
  try {
    config = options(args)
  } catch {
    throw new ImportError('Usage: node tools/xmltv/import.mjs FILE.xml[.gz] --ids ID[,ID] [--lang fi] [--serial SERIAL --apply]')
  }
  const { payloads, count } = await readGuide(config)
  if (config.serial) {
    for (const payload of payloads) broadcast(config.serial, payload, execute)
  }
  return `${config.serial ? 'Applied' : 'Dry run'}: ${count} events in ${payloads.length} batches.`
}

if (import.meta.main) {
  try {
    console.log(await run(process.argv.slice(2)))
  } catch (error) {
    console.error(error instanceof ImportError ? error.message : 'Cannot read or parse XMLTV input.')
    process.exitCode = 1
  }
}
