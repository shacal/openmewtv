import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {verifyCheckout, checkPackage, offlineSigning} from '../ci/offline.mjs';

test('offline signing requires a clean main at the exact release tag', () => {
  const sha = 'a'.repeat(40);
  const state = {
    'symbolic-ref --quiet HEAD': 'refs/heads/main',
    'rev-parse HEAD': sha,
    'rev-parse --verify refs/tags/v1.1.0^{commit}': sha,
    'status --porcelain --untracked-files=all': ''
  };
  const git = (...args) => state[args.join(' ')];
  assert.equal(verifyCheckout(git), sha);
  for (const [key, value] of Object.entries(state)) {
    state[key] = key.startsWith('status') ? '?? unexpected' : 'b'.repeat(40);
    assert.throws(() => verifyCheckout(git));
    state[key] = value;
  }
});

test('missing or malformed certificate pin fails before signing', () => {
  const args = ['--input-dir','inputs','--keystore','store','--password-file','file'];
  assert.throws(() => offlineSigning(args), assert.AssertionError);
  assert.throws(() => offlineSigning([...args,'--cert-sha256','bad']), assert.AssertionError);
});

for (const [module,id,code] of [['app','fi.rembo.openmewtv',18],['iptv-input','fi.rembo.etvinput',5]]) {
  test(module + ' metadata must match both checkout and APK', () => {
    const xml = readFileSync(new URL('../' + module + '/AndroidManifest.xml',import.meta.url),'utf8');
    const info = "package: name='" + id + "' versionCode='" + code + "' versionName='1.1.0' platformBuildVersionName='14'";
    checkPackage(xml,info,id,code);
    for (const field of [id, String(code), '1.1.0']) {
      assert.throws(() => checkPackage(xml.replace(field,'wrong'),info,id,code));
      assert.throws(() => checkPackage(xml,info.replace(field,'wrong'),id,code));
    }
  });
}
