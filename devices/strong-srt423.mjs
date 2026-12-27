#!/usr/bin/env node
import { spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { lstatSync, readFileSync, realpathSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = realpathSync(fileURLToPath(new URL('../', import.meta.url)));
const apks = ['iptv-input.apk', 'openmewtv.apk'];
const usage = 'node devices/strong-srt423.mjs --serial SERIAL [--dry-run | --apply]';
class Problem extends Error {}

function verify(dir) {
  try {
    const manifest = join(dir, 'SHA256SUMS');
    if (!lstatSync(manifest).isFile()) throw new Error();
    const seen = new Set();
    for (const line of readFileSync(manifest, 'utf8').split(/\r?\n/)) {
      if (!line) continue;
      const match = /^([a-f0-9]{64}) [ *](?:\.\/)?([a-z0-9._/-]+)$/i.exec(line);
      if (!match) throw new Error();
      const [, digest, name] = match;
      if (seen.has(name) || name.split('/').some(part => !part || part === '.' || part === '..'))
        throw new Error();
      seen.add(name);
      const file = join(dir, name);
      if (!lstatSync(file).isFile() || realpathSync(file) !== file) throw new Error();
      const hash = createHash('sha256').update(readFileSync(file)).digest('hex');
      if (hash !== digest.toLowerCase()) throw new Error();
    }
    if (!apks.every(name => seen.has(name) && lstatSync(join(dir, name)).size > 0)) throw new Error();
  } catch {
    throw new Problem('Bundle verification failed. Check SHA256SUMS and both APKs.');
  }
}

export function run(args, execute = spawnSync, dir = root) {
  if (args.length === 1 && args[0] === '--help') return usage;
  let serial, mode;
  for (let i = 0; i < args.length; i++) {
    const arg = args[i];
    if (arg === '--serial' && serial === undefined) serial = args[++i];
    else if ((arg === '--apply' || arg === '--dry-run') && !mode) mode = arg;
    else throw new Problem(usage);
  }
  if (!serial || !/^[A-Za-z0-9_\[][-A-Za-z0-9_.:\[\]%]{0,254}$/.test(serial)
      || /^(usb|local|any)$/i.test(serial)) throw new Problem(usage);

  function adb(...command) {
    const result = execute('adb', ['-s', serial, ...command], {
      shell: false, encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'],
      timeout: command[0] === 'install-multi-package' ? 120000 : 15000,
    });
    if (result.error || result.status !== 0 || !result.stdout)
      throw new Problem('ADB failed. Check authorization, Platform-Tools and installed versions.');
    return result.stdout.trim();
  }

  verify(dir);
  if (adb('get-state') !== 'device') throw new Problem('ADB target is not ready.');
  const prop = key => adb('shell', 'getprop', key);
  if (prop('ro.product.name') !== 'HY4600_Strong' || prop('ro.build.version.sdk') !== '34'
      || prop('ro.build.version.release') !== '14')
    throw new Problem('Expected HY4600_Strong running Android 14 (API 34).');
  if (mode !== '--apply') return 'Dry run passed. Checksums and target match. No installation requested.';
  verify(dir);
  const output = adb('install-multi-package', '-r', ...apks.map(name => join(dir, name)));
  if (!/(?:^|\n)Success$/.test(output)) throw new Problem('Installation unconfirmed. Verify both packages.');
  return 'Both APKs installed. Verify playback before changing defaults.';
}

if (import.meta.main) {
  try { console.log(run(process.argv.slice(2))); }
  catch (error) {
    console.error(error instanceof Problem ? error.message : 'Installer failed.');
    process.exitCode = 1;
  }
}
