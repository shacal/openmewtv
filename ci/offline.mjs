import assert from 'node:assert/strict';
import {execFileSync, spawnSync} from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import {parseArgs} from 'node:util';

export function verifyCheckout(git) {
  assert.equal(git('symbolic-ref', '--quiet', 'HEAD'), 'refs/heads/main');
  const head = git('rev-parse', 'HEAD');
  assert.match(head, /^[a-f0-9]{40}$/);
  assert.equal(git('rev-parse', '--verify', 'refs/tags/v1.0.0^{commit}'), head);
  assert.equal(git('status', '--porcelain', '--untracked-files=all'), '');
  return head;
}

export function checkPackage(manifest, badging, id, code) {
  assert(manifest.includes('package="' + id + '"'));
  assert(manifest.includes('android:versionName="1.0.0"'));
  assert(manifest.includes('android:versionCode="' + code + '"'));
  assert.equal(badging.match(/^package: name='([^']+)'/m)?.[1], id);
  assert.equal(badging.match(/^package: .* versionCode='([^']+)'/m)?.[1], String(code));
  assert.equal(badging.match(/^package: .* versionName='([^']+)'/m)?.[1], '1.0.0');
}

export function offlineSigning(args, signer, temp) {
  const keys = ['input-dir', 'keystore', 'password-file', 'cert-sha256'];
  assert.equal(args.length, keys.length * 2);
  const {values} = parseArgs({args, options: Object.fromEntries(keys.map(k => [k, {type:'string'}]))});
  assert(keys.every(key => values[key]));
  const pin = values['cert-sha256'].toLowerCase();
  assert.match(pin, /^[a-f0-9]{64}$/);
  const git = (...argv) => execFileSync('git', argv, {encoding:'utf8', stdio:['ignore','pipe','pipe']}).trim();
  const head = verifyCheckout(git);
  const root = fs.realpathSync(values['input-dir']);
  assert.equal(path.basename(root), 'unsigned-tv-' + head);
  const ks = fs.realpathSync(values.keystore);
  const pass = fs.realpathSync(values['password-file']);
  for (const file of [ks, pass]) {
    assert(fs.statSync(file).isFile());
    assert(!file.startsWith(fs.realpathSync('.') + path.sep));
  }
  const packages = [['app', 'fi.rembo.openmewtv', 17], ['iptv-input', 'fi.rembo.etvinput', 4]];
  const inputs = packages.map(([module,id,code]) => {
    const file = path.join(root, module, 'out', 'unsigned.apk');
    assert.equal(fs.realpathSync(file), file);
    assert(fs.statSync(file).isFile());
    const snapshot = path.join(temp, module + '-unsigned.apk');
    fs.copyFileSync(file, snapshot);
    const verification = spawnSync(signer, ['verify', snapshot], {stdio:'ignore'});
    assert.equal(verification.status, 1, 'Expected an unsigned APK');
    const entries = execFileSync('unzip', ['-Z1', snapshot], {encoding:'utf8',stdio:['ignore','pipe','pipe']});
    assert.doesNotMatch(entries, /^(?:assets\/|META-INF\/.*\.(?:SF|RSA|DSA|EC)$)|\.(?:so|apk)$/im);
    const badging = execFileSync(path.join(path.dirname(signer),'aapt2'), ['dump','badging',snapshot],
      {encoding:'utf8',stdio:['ignore','pipe','pipe']});
    checkPackage(fs.readFileSync(module + '/AndroidManifest.xml','utf8'), badging, id, code);
    return snapshot;
  });
  return {pin, inputs, signingArgs:['--ks',ks,'--ks-pass','file:' + pass],
    recheck: () => assert.equal(verifyCheckout(git), head)};
}
