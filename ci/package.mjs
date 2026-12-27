import {execFileSync as exec} from 'node:child_process';
import fs from 'node:fs';
import {createHash,randomBytes} from 'node:crypto';
import assert from 'node:assert/strict';
import path from 'node:path';
import os from 'node:os';
import {offlineSigning} from './offline.mjs';

const mode = process.argv[2];
assert(['rehearsal','release','offline'].includes(mode));
const live = mode === 'release';
const offline = mode === 'offline';
if (offline) process.umask(0o077);
const env = process.env;
const destination = path.resolve('.local',mode);
const temp = fs.mkdtempSync(path.join(os.tmpdir(),'omtv-'));
const dist = offline ? path.join(temp,'signed') : destination;
const bundle = path.join(temp,'OpenMewTV');
const ks = path.join(temp,'sign.jks');
const signer = path.join(env.ANDROID_HOME || path.join(os.homedir(),'Library/Android/sdk'),'build-tools/36.1.0/apksigner');
const run = (exe,args,opts={}) => exec(exe,args,{encoding:'utf8',...opts});
const sum = file => createHash('sha256').update(fs.readFileSync(file)).digest('hex');
const manifest = (root,names) => fs.writeFileSync(path.join(root,'SHA256SUMS'),names.map(n=>sum(path.join(root,n))+'  '+n+'\n').join(''));
const copy = (src,dest) => {
  assert(fs.lstatSync(src).isFile());
  fs.mkdirSync(path.dirname(dest),{recursive:true});
  fs.copyFileSync(src,dest);
};
try {
  let local;
  if (offline) {
    local = offlineSigning(process.argv.slice(3),signer,temp);
    assert(!fs.existsSync(destination));
    assert.equal(fs.realpathSync('.local'),path.resolve('.local'));
    assert.equal(sum('.local/deps/snakeyaml-2.6-sources.jar'),'cd719ff3e52eec48ef7c541ba4f178c2eff0f6719fd0abe4f4e44bde41138ca2');
  }
  const versions = ['app','iptv-input'].map(m=>fs.readFileSync(m+'/AndroidManifest.xml','utf8').match(/android:versionName="([^"]+)"/)[1]);
  assert.equal(versions[0],versions[1]);
  if(live){
    assert.equal(env.GITHUB_REPOSITORY,'shacal/openmewtv');
    assert.equal(env.GITHUB_REF_PROTECTED,'true');
    assert.match(versions[0],/^\d+\.\d+\.\d+$/);
    assert.equal(env.GITHUB_REF,'refs/tags/v'+versions[0]);
    assert.match(env.RELEASE_CERT_SHA256 || '',/^[a-f0-9]{64}$/i);
    assert(env.RELEASE_PASSWORD && env.RELEASE_KEYSTORE_BASE64);
    assert(fs.existsSync('LICENSE'));
    fs.writeFileSync(ks,Buffer.from(env.RELEASE_KEYSTORE_BASE64,'base64'),{mode:0o600});
    delete env.RELEASE_KEYSTORE_BASE64;
  } else if (!offline) {
    env.RELEASE_PASSWORD = randomBytes(24).toString('hex');
    run('keytool',['-genkeypair','-keystore',ks,'-storepass:env','RELEASE_PASSWORD','-keypass:env','RELEASE_PASSWORD','-alias','rehearsal','-dname','CN=OpenMewTV NON RELEASE','-validity','2','-keyalg','RSA','-keysize','2048']);
  }
  fs.mkdirSync(bundle);
  fs.rmSync(dist,{recursive:true,force:true});
  fs.mkdirSync(dist,{recursive:true});
  const names = ['openmewtv.apk','iptv-input.apk'];
  let expected = live ? env.RELEASE_CERT_SHA256.toLowerCase() : local?.pin;
  for(const [i,name] of names.entries()){
    const output = path.join(dist,name);
    const credentials = local?.signingArgs ?? ['--ks',ks,'--ks-pass','env:RELEASE_PASSWORD'];
    const input = local?.inputs[i] ?? (i?'iptv-input':'app')+'/out/unsigned.apk';
    const quiet = offline ? {stdio:['ignore','pipe','pipe']} : {};
    run(signer,['sign','--v4-signing-enabled','false',...credentials,'--out',output,input],quiet);
    const report = run(signer,['verify','--print-certs',output],quiet);
    const cert = report.match(/Signer #1 certificate SHA-256 digest: ([a-f0-9]{64})/i)[1].toLowerCase();
    if (offline) assert.equal(report.match(/Signer #\d+ certificate SHA-256 digest:/gi)?.length,1);
    expected ??= cert;
    assert.equal(cert,expected);
    copy(output,path.join(bundle,name));
  }
  delete env.RELEASE_PASSWORD;
  const files = ['devices/strong-srt423.mjs','devices/strong-srt423.md','DEVICES.md','CONTRIBUTING.md','docs/tv-emulator.md','SECURITY.md','CONTRIBUTORS.md','THIRD_PARTY.md','app/res/raw/apache_license.txt','docs/iptv-import.md','iptv-input/README.md'];
  files.push('LICENSE','NOTICE');
  for(const dir of ['tools/iptv-config','tools/xmltv']){
    for(const f of ['package.json','package-lock.json','import.mjs','README.md']) files.push(dir+'/'+f);
  }
  files.push('tools/iptv-config/channels.example.yaml','tools/iptv-config/import.test.mjs','tools/xmltv/example.mjs','tools/xmltv/import.test.mjs','tools/xmltv/kava.mjs','tools/xmltv/kava.test.mjs');
  for(const file of files) copy(file,path.join(bundle,file));
  manifest(bundle,[...names,...files]);
  run('shasum',['-a','256','-c','SHA256SUMS'],{cwd:bundle});
  const zip = live || offline ? 'openmewtv.zip' : 'NON-RELEASE.zip';
  run('zip',['-qr',path.join(dist,zip),'OpenMewTV'],{cwd:temp});
  run('unzip',['-t',path.join(dist,zip)]);
  const source = 'openmewtv-source.zip';
  const archive = path.join(dist,source);
  if(live) assert.equal(run('git',['rev-parse','HEAD']).trim(),env.GITHUB_SHA);
  assert.equal(run('git',['status','--porcelain','--untracked-files=no']).trim(),'');
  run('git',['archive','--format=zip','--prefix=OpenMewTV/','-o',archive,'HEAD']);
  const jar = 'snakeyaml-2.6-sources.jar';
  const target = path.join(temp,'OpenMewTV','third-party',jar);
  fs.mkdirSync(path.dirname(target),{recursive:true});
  if(fs.existsSync('.local/deps/'+jar)) copy('.local/deps/'+jar,target);
  else {
    assert(!offline);
    const response = await fetch('https://repo.maven.apache.org/maven2/org/yaml/snakeyaml/2.6/'+jar);
    if (!response.ok) throw Error('Maven HTTP '+response.status);
    fs.writeFileSync(target,Buffer.from(await response.arrayBuffer()));
  }
  assert.equal(sum(target),'cd719ff3e52eec48ef7c541ba4f178c2eff0f6719fd0abe4f4e44bde41138ca2');
  run('zip',['-q',archive,'OpenMewTV/third-party/'+jar],{cwd:temp});
  const entries = run('unzip',['-Z1',archive]);
  assert.doesNotMatch(entries,/\/(?:baseline\/|\.local\/|tools\/baseline.mjs|docs\/mewtv-plus.svg)|\.(?:apk|jks|keystore|pem)$/im);
  for(const name of ['LICENSE','NOTICE','app/build.mjs','iptv-input/build.mjs','third-party/'+jar])
    assert(entries.split('\n').includes('OpenMewTV/'+name));
  run('unzip',['-t',archive]);
  manifest(dist,[...names,zip,source]);
  if (offline) {
    local.recheck();
    fs.mkdirSync(destination);
    for (const name of [...names,zip,source,'SHA256SUMS']) copy(path.join(dist,name),path.join(destination,name));
  }
  console.log(mode,versions[0],expected);
} catch (error) {
  if (!offline) throw error;
  console.error('Offline signing failed. Check main, tag, artifact, dependencies, output directory and credentials. See MAINTAINERS.md.');
  process.exitCode = 1;
} finally {
  fs.rmSync(temp,{recursive:true,force:true});
}
