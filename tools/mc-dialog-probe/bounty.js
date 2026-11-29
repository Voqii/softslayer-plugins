const mineflayer = require('mineflayer');
const { execSync } = require('child_process');
const rcon = c => execSync(`docker exec sg-test rcon-cli '${c}'`).toString().replace(/\x1b\[[0-9;]*m/g,'').trim();
const sleep = ms => new Promise(r => setTimeout(r, ms));
function simplify(n){if(n&&typeof n==='object'&&'type'in n&&'value'in n){if(n.type==='compound'){const o={};for(const k in n.value)o[k]=simplify(n.value[k]);return o;}if(n.type==='list')return(n.value.value||[]).map(v=>simplify({type:n.value.type,value:v}));return n.value;}if(Array.isArray(n))return n.map(simplify);if(n&&typeof n==='object'){const o={};for(const k in n)o[k]=simplify(n[k]);return o;}return n;}
const flat=c=>{if(c==null)return'';if(typeof c==='string')return c;if(Array.isArray(c))return c.map(flat).join('');let s=(c.text??c['']??'');if(c.extra)s+=flat(c.extra);return s;};
function mk(name, quiet) {
  const b = mineflayer.createBot({ host: '127.0.0.1', port: 25599, username: name, version: '26.1', auth: 'offline', physicsEnabled: false });
  const w = b._client.write.bind(b._client);
  b._client.write = (n, d) => { if (/^(position|position_look|look|flying|player_input|move_player)/.test(n)) return; return w(n, d); };
  if (!quiet) b._client.on('packet', (d, m) => { if (m.name === 'system_chat') { const t = flat(simplify(d.content)); if (t.trim() && !/Welcome|Type \/|Players online|mail/.test(t)) console.log(name, 'CHAT', t.slice(0, 200)); } });
  return b;
}
(async () => {
  const T = mk('Target', true); await sleep(3000);
  const L = mk('Leader2'); await sleep(3000);
  console.log(rcon('op Leader2')); await sleep(500);
  L.chat('/guild create tsu Testers2'); await sleep(2000);
  L.chat('/guild admin verify tst'); await sleep(1500);
  console.log(rcon('eco give Leader2 100000')); await sleep(500);
  L.chat('/guild bank deposit 50000'); await sleep(2000);
  console.log('--- bounty set'); L.chat('/guild bounty set Target 6000'); await sleep(2500);
  console.log('--- bounty check'); L.chat('/guild bounty check Target'); await sleep(2000);
  console.log('--- bounty list'); L.chat('/guild bounty list'); await sleep(2000);
  L.quit(); T.quit(); await sleep(500); process.exit(0);
})();
