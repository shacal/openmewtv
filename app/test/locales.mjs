import fs from 'node:fs';
import assert from 'node:assert/strict';
import path from 'node:path';
// Symbols, formats and names that other languages take from English.
const shared = new Set('app_name station now_playing starred guide_range track_numbered watch_mark guide_clock guide_day guide_date iptv bar_seconds hls_demo'.split(' '));
const old = {iw: 'he', in: 'id', tl: 'fil', pt: 'pt-BR'};
const config = fs.readFileSync(path.resolve(import.meta.dirname, '../res/xml/locales.xml'), 'utf8');
const listed = [...config.matchAll(/android:name="([\w-]+)"/g)].map(match => match[1]).sort();
for (const module of ['app','iptv-input']) {
  const root = path.resolve(import.meta.dirname, '../..', module, 'res');
  const keys = folder => fs.readdirSync(path.join(root, folder)).flatMap(file => {
    const xml = fs.readFileSync(path.join(root, folder, file),'utf8');
    return [...xml.matchAll(/<string name="(\w+)">([^<]*)<\/string>/g)].map(([,name,value]) => {
      assert.ok(value.trim());
      return [name, (value.match(/%\d+\$[sd]/g) || []).sort()];
    });
  }).sort();
  const base = keys('values');
  assert.ok(base.length);
  assert.deepEqual(keys('values-fi'),base);
  const translated = base.filter(([name]) => !shared.has(name));
  const folders = fs.readdirSync(root).filter(name => name.startsWith('values-') && name !== 'values-fi');
  for (const folder of folders) assert.deepEqual(keys(folder), translated, `${module} ${folder}`);
  const tags = folders.map(name => name.slice(7).replace('-r', '-')).map(name => old[name] || name);
  assert.deepEqual([...tags, 'en', 'fi'].sort(), listed, `${module} languages differ from locales.xml`);
  console.log(module,base.length,'strings checked in',folders.length + 2,'languages');
}
