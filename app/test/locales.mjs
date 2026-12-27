import fs from 'node:fs';
import assert from 'node:assert/strict';
import path from 'node:path';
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
  console.log(module,base.length,'strings checked');
}
