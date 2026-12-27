import { readFileSync, statSync } from 'node:fs'

// Parse inert page data only. Do not execute provider scripts.
function section(data, field) {
  const marker = '"' + field + '":'
  const pos = data.indexOf(marker)
  if (pos < 0) throw Error()
  const start = pos + marker.length
  let quoted = false, depth = 0
  for (let i = start; i < data.length; i++) {
    const c = data[i]
    if (quoted && c === '\\') { i++; continue }
    if (c === '"') quoted = !quoted
    if (quoted) continue
    if (c === '[' || c === '{') depth++
    if ((c === ']' || c === '}') && --depth === 0) return JSON.parse(data.slice(start, i + 1))
  }
  throw Error()
}

function time(value) {
  if (!/T.*(?:Z|[+-]\d\d:\d\d)$/.test(value)) throw Error()
  return new Date(value).toISOString().slice(0, 19).replace(/\D/g, '') + ' +0000'
}

const escape = s => s.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;')

export function convert(html, mappings) {
  const data = [...html.matchAll(/self\.__next_f\.push\((\[.*?\])\)<\/script>/g)]
    .map(match => JSON.parse(match[1])).filter(row => row[0] === 1).map(row => row[1]).join('')
  const channels = section(data, 'initialChannels')
  const listings = section(data, 'initialProgrammes')
  const ids = new Set(), headers = [], rows = []
  for (const pair of mappings) {
    if (!/^[a-z0-9_-]+=[A-Za-z0-9][A-Za-z0-9.@_-]{0,63}$/.test(pair)) throw Error()
    const [slug, id] = pair.split('=')
    const matches = channels.filter(c => c.canonical_name === slug)
    if (matches.length !== 1 || ids.has(id)) throw Error()
    ids.add(id)
    const channel = matches[0]
    const events = listings[channel.id]
    if (!Array.isArray(events) || !events.length) throw Error()
    headers.push(`<channel id="${id}"><display-name>${escape(channel.display_name)}</display-name></channel>`)
    const starts = new Set()
    for (const event of events) {
      const start = time(event.start_ts), end = time(event.end_ts)
      if (end <= start || !event.title.trim() || starts.has(start)) throw Error()
      starts.add(start)
      rows.push(`<programme channel="${id}" start="${start}" stop="${end}"><title lang="et">${escape(event.title)}</title></programme>`)
    }
  }
  if (!rows.length) throw Error()
  return ['<tv>', ...headers, ...rows, '</tv>'].join('\n')
}

if (import.meta.main) {
  try {
    const [file, ...mappings] = process.argv.slice(2)
    if (statSync(file).size > 16 * 1024 * 1024) throw Error()
    console.log(convert(readFileSync(file, 'utf8'), mappings))
  } catch {
    console.error('Check the saved Kava.ee page, schedule and slug=channel.id mappings.')
    process.exitCode = 1
  }
}
