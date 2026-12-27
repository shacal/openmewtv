import { execFileSync, spawn } from 'node:child_process';
import { accessSync, constants } from 'node:fs';
import { homedir } from 'node:os';
import { join } from 'node:path';
import { setTimeout as sleep } from 'node:timers/promises';
import { parseArgs } from 'node:util';

const serial = 'emulator-5580';
const sdk = process.env.ANDROID_HOME || process.env.ANDROID_SDK_ROOT || join(homedir(), 'Library/Android/sdk');
const env = { ...process.env };
for (const key of ['ADB_SERVER_SOCKET', 'ANDROID_ADB_SERVER_ADDRESS', 'ANDROID_ADB_SERVER_PORT', 'ANDROID_SERIAL'])
  delete env[key];

const usage = 'node tools/tv-emulator.mjs start [--play] [--guide] [--avd NAME] | stop [--avd NAME]';
const app = 'fi.rembo.openmewtv';
const input = 'fi.rembo.etvinput';

function adb(args, timeout = 5000) {
  return execFileSync(join(sdk, 'platform-tools/adb'), ['-s', serial, ...args], {
    env, timeout, killSignal: 'SIGKILL', encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'],
  }).trim();
}

function verify(avd) {
  const name = adb(['emu', 'avd', 'name']).replace(/\r?\nOK$/, '');
  if (name !== avd) throw Error(`Refusing ${serial}: expected ${avd}, got ${name || 'no AVD name'}`);
}

async function boot(avd) {
  let child, failure;
  if (state() === undefined) {
    console.log(`Starting ${avd} on ${serial}`);
    child = spawn(join(sdk, 'emulator/emulator'), ['-avd', avd, '-port', '5580', '-no-snapshot', '-cores', '4', '-no-boot-anim'], {
      env, detached: true, stdio: 'ignore',
    });
    child.on('error', error => { failure = error; });
    child.unref();
  }
  const deadline = Date.now() + 180_000;
  while (Date.now() < deadline) {
    await sleep(1000);
    if (failure) throw failure;
    if (child && (child.exitCode !== null || child.signalCode)) throw Error(`Emulator exited. Check AVD ${avd} and ports 5580–5581.`);
    if (!online()) continue;
    verify(avd);
    if (adb(['shell', 'getprop', 'sys.boot_completed']) === '1') return;
  }
  throw Error(`Timed out booting ${avd} on ${serial}`);
}

function state() {
  const row = adb(['devices', '-l']).split('\n').find(line => line.split(/\s+/)[0] === serial);
  if (row?.includes('usb:')) throw Error('Refusing USB transport');
  return row?.split(/\s+/)[1];
}

function online() {
  return state() === 'device';
}

async function main() {
  const { values: { avd, play, guide, help }, positionals } = parseArgs({
    allowPositionals: true,
    options: {
      avd: { type: 'string', default: 'OpenMewTV_API34' },
      play: { type: 'boolean' }, guide: { type: 'boolean' }, help: { type: 'boolean' },
    },
  });
  if (help) return console.log(usage);
  const [command] = positionals;
  if (positionals.length !== 1 || !['start', 'stop'].includes(command) ||
      (command === 'stop' && (play || guide)) || !/^[\w][\w.-]*$/.test(avd)) throw Error(usage);

  function run(...args) {
    if (!online()) throw Error(`${serial} is not online`);
    verify(avd);
    return adb(args, args[0] === 'install' ? 90_000 : 30_000);
  }

  if (command === 'stop') {
    console.log(run('emu', 'kill'));
    return;
  }

  const apks = ['app/out/openmewtv.apk', 'iptv-input/out/iptv-input.apk']
    .map(path => join(import.meta.dirname, '..', path));
  for (const apk of apks) accessSync(apk, constants.R_OK);
  await boot(avd);

  for (const apk of apks) {
    console.log(`Installing ${apk}`);
    run('install', '-r', apk);
  }
  run('shell', 'pm', 'grant', app, 'android.permission.READ_TV_LISTINGS');
  const result = run('shell', 'am', 'broadcast', '--include-stopped-packages',
    '-n', `${input}/.InitReceiver`, '-a', `${input}.INIT`);
  if (!/Broadcast completed: result=-1\b/.test(result)) throw Error(`IPTV setup failed: ${result}`);
  const launch = run('shell', 'am', 'start', '-W', '-n', `${app}/.MainActivity`, '-a', `${app}.CHANNELS`);
  if (!/^Status: ok\s*$/m.test(launch)) throw Error(launch);
  console.log('Opened CHANNELS');
  if (play || guide) await sleep(2000);
  if (play) run('shell', 'input', 'keyevent', 'KEYCODE_9', 'KEYCODE_9', 'KEYCODE_ENTER');
  if (play && guide) await sleep(3000);
  if (guide) run('shell', 'input', 'keyevent', 'KEYCODE_DPAD_RIGHT');
}

main().catch(error => {
  console.error(error.message);
  process.exitCode = 1;
});
