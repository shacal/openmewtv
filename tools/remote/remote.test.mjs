import test from 'node:test';
import assert from 'node:assert/strict';
import { duplexPair } from 'node:stream';
import { text } from 'node:stream/consumers';
import { remote, target } from './server.mjs';

const demo = ['--port', '5586', '--avd', 'TestTV'];
test('only valid emulator port and name combinations are accepted', () => {
  assert.deepEqual(target([]), { serial: 'emulator-5580', avd: 'OpenMewTV_API34' });
  assert.deepEqual(target(demo), { serial: 'emulator-5586', avd: 'TestTV' });
  for (const args of [['--port', '5586'], ['--avd', '../Other'], ['--port', '5555'],
    ['--serial', 'usb'], [...demo, '--port', '5586'], ['--port', '5580;id']])
    assert.throws(() => target(args));
});

async function fixture(t) {
  const fake = {
    devices: 'List of devices attached\nother device usb:1 transport_id:2\nemulator-5586 device transport_id:9\n',
    name: 'TestTV\r\nOK\r\n', calls: [],
  };
  const server = remote(target(demo), async (file, args, options) => {
    fake.calls.push(args);
    assert.match(file, /\/platform-tools\/adb$/);
    for (const key of ['ADB_SERVER_SOCKET', 'ANDROID_ADB_SERVER_ADDRESS', 'ANDROID_ADB_SERVER_PORT', 'ANDROID_SERIAL'])
      assert.equal(options.env[key], undefined);
    if (fake.fail) throw Error('unavailable');
    return { stdout: args[2] === 'devices' ? fake.devices : fake.name };
  });
  // Exercise the HTTP parser without opening a socket or starting adb.
  t.mock.method(server, 'address', () => ({ port: 43210 }));
  const host = '127.0.0.1:43210';
  async function exchange(method, path, headers, body) {
    const [client, socket] = duplexPair();
    server.emit('connection', socket);
    const lines = Object.entries({ host, connection: 'close', 'content-length': Buffer.byteLength(body), ...headers })
      .filter(([, value]) => value !== undefined).map(([name, value]) => name + ': ' + value);
    client.write([method + ' ' + path + ' HTTP/1.1', ...lines, '', body].join('\r\n'));
    const response = await text(client);
    socket.destroy();
    return response;
  }
  const page = await exchange('GET', '/', {}, '');
  assert.ok(page.includes('Cache-Control: no-store'));
  const token = page.match(/remote-token" content="([a-f0-9]{64})"/)?.[1];
  assert.ok(token);
  fake.post = async (key, headers = {}, method = 'POST', path = '/key') => {
    const response = await exchange(method, path, {
      origin: 'http://' + host, 'x-remote-token': token, ...headers,
    }, key);
    return Number(response.split(' ')[1]);
  };
  return fake;
}

test('rejects invalid HTTP requests before adb', async t => {
  const f = await fixture(t);
  for (const headers of [{host: 'localhost'}, {origin: 'null'}, {origin: undefined}, {'x-remote-token': undefined}, {'x-remote-token': 'wrong'}])
    assert.equal(await f.post('ok', headers), 403);
  assert.equal(await f.post('', {}, 'GET'), 405);
  assert.equal(await f.post('ok', {}, 'POST', '/key?cmd=id'), 404);
  assert.equal(await f.post('x'.repeat(17)), 413);
  for (const key of ['', 'ok\n', 'ok;id', 'KEYCODE_POWER', '__proto__', '123'])
    assert.equal(await f.post(key), 400);
  assert.deepEqual(f.calls, []);
});

test('each key checks serial and exact AVD then uses that transport', async t => {
  const f = await fixture(t);
  for (const [key, code] of [['guide', 'DPAD_RIGHT'], ['audio', 'MEDIA_AUDIO_TRACK'], ['0', '0']]) {
    assert.equal(await f.post(key), 204);
    assert.deepEqual(f.calls.splice(0), [
      ['-s', 'emulator-5586', 'devices', '-l'],
      ['-s', 'emulator-5586', 'emu', 'avd', 'name'],
      ['-t', '9', 'shell', 'input', 'keyevent', 'KEYCODE_' + code],
    ]);
  }
  for (const name of ['TestTVx\nOK', 'TestTV\nNO', 'TestTV ', '']) {
    f.name = name;
    assert.equal(await f.post('ok'), 409);
  }
  assert.ok(f.calls.every(args => !args.includes('shell')));
});

test('offline, ambiguous, USB, missing transport and adb failures block input', async t => {
  const f = await fixture(t);
  for (const devices of ['', f.devices + f.devices, 'emulator-5586 offline transport_id:9',
    'emulator-5586 device usb:2 transport_id:9', 'emulator-5586 device']) {
    f.devices = devices;
    assert.equal(await f.post('ok'), 503);
  }
  f.fail = true;
  assert.equal(await f.post('ok'), 503);
  assert.ok(f.calls.every(args => args[2] === 'devices'));
});
