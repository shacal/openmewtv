// Optional local artwork for private builds. Do not redistribute third-party images.
import fs from 'node:fs';
import { join } from 'node:path';
const root = join(import.meta.dirname, '..', '.local', 'logos');
fs.mkdirSync(root, {recursive:true});
const ids = {
  yletv1:'YleTV1.fi', yletv2:'YleTV2.fi', mtv3:'MTV3.fi', nelonen:'Nelonen.fi',
  yleteema:'YleTeemaFem.fi', mtvsub:'MTVSub.fi', tv5:'TV5.fi', liv:'Liv.fi',
  jim:'Jim.fi', kutonen:'Kutonen.fi', tlc:'TLC.fi', star:'STARChannel.fi',
  mtvava:'MTVAva.fi', hero:'Hero.fi', frii:'Frii.fi'
};
const response = await fetch('https://iptv-org.github.io/api/logos.json', {signal:AbortSignal.timeout(15000)});
if (!response.ok) throw Error('Logo index unavailable');
const index = await response.json();
for (const [key, id] of Object.entries(ids)) {
  const file = join(root, key+'.png');
  if (fs.existsSync(file)) continue;
  try {
    const url = new URL(index.find(row => row.channel===id && row.url.endsWith('.png'))?.url);
    if (url.protocol!=='https:' || !['i.imgur.com','upload.wikimedia.org'].includes(url.hostname)) throw Error('Unverified image host');
    const r = await fetch(url, {redirect:'error',signal:AbortSignal.timeout(6000)});
    if (!r.ok) throw Error('HTTP '+r.status);
    const chunks = [];
    let size = 0;
    for await (const chunk of r.body) {
      size += chunk.length;
      if (size>1500000) throw Error('Oversize image');
      chunks.push(chunk);
    }
    const data = Buffer.concat(chunks);
    if (data.subarray(0,8).toString('hex')!=='89504e470d0a1a0a' ||
        data.readUInt32BE(16)>4096 || data.readUInt32BE(20)>4096) throw Error('Invalid PNG');
    fs.writeFileSync(file,data,{flag:'wx'});
    console.log(id, size);
  } catch(e) { console.warn(id,e.message); }
}
