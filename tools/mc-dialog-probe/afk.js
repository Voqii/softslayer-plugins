// Idle bot: joins, never moves, prints chat; quits after ARG ms.
const mineflayer = require('mineflayer');
function simplify(n){if(n&&typeof n==='object'&&'type'in n&&'value'in n){if(n.type==='compound'){const o={};for(const k in n.value)o[k]=simplify(n.value[k]);return o;}if(n.type==='list')return(n.value.value||[]).map(v=>simplify({type:n.value.type,value:v}));return n.value;}if(Array.isArray(n))return n.map(simplify);if(n&&typeof n==='object'){const o={};for(const k in n)o[k]=simplify(n[k]);return o;}return n;}
const flat=c=>{if(c==null)return'';if(typeof c==='string')return c;if(Array.isArray(c))return c.map(flat).join('');let s=(c.text??c['']??'');if(c.extra)s+=flat(c.extra);return s;};
const b = mineflayer.createBot({ host: '127.0.0.1', port: 25599, username: 'Idler', version: '26.1', auth: 'offline', physicsEnabled: false });
const w = b._client.write.bind(b._client);
b._client.write = (n, d) => { if (/^(position|position_look|look|flying|player_input|move_player)/.test(n)) return; return w(n, d); };
b._client.on('packet', (d, m) => { if (m.name === 'system_chat') { const t = flat(simplify(d.content)); if (t.trim()) console.log(new Date().toISOString().slice(11,19), 'CHAT', t); } });
b.on('spawn', () => console.log(new Date().toISOString().slice(11,19), 'SPAWNED'));
setTimeout(() => { b.quit(); setTimeout(() => process.exit(0), 500); }, +process.argv[2]);
