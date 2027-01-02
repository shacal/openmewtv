import {execFileSync as exec} from 'node:child_process';
import fs from 'node:fs';
import {createHash} from 'node:crypto';
import assert from 'node:assert/strict';
const run = (cmd, ...args) => exec(cmd,args,{stdio:'inherit'});
const jar = '.local/deps/snakeyaml-2.6.jar';
if (!fs.existsSync(jar)) {
  const response = await fetch('https://repo.maven.apache.org/maven2/org/yaml/snakeyaml/2.6/snakeyaml-2.6.jar');
  if (!response.ok) throw Error('Maven HTTP ' + response.status);
  const bytes = Buffer.from(await response.arrayBuffer());
  assert.equal(createHash('sha256').update(bytes).digest('hex'),'c8f7a98e7394adda02f6317249710e4d1b4c7a25aa8c7eace0c2eea52eb8bf85');
  fs.mkdirSync('.local/deps',{recursive:true});
  fs.writeFileSync(jar,bytes);
}
process.env.OPENMEWTV_PUBLIC_BUILD = '1';
delete process.env.SNAKEYAML_JAR;
for (const module of ['app','iptv-input']) {
  run('node',module+'/build.mjs','--unsigned');
  const apk = module+'/out/unsigned.apk';
  const read = path => exec('unzip',['-p',apk,path]);
  assert.deepEqual(read('res/raw/gpl_license.txt'),fs.readFileSync('LICENSE'));
  assert.deepEqual(read('res/raw/project_notice.txt'),fs.readFileSync('NOTICE'));
  assert.deepEqual(read('res/raw/apache_license.txt'),fs.readFileSync('app/res/raw/apache_license.txt'));
  assert.deepEqual(read('res/raw/third_party.txt'),fs.readFileSync('THIRD_PARTY.md'));
  assert.doesNotMatch(exec('unzip',['-Z1',apk]).toString(),/^assets\/|\.so$|\.apk$/m);
  if (module === 'app') assert.equal(read('res/raw/lineup.tsv').toString().trim(),fs.readFileSync('app/res/raw/lineup.tsv','utf8').trim());
}
if (process.argv.includes('--build-only')) process.exit(0);
run('node','app/test/locales.mjs');
const tests = fs.globSync('app/test/*Test.java');
const sources = 'LogoLight Channel ChannelNumber ChannelFilter TrackChoice RemoteKeys RemoteShortcuts Lineup GuideLayout GuideDays WatchPlan OneShot RestartLimit FinnishXml HybridGuide'.split(' ');
run('javac','--release','8','-d','app/out/test',...sources.map(s=>'app/src/'+s+'.java'),...tests);
for(const file of tests) run('java','-ea','-cp','app/out/test','fi.rembo.openmewtv.'+file.split('/').pop().slice(0,-5));
run('node','--test','--test-concurrency=1','iptv-input/test/check.mjs',...fs.globSync(['tools/*/*.test.mjs','tests/*.test.mjs']));
