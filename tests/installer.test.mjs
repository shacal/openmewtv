import test from 'node:test';
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { mkdtempSync, rmSync, symlinkSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { run } from '../devices/strong-srt423.mjs';

const args = ['--serial', 'box.test:1234'];
const names = ['iptv-input.apk', 'openmewtv.apk'];
const line = name => createHash('sha256').update(name).digest('hex') + '  ' + name;
function fixture(t) {
  const dir = mkdtempSync(join(import.meta.dirname, 'test bundle '));
  t.after(() => rmSync(dir, { recursive: true, force: true }));
  const write = (name, value) => writeFileSync(join(dir, name), value);
  names.forEach(name => write(name, name));
  write('SHA256SUMS', names.map(line).join('\r\n'));
  const calls = [];
  const replies = { 'get-state': 'device', 'ro.product.name': 'HY4600_Strong',
    'ro.build.version.sdk': '34', 'ro.build.version.release': '14', 'install-multi-package': 'Success' };
  function adb(cmd, argv, options) {
    assert.equal(cmd, 'adb');
    assert.equal(options.shell, false);
    assert.deepEqual(argv.slice(0, 2), ['-s', args[1]]);
    const command = argv.slice(2);
    calls.push(command);
    return { status: 0, stdout: replies[command[0] === 'shell' ? command[2] : command[0]] };
  }
  return { dir, calls, replies, write, invoke: flags => run([...args, ...flags], adb, dir) };
}

test('bad arguments and help never invoke adb', () => {
  let calls = 0;
  const mock = () => calls++;
  assert.match(run(['--help'], mock), /--serial/);
  for (const flags of [[], ['--apply'], ['--serial'], ...['', '-d', 'any', 'usb', 'local',
    'a;b', 'a b', 'a\nb'].map(s => ['--serial', s]), [...args, ...args],
    [...args, '--apply', '--dry-run'], [...args, '--apply', '--apply'], [...args, '--force']])
    assert.throws(() => run(flags, mock), /--serial/);
  assert.equal(calls, 0);
});

test('dry runs only inspect the named target', t => {
  const f = fixture(t);
  for (const flags of [[], ['--dry-run']]) assert.match(f.invoke(flags), /Dry run passed/);
  assert.equal(f.calls.length, 8);
  assert.ok(f.calls.every(c => c.join(' ') === 'get-state' || c.slice(0, 2).join(' ') === 'shell getprop'));
});

test('apply submits the verified pair in one command without changing HOME', t => {
  const f = fixture(t);
  assert.match(f.invoke(['--apply']), /installed/);
  assert.equal(f.calls.length, 5);
  assert.deepEqual(f.calls.at(-1), ['install-multi-package', '-r', ...names.map(n => join(f.dir, n))]);
});

test('reject offline, wrong product, SDK or release before install', t => {
  for (const key of ['get-state', 'ro.product.name', 'ro.build.version.sdk', 'ro.build.version.release']) {
    const f = fixture(t);
    f.replies[key] = 'unexpected';
    assert.throws(() => f.invoke(['--apply']));
    assert.ok(!f.calls.some(c => c[0].startsWith('install')));
  }
});

test('reject incomplete, ambiguous or unsafe manifests and damaged APKs before adb', t => {
  const f = fixture(t);
  for (const manifest of ['', 'bad', ...names.map(line), ...['./openmewtv.apk', '../other', '/other']
    .map(n => [...names, n].map(line).join('\n'))]) {
    f.write('SHA256SUMS', manifest);
    assert.throws(() => f.invoke(['--apply']), /verification/);
  }
  f.write('SHA256SUMS', names.map(line).join('\n'));
  for (const n of names) {
    f.write(n, 'damaged');
    assert.throws(() => f.invoke(['--apply']), /verification/);
    f.write(n, n);
  }
  rmSync(join(f.dir, names[0]));
  assert.throws(() => f.invoke(['--apply']), /verification/);
  symlinkSync(names[1], join(f.dir, names[0]));
  assert.throws(() => f.invoke(['--apply']), /verification/);
  assert.equal(f.calls.length, 0);
});

test('fail closed without printing child output', t => {
  const f = fixture(t);
  f.replies['install-multi-package'] = 'Failure [private]';
  assert.throws(() => f.invoke(['--apply']), /unconfirmed/);
  assert.throws(() => run(args, () => ({ status: 1, stderr: 'private' }), f.dir), /^Error: ADB failed/);
});
