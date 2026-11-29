// join.js NAME MS : join, report spawn or kick reason, quit after MS
const mineflayer = require('mineflayer');
const flat=c=>{if(c==null)return'';if(typeof c==='string'){try{return flat(JSON.parse(c))}catch{return c}}if(Array.isArray(c))return c.map(flat).join('');if(c.type&&c.value!==undefined&&typeof c.value==='object')return flat(Object.fromEntries(Object.entries(c.value).map(([k,v])=>[k,v.value])));let s=(c.text??c['']??'');if(c.extra)s+=flat(c.extra);return s;};
const b = mineflayer.createBot({ host: '127.0.0.1', port: +(process.env.PORT||25570), username: process.argv[2], version: '26.1', auth: 'offline', physicsEnabled: false });
b.on('spawn', () => console.log(process.argv[2], 'SPAWNED'));
b.on('kicked', r => { console.log(process.argv[2], 'KICKED:', flat(r).replace(/\n/g,' | ')); process.exit(0); });
b.on('error', e => console.log('ERR', e.message));
setTimeout(() => { b.quit(); setTimeout(() => process.exit(0), 500); }, +process.argv[3]);
