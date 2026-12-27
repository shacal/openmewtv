#!/usr/bin/env node
import { execFileSync } from 'node:child_process';
import { randomBytes } from 'node:crypto';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

if (process.argv.length !== 2) throw Error('Usage: node tools/build-debug.mjs');

const root = path.resolve(import.meta.dirname, '..');
const sdk = path.resolve(process.env.ANDROID_HOME || process.env.ANDROID_SDK_ROOT ||
  path.join(os.homedir(), 'Library/Android/sdk'));
const signer = path.join(sdk, 'build-tools/36.1.0/apksigner');
const run = (cmd, ...args) => execFileSync(cmd, args, {
  cwd: root, env: { ...process.env, ANDROID_HOME: sdk }, stdio: ['ignore', 'inherit', 'inherit'],
});

const dir = path.join(root, '.local/debug-signing');
const store = path.join(dir, 'debug.p12');
const password = path.join(dir, 'password');
const alias = 'openmewtv-debug';
fs.mkdirSync(dir, { recursive: true, mode: 0o700 });
const pair = [store, password].map(file => fs.lstatSync(file, { throwIfNoEntry: false }));
if (pair.every(stat => !stat)) {
  fs.writeFileSync(password, randomBytes(32).toString('hex') + '\n', { flag: 'wx', mode: 0o600 });
  run('keytool', '-genkeypair', '-keystore', store, '-storetype', 'PKCS12',
    '-storepass:file', password, '-keypass:file', password, '-alias', alias,
    '-keyalg', 'RSA', '-keysize', '2048', '-validity', '10000',
    '-dname', 'CN=OpenMewTV Developer Debug');
  fs.chmodSync(store, 0o600);
} else if (!pair.every(stat => stat?.isFile() && stat.size > 0)) {
  throw Error('Incomplete debug signing files. Restore both debug.p12 and password in .local/debug-signing/.');
}

for (const [module, name] of [['app', 'openmewtv'], ['iptv-input', 'iptv-input']]) {
  const apk = `${module}/out/${name}.apk`;
  run(process.execPath, `${module}/build.mjs`, '--unsigned');
  run(signer, 'sign', '--ks', store, '--ks-key-alias', alias, '--ks-pass', 'file:' + password,
    '--out', apk, `${module}/out/unsigned.apk`);
  run(signer, 'verify', apk);
  console.log(`Verified debug APK ${apk}`);
}
