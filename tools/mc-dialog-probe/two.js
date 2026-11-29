// Combat-log test: Attacker hits Logger (via /damage from rcon), Logger tries /spawn, then quits.
const mineflayer = require('mineflayer');
function simplify(n) {
  if (n && typeof n === 'object' && 'type' in n && 'value' in n) {
    if (n.type === 'compound') { const o = {}; for (const k in n.value) o[k] = simplify(n.value[k]); return o; }
    if (n.type === 'list') return (n.value.value || []).map(v => simplify({ type: n.value.type, value: v }));
    return n.value;
  }
  if (Array.isArray(n)) return n.map(simplify);
  if (n && typeof n === 'object') { const o = {}; for (const k in n) o[k] = simplify(n[k]); return o; }
  return n;
}
const flat0 = (c) => { if (c == null) return ''; if (typeof c === 'string') return c; if (Array.isArray(c)) return c.map(flat0).join(''); let s = (c.text ?? c[''] ?? ''); if (c.extra) s += flat0(c.extra); return s; };
const flat = (c) => flat0(simplify(c));
function mk(name) {
  const b = mineflayer.createBot({ host: '127.0.0.1', port: 25599, username: name, version: '26.1', auth: 'offline', physicsEnabled: false });
  const w = b._client.write.bind(b._client);
  b._client.write = (n, d) => { if (/^(position|position_look|look|flying|player_input|move_player)/.test(n)) return; return w(n, d); };
  b._client.on('packet', (data, meta) => {
    if (meta.name === 'system_chat') { const m = flat(data.content); if (m.trim()) console.log(name, 'CHAT', m.slice(0, 200)); }
    if (meta.name === 'action_bar' || meta.name === 'set_action_bar_text') console.log(name, 'ACTIONBAR', flat(data.text).slice(0, 80));
  });
  b.on('kicked', r => console.log(name, 'KICKED', JSON.stringify(r).slice(0, 200)));
  b.on('death', () => console.log(name, 'DIED'));
  return b;
}
const { execSync } = require('child_process');
const rcon = (c) => { try { const o = execSync(`docker exec ls-test rcon-cli '${c}'`).toString().trim(); console.log('RCON', c, '=>', o.slice(0, 200)); } catch (e) { console.log('RCON ERR', c); } };
const sleep = (ms) => new Promise(r => setTimeout(r, ms));
(async () => {
  const A = mk('Attacker'); await sleep(2500);
  const B = mk('Logger'); await sleep(3000);
  rcon('op Attacker'); rcon('op Logger'); await sleep(500);
  A.chat('/kp addspawn'); await sleep(1500);
  rcon('minecraft:give Logger diamond 5'); await sleep(500);
  rcon('kp kit Fighter Attacker'); rcon('kp kit Fighter Logger'); await sleep(1500);
  rcon('damage Logger 2 minecraft:player_attack by Attacker'); await sleep(2500);
  B.chat('/spawn'); await sleep(1000);
  B.chat('/essentials:spawn'); await sleep(1000);
  B.chat('/lore'); await sleep(1000);
  console.log('--- Logger quits while tagged');
  B.quit(); await sleep(3000);
  rcon('minecraft:execute as @e[type=item] run data get entity @s Item');
  const B2 = mk('Logger'); await sleep(4000);
  console.log('Logger health on rejoin:', B2.health);
  // Second case: a hit, wait for the tag to run out, then quit: no penalty
  rcon('kp stats Attacker');
  console.log('--- case 2: hit, wait out the tag, then quit (no penalty expected)');
  rcon('kp kit Fighter Logger'); await sleep(1500);
  rcon('damage Logger 2 minecraft:player_attack by Attacker'); await sleep(17000);
  B2.quit(); await sleep(3000);
  rcon('kp stats Attacker');
  A.quit(); await sleep(1000); process.exit(0);
})();
