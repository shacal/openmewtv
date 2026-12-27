import { test } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { execFileSync } from 'node:child_process';

process.chdir(import.meta.dirname);
const read = file => fs.readFileSync(file, 'utf8');

test('only the public HLS demo is embedded', () => {
  const sources = fs.readdirSync('../src').map(f => read('../src/' + f)).join('\n');
  assert.deepEqual(sources.match(/https:\/\/[a-z0-9][^"]+\.m3u8/g),
    ['https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_4x3/bipbop_4x3_variant.m3u8']);
  for (const locale of ['values', 'values-fi'])
    assert.match(read('../res/' + locale + '/strings.xml'), /<string name="hls_demo">HLS Demo<\/string>/);
  for (const name of ['EtvService', 'InitReceiver', 'Playlist', 'Channel'])
    assert.doesNotMatch(read('../src/' + name + '.java'), /Log\.|System\.(out|err)/);
});

test('explicit privileged receiver and independent input', () => {
  const manifest = read('../AndroidManifest.xml');
  assert.match(manifest, /<receiver[^>]+android:permission="android.permission.DUMP"\s*\/>/);
  assert.match(manifest, /<service[^>]+android:permission="android.permission.BIND_TV_INPUT"/);
  assert.doesNotMatch(manifest, /HOME|tvlauncher|WRITE_SECURE_SETTINGS/);
  assert.match(read('../res/xml/input.xml'), /fi\.rembo\.etvinput\.SetupActivity/);
});

test('host simulation of registration and playback', () => {
  // Compile the actual method bodies against package-local stand-ins. The
  // separate unsigned build checks the Android signatures and resources.
  fs.mkdirSync('../out', { recursive: true });
  const dir = fs.mkdtempSync('../out/check-');
  try {
    const jar = process.env.SNAKEYAML_JAR || '../../.local/deps/snakeyaml-2.6.jar';
    const sources = ['Channel', 'EtvService', 'Playlist', 'InitReceiver', 'YamlChannels'].map(name => {
      const file = dir + '/' + name + '.java';
      fs.writeFileSync(file, read('../src/' + name + '.java')
        .replace(/^import android\..*;$/gm, ''));
      return file;
    });
    execFileSync('javac', ['-cp', jar, '-d', dir, 'Simulation.java', 'ImportTest.java', ...sources], { stdio: 'inherit' });
    execFileSync('java', ['-ea', '-cp', dir + path.delimiter + jar, 'fi.rembo.etvinput.ImportTest'], { stdio: 'inherit' });
    execFileSync('java', ['-ea', '-cp', dir, 'fi.rembo.etvinput.Simulation'], { stdio: 'inherit' });
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});
