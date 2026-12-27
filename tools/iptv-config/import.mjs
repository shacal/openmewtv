import { execFileSync } from 'node:child_process'
import { readFileSync } from 'node:fs'
import { isAlias, isMap, isScalar, parseDocument, visit } from 'yaml'

function check(valid) {
  if (!valid) throw new Error('Invalid playlist')
}

function fields(value, keys) {
  check(value instanceof Map && value.size === keys.length)
  return keys.map(key => {
    check(value.has(key))
    return value.get(key)
  })
}

function validUrl(url) {
  if (typeof url !== 'string') return false
  const match = /^https:\/\/([a-z0-9.-]{3,253})\/[A-Za-z0-9_./-]{1,256}\.m3u8$/.exec(url)
  if (!match || url.includes('/.') || url.slice(8).includes('//')) return false
  // Check DNS labels without normalizing the path or host.
  const labels = match[1].split('.')
  const tld = labels.pop()
  return labels.length > 0 && /^[a-z]{2,63}$/.test(tld)
    && !['localhost', 'local', 'internal', 'home', 'lan', 'arpa'].includes(tld)
    && labels.every(label => /^[a-z0-9](?:[a-z0-9-]*[a-z0-9])?$/.test(label))
}

export function playlist(source) {
  const doc = parseDocument(source, { prettyErrors: false, logLevel: 'error' })
  check(!doc.errors.length && !doc.warnings.length && doc.directives.yaml.version === '1.2')
  visit(doc, (_, node) => {
    check(!isAlias(node) && !node?.tag && !node?.anchor)
    if (isMap(node)) {
      for (const { key } of node.items) check(isScalar(key) && typeof key.value === 'string')
    }
    if (isScalar(node) && typeof node.value === 'number') check(/^[0-9]+$/.test(node.source))
  })
  const [version, channels] = fields(doc.toJS({ mapAsMap: true }), ['version', 'channels'])
  check(version === 1 && Array.isArray(channels) && channels.length >= 1 && channels.length <= 64)
  const ids = new Set()
  const numbers = new Set()
  const urls = new Set()
  const lines = ['#EXTM3U']
  for (const channel of channels) {
    const [id, number, name, url] = fields(channel, ['id', 'number', 'name', 'url'])
    check(typeof id === 'string' && id !== 'hls-demo' && /^[A-Za-z0-9][A-Za-z0-9.@_-]{0,63}$/.test(id))
    check(Number.isInteger(number) && number >= 904 && number <= 9999 && number !== 999)
    check(typeof name === 'string' && /^[\p{L}0-9][\p{L}0-9 .&'()+_-]{0,63}$/u.test(name) && !name.endsWith(' '))
    check(validUrl(url))
    check(!ids.has(id) && !numbers.has(number) && !urls.has(url))
    ids.add(id)
    numbers.add(number)
    urls.add(url)
    lines.push(`#EXTINF:-1 tvg-id="${id}" tvg-chno="${number}",${name}`, url)
  }
  const encoded = Buffer.from(lines.join('\n')).toString('base64')
  check(encoded.length <= 32768)
  return { count: channels.length, encoded }
}

export function run(args, execute = execFileSync) {
  const [file, flag, serial, apply] = args
  const applying = args.length === 4 && flag === '--serial' && apply === '--apply'
    && /^[a-zA-Z0-9_\[\]:.][a-zA-Z0-9_.:\[\]-]*$/.test(serial)
  if (!file || file.startsWith('-') || (args.length !== 1 && !applying)) {
    throw new Error('Usage: node tools/iptv-config/import.mjs FILE [--serial SERIAL --apply]')
  }

  let data
  try {
    data = playlist(new TextDecoder('utf-8', { fatal: true }).decode(readFileSync(file)))
  } catch {
    throw new Error('Cannot read or validate IPTV configuration.')
  }
  if (!applying) return `Dry run succeeded for ${data.count} channel(s).`

  try {
    const output = execute('adb', [
      '-s', serial, 'shell', 'am', 'broadcast', '--include-stopped-packages',
      '-n', 'fi.rembo.etvinput/.InitReceiver', '-a', 'fi.rembo.etvinput.INIT',
      '--es', 'playlist_b64', data.encoded,
    ], { encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore'], timeout: 30000 })
    if (!/^Broadcast completed: result=-1(?:,|\s*$)/m.test(output)) throw new Error()
  } catch {
    throw new Error('ADB failed or the IPTV receiver did not confirm the import.')
  }
  return `Imported ${data.count} channel(s).`
}

if (import.meta.main) {
  try {
    console.log(run(process.argv.slice(2)))
  } catch (error) {
    console.error(error.message)
    process.exitCode = 1
  }
}
