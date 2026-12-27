#!/usr/bin/env node
import { execFileSync } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import { createHash } from 'node:crypto';
import path from 'node:path';

const here = import.meta.dirname;
const sdk = process.env.ANDROID_HOME || path.join(os.homedir(), 'Library/Android/sdk');
const jar = path.join(sdk, 'platforms/android-34/android.jar');
const tool = name => path.join(sdk, 'build-tools/36.1.0', name);
const run = (cmd, ...args) => execFileSync(cmd, args, { cwd: here, stdio: 'inherit' });
const files = (dir, suffix) => fs.readdirSync(path.join(here, dir), { recursive: true })
  .filter(name => name.endsWith(suffix)).map(name => path.join(dir, name));

const yaml = path.resolve(process.env.SNAKEYAML_JAR || path.join(here, '../.local/deps/snakeyaml-2.6.jar'));
if (!fs.existsSync(yaml) || createHash('sha256').update(fs.readFileSync(yaml)).digest('hex') !==
    'c8f7a98e7394adda02f6317249710e4d1b4c7a25aa8c7eace0c2eea52eb8bf85') {
  throw Error('Provide the pinned SnakeYAML 2.6 jar via SNAKEYAML_JAR. See iptv-input/README.md');
}
const args = process.argv.slice(2);
let keys;
if (args.length === 2 && args[0] === '--sign-dir' && args[1] && !args[1].startsWith('-')) {
  keys = path.resolve(args[1]);
  for (const file of ['release.jks', 'password']) {
    fs.accessSync(path.join(keys, file), fs.constants.R_OK);
  }
} else if (args.length !== 1 || args[0] !== '--unsigned') {
  throw Error('Usage: node build.mjs --unsigned | --sign-dir DIR');
}
fs.rmSync(path.join(here, 'out'), { recursive: true, force: true });
fs.mkdirSync(path.join(here, 'out/classes'), { recursive: true });
fs.cpSync(path.join(here, 'res'), path.join(here, 'out/res'), { recursive: true });
fs.mkdirSync(path.join(here, 'out/res/raw'), { recursive: true });
fs.copyFileSync(path.join(here, '../app/res/raw/apache_license.txt'), path.join(here, 'out/res/raw/apache_license.txt'));
fs.copyFileSync(path.join(here, '../THIRD_PARTY.md'), path.join(here, 'out/res/raw/third_party.txt'));
fs.copyFileSync(path.join(here, '../LICENSE'), path.join(here, 'out/res/raw/gpl_license.txt'));
fs.copyFileSync(path.join(here, '../NOTICE'), path.join(here, 'out/res/raw/project_notice.txt'));
run(tool('aapt2'), 'compile', '--dir', 'out/res', '-o', 'out/resources.zip');
run(tool('aapt2'), 'link', '-o', 'out/base.apk', '--manifest', 'AndroidManifest.xml',
  '-I', jar, '--java', 'out/generated', 'out/resources.zip');
run('javac', '--release', '8', '-Xlint:-options', '-classpath', [jar, yaml].join(path.delimiter),
  '-d', 'out/classes', ...files('src', '.java'), ...files('out/generated', '.java'));
run(tool('d8'), '--thread-count', '4', '--release', '--min-api', '28', '--lib', jar, '--output', 'out',
  yaml, ...files('out/classes', '.class'));
run('zip', '-q', '-j', 'out/base.apk', 'out/classes.dex');
run(tool('zipalign'), '-f', '4', 'out/base.apk', 'out/unsigned.apk');
if (keys) {
  run(tool('apksigner'), 'sign', '--ks', path.join(keys, 'release.jks'),
    '--ks-pass', 'file:' + path.join(keys, 'password'), '--out', 'out/iptv-input.apk', 'out/unsigned.apk');
  run(tool('apksigner'), 'verify', 'out/iptv-input.apk');
}
