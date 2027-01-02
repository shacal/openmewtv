#!/usr/bin/env node
import { execFileSync } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

const here = import.meta.dirname;
const sdk = process.env.ANDROID_HOME || path.join(os.homedir(), 'Library/Android/sdk');
const jar = path.join(sdk, 'platforms/android-34/android.jar');
const tool = name => path.join(sdk, 'build-tools/36.1.0', name);
const run = (cmd, ...args) => execFileSync(cmd, args, { cwd: here, stdio: 'inherit' });
const files = (dir, suffix) => fs.readdirSync(path.join(here, dir), { recursive: true })
  .filter(name => name.endsWith(suffix)).map(name => path.join(dir, name));

const args = process.argv.slice(2);
if (args.length && (args.length !== 1 || args[0] !== '--unsigned')) {
  throw Error('Usage: node build.mjs [--unsigned]');
}
fs.rmSync(path.join(here, 'out'), { recursive: true, force: true });
fs.mkdirSync(path.join(here, 'out/classes'), { recursive: true });
const numbers = new Set();
const keys = new Set();
const aliases = new Map();
const rows = [];
function addLineup(source) {
  const lines = fs.readFileSync(path.join(here, source), 'utf8').split(/\r\n?|\n/);
  for (const [index, row] of lines.entries()) {
    if (!row.trim()) continue;
    rows.push(row);
    if (row.startsWith('#')) continue;
    const [number, key, ...names] = row.split('\t');
    const at = source + ':' + (index + 1);
    if (!/^[1-9]\d*$/.test(number) || Number(number) > 2147483647 || numbers.has(number))
      throw Error(at + ': invalid or duplicate channel number');
    if (!key || !/^[a-z0-9]+$/.test(key) || keys.has(key))
      throw Error(at + ': invalid or duplicate logo key');
    numbers.add(number);
    keys.add(key);
    if (!names.length) throw Error(at + ': missing alias');
    for (const name of names) {
      // Match Lineup.key so an extra row cannot override an existing station.
      const alias = name.trim().replace(/\s+HD$/i, '').trim().toLowerCase();
      if (!alias || /[\x00-\x1f\x7f]/.test(name)) throw Error(at + ': invalid alias');
      if (aliases.has(alias) && aliases.get(alias) !== key) throw Error(at + ': conflicting alias');
      aliases.set(alias, key);
    }
  }
}
addLineup('res/raw/lineup.tsv');
const extra = '../.local/lineup.tsv';
const localAssets = process.env.OPENMEWTV_PUBLIC_BUILD !== '1';
if (localAssets && fs.existsSync(path.join(here, extra))) addLineup(extra);
fs.cpSync(path.join(here, 'res'), path.join(here, 'out/res'), { recursive: true });
fs.writeFileSync(path.join(here, 'out/res/raw/lineup.tsv'), rows.join('\n') + '\n');
fs.mkdirSync(path.join(here, 'out/assets/logos'), { recursive: true });
const guide = path.join(here, '../.local/guide.tsv');
if (localAssets && fs.existsSync(guide)) {
  const mapped = new Set(), feeds = new Map(), ids = new Set(), lines = [];
  for (const line of fs.readFileSync(guide, 'utf8').split(/\r?\n/)) {
    if (!line.trim() || line.startsWith('#')) continue;
    const [key, id, language, source, unexpected] = line.split('\t');
    const url = URL.parse(source);
    if (!keys.has(key) || mapped.has(key) || !id || !/^[\w.@+-]{1,128}$/.test(id) ||
        !language || !/^(?:-|[a-z]{2,3}(?:-[a-zA-Z]{2})?)$/.test(language) ||
        unexpected !== undefined || !url || url.protocol !== 'https:' ||
        url.username || url.password || url.search || url.hash || source !== url.href)
      throw Error('Invalid or duplicate guide mapping at row ' + (lines.length + 1));
    if ((feeds.has(source) && feeds.get(source) !== language) || ids.has(source + '\t' + id))
      throw Error('Use one language per feed and unique XMLTV IDs per source');
    mapped.add(key);
    ids.add(source + '\t' + id);
    feeds.set(source, language);
    if (feeds.size > 8 || mapped.size > 256) throw Error('Too many XMLTV mappings');
    lines.push(line);
  }
  fs.writeFileSync(path.join(here, 'out/assets/guide.tsv'), lines.join('\n'));
}
for (const key of localAssets ? keys : []) {
  const file = path.join(here, '../.local/logos', key + '.png');
  if (fs.existsSync(file)) fs.copyFileSync(file, path.join(here, 'out/assets/logos', key + '.png'));
}
fs.copyFileSync(path.join(here, '../THIRD_PARTY.md'), path.join(here, 'out/res/raw/third_party.txt'));
fs.copyFileSync(path.join(here, '../LICENSE'), path.join(here, 'out/res/raw/gpl_license.txt'));
fs.copyFileSync(path.join(here, '../NOTICE'), path.join(here, 'out/res/raw/project_notice.txt'));
run(tool('aapt2'), 'compile', '--dir', 'out/res', '-o', 'out/resources.zip');
run(tool('aapt2'), 'link', '-o', 'out/base.apk', '--manifest', 'AndroidManifest.xml',
  '-A', 'out/assets', '-I', jar, '--java', 'out/generated', 'out/resources.zip');
run('javac', '--release', '8', '-Xlint:-options', '-classpath', jar,
  '-d', 'out/classes', ...files('src', '.java'), ...files('out/generated', '.java'));
run(tool('d8'), '--thread-count', '4', '--release', '--min-api', '28', '--lib', jar, '--output', 'out',
  ...files('out/classes', '.class'));
run('zip', '-q', '-j', 'out/base.apk', 'out/classes.dex');
run(tool('zipalign'), '-f', '4', 'out/base.apk', 'out/unsigned.apk');
