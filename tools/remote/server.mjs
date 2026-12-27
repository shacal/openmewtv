import { execFile } from 'node:child_process';
import { randomBytes } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { createServer } from 'node:http';
import { homedir } from 'node:os';
import { join } from 'node:path';
import { parseArgs, promisify } from 'node:util';

const keys = new Map(Object.entries({
  up: 'DPAD_UP', down: 'DPAD_DOWN', left: 'DPAD_LEFT', right: 'DPAD_RIGHT',
  ok: 'DPAD_CENTER', back: 'BACK', guide: 'DPAD_RIGHT', tv: 'TV',
  menu: 'MENU', info: 'INFO', next: 'CHANNEL_UP', previous: 'CHANNEL_DOWN',
  captions: 'CAPTIONS', audio: 'MEDIA_AUDIO_TRACK',
}));
for (const digit of '0123456789') keys.set(digit, digit);

export function target(args) {
  const { values: { port, avd }, tokens } = parseArgs({
    args, tokens: true, options: {
      port: { type: 'string', default: '5580' },
      avd: { type: 'string', default: 'OpenMewTV_API34' },
    },
  });
  if (new Set(tokens.map(t => t.name)).size !== tokens.length ||
      !/^55[5-8][0-9]$/.test(port) || Number(port) < 5554 || Number(port) % 2 !== 0 ||
      (port !== '5580' && !tokens.some(t => t.name === 'avd')) ||
      !/^[a-zA-Z0-9][a-zA-Z0-9_.-]{0,79}$/.test(avd)) {
    throw Error('Usage: node tools/remote/server.mjs [--port 5586 --avd TestTV]');
  }
  return { serial: 'emulator-' + port, avd };
}

const run = promisify(execFile);
export function remote({ serial, avd }, execute = run) {
  const env = { ...process.env };
  const sdk = env.ANDROID_HOME || env.ANDROID_SDK_ROOT || join(homedir(), 'Library/Android/sdk');
  for (const key of ['ADB_SERVER_SOCKET', 'ANDROID_ADB_SERVER_ADDRESS', 'ANDROID_ADB_SERVER_PORT', 'ANDROID_SERIAL'])
    delete env[key];

  async function adb(...args) {
    const { stdout } = await execute(join(sdk, 'platform-tools/adb'), args, {
      env, timeout: 3000, killSignal: 'SIGKILL', encoding: 'utf8', maxBuffer: 65536,
    });
    return stdout;
  }

  async function send(key) {
    if (!keys.has(key)) return 400;
    const devices = await adb('-s', serial, 'devices', '-l');
    const rows = devices.split(/\r?\n/).map(line => line.trim().split(/\s+/))
      .filter(fields => fields[0] === serial);
    const [row] = rows;
    if (rows.length !== 1 || row[1] !== 'device' || row.some(field => field.startsWith('usb:')))
      return 503;
    const transport = row.find(field => /^transport_id:[1-9]\d*$/.test(field));
    if (!transport) return 503;
    const name = await adb('-s', serial, 'emu', 'avd', 'name');
    if (name.replace(/(?:\r?\nOK)?(?:\r?\n)?$/, '') !== avd) return 409;
    // Pin delivery to the checked connection even if the serial gets reused.
    await adb('-t', transport.split(':')[1], 'shell', 'input', 'keyevent', 'KEYCODE_' + keys.get(key));
    return 204;
  }

  const token = randomBytes(32).toString('hex');
  const files = new Map([
    ['/', ['text/html', 'index.html']],
    ['/remote.js', ['text/javascript', 'remote.js']],
    ['/remote.css', ['text/css', 'remote.css']],
  ]);
  for (const [url, [type, file]] of files) {
    const content = readFileSync(new URL(file, import.meta.url), 'utf8');
    files.set(url, [type, content.replace('@token@', token).replace('@target@', avd + ' · ' + serial)]);
  }

  let busy = false;
  const server = createServer({ requestTimeout: 5000 }, async (req, res) => {
    const host = '127.0.0.1:' + server.address().port;
    const origin = 'http://' + host;
    res.setHeader('Cache-Control', 'no-store');
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.setHeader('Content-Security-Policy', "default-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'");
    const end = status => res.writeHead(status).end();
    const headers = req.headersDistinct;
    const matches = (name, value) => headers[name]?.length === 1 && headers[name][0] === value;
    if (!matches('host', host) || (headers.origin && !matches('origin', origin))) return end(403);
    if (req.method === 'GET' && files.has(req.url)) {
      const [type, body] = files.get(req.url);
      return res.writeHead(200, { 'Content-Type': type + '; charset=utf-8' }).end(body);
    }
    if (req.url !== '/key') return end(404);
    if (req.method !== 'POST') return end(405);
    if (!matches('origin', origin) || !matches('x-remote-token', token)) return end(403);
    try {
      let key = '';
      for await (const chunk of req) {
        if (key.length + chunk.length > 16) return end(413);
        key += chunk.toString('latin1');
      }
      if (busy) return end(429);
      busy = true;
      try { end(await send(key)); }
      finally { busy = false; }
    } catch {
      end(503);
    }
  });
  return server;
}

if (import.meta.main) {
  try {
    const server = remote(target(process.argv.slice(2)));
    server.listen(0, '127.0.0.1', () => console.log('http://127.0.0.1:' + server.address().port));
  } catch (error) {
    console.error(error.message);
    process.exitCode = 1;
  }
}
