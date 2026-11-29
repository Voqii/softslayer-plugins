// Builder smoke test (not the IT suite): node tests/smoke.js <host> <port> [container]
const mineflayer = require('mineflayer');
const { execFileSync } = require('child_process');
const HOST = process.argv[2] || '127.0.0.1', PORT = +(process.argv[3] || 25599), NAME = process.argv[4] || 'cup-test';
const rcon = c => execFileSync('docker', ['exec', NAME, 'rcon-cli', c]).toString().replace(/\x1b\[[0-9;]*m/g, '').trim();
const sleep = ms => new Promise(r => setTimeout(r, ms));
const flat = c => { if (c == null) return ''; if (typeof c === 'string') return c; if (Array.isArray(c)) return c.map(flat).join(''); if (c.type && c.value !== undefined) return flat(c.value); let s = c.text?.value ?? c.text ?? c['']?.value ?? c[''] ?? ''; if (c.extra) s += flat(c.extra.value?.value ?? c.extra); return typeof s === 'string' ? s : flat(s); };
const bots = {}, chat = {}, bar = {}, raw = {};
const mk = name => new Promise(res => { const b = mineflayer.createBot({ host: HOST, port: PORT, username: name, version: '26.1', auth: 'offline', physicsEnabled: false });
  const w = b._client.write.bind(b._client); b._client.write = (n, d) => { if (/^(position|position_look|look|flying|player_input|move_player)/.test(n)) return; return w(n, d); };
  chat[name] = []; bar[name] = []; raw[name] = [];
  b._client.on('packet', (d, m) => {
    if (m.name === 'system_chat') { (d.isActionBar || d.overlay ? bar : chat)[name].push(flat(d.content)); raw[name].push(JSON.stringify(d.content)); }
    if (m.name === 'set_action_bar_text' || m.name === 'action_bar') bar[name].push(flat(d.text));
  });
  b.on('kicked', r => console.log('KICKED', name, JSON.stringify(r).slice(0, 150))); b.once('spawn', () => { bots[name] = b; res(); }); });
let pass = 0, fail = 0; const ok = (c, m) => { console.log((c ? 'PASS ' : 'FAIL ') + m); c ? pass++ : fail++; };
const clear = () => { for (const n in chat) { chat[n].length = 0; bar[n].length = 0; raw[n].length = 0; } };
(async () => {
  for (const n of ['Ace', 'Bo', 'Cal', 'Dee']) { await mk(n); await sleep(1500); }
  rcon('op Ace'); await sleep(800);
  for (const t of ['alpha', 'bravo', 'charlie', 'delta']) { bots.Ace.chat('/te create boat ' + t); await sleep(2000); }
  console.log(rcon('cup recompute'));
  const st = rcon('cup debug state'); console.log(st);
  ok(st.includes('tracks=[alpha,bravo,charlie]'), 'self-heal picked manual tracks');
  for (const [n, ms] of [['Ace', 61000], ['Bo', 62000], ['Cal', 60500]]) { rcon(`cp_probe run alpha ${n} ${ms}`); await sleep(2600); }
  console.log('Cal chat:', chat.Cal.join(' | '));
  console.log('Ace bar:', bar.Ace.join(' | '));
  clear();
  rcon('cp_probe run alpha Bo 60000'); await sleep(2800);
  console.log('Bo bar:', bar.Bo.join(' | ')); console.log('Dee chat:', chat.Dee.join(' | ')); console.log('Cal chat:', chat.Cal.join(' | ')); console.log('Ace chat:', chat.Ace.join(' | '));
  ok(bar.Bo.some(l => l.includes('P1 (+10 pts)')), 'Bo action bar P1 (+10 pts)');
  ok(chat.Dee.some(l => l.includes('Bo takes P1 on alpha (01:00.000, -0.500) +10 pts')), 'P1 broadcast');
  ok(chat.Cal.some(l => l.includes("You were passed on alpha by Bo (-0.500 s). You're now P2.")), 'Cal passed');
  ok(chat.Ace.some(l => l.includes("by Bo (-1.000 s). You're now P3.")), 'Ace passed');
  ok(raw.Cal.some(l => l.includes('/cup race alpha')), 'Drive it click command');
  clear(); rcon('cp_probe run alpha Bo 63000'); await sleep(2800);
  console.log('Bo bar:', bar.Bo.join(' | '));
  ok(bar.Bo.some(l => l.includes('best 01:00.000 (P1), this run +3.000')), 'not improved action bar');
  ok(!chat.Dee.some(l => l.includes('CUP')), 'no broadcast for slower run');
  console.log(rcon('cup audit Bo alpha'));
  console.log(rcon('cup track alpha'));
  console.log(rcon('cup drivers'));
  bots.Ace.chat('/cup'); await sleep(1000); console.log('Ace /cup:', chat.Ace.slice(-8).join(' | '));
  console.log(rcon('cup debug inject alpha 2000 200'));
  await sleep(8000);
  console.log(rcon('cup debug perf'));
  console.log(rcon('cup void Bo alpha testing'));
  console.log(rcon('cup track alpha'));
  rcon('cp_probe run alpha Bo 58000'); await sleep(2800);
  console.log(rcon('cup audit Bo alpha'));
  console.log(rcon('cup unvoid Bo alpha'));
  console.log(rcon('cup track alpha'));
  clear(); console.log(rcon('cup close confirm')); await sleep(3000);
  console.log('Dee chat after close:', chat.Dee.join(' | '));
  console.log(rcon('cup debug state'));
  console.log(rcon('cup history 1'));
  clear(); console.log(rcon('cup debug clock +8d')); console.log(rcon('cup debug tick')); await sleep(3000);
  console.log('Dee chat after scheduled:', chat.Dee.join(' | '));
  console.log(rcon('cup debug state'));
  console.log(rcon('cup season'));
  console.log(`${pass} pass, ${fail} fail`);
  for (const b of Object.values(bots)) b.quit(); await sleep(500); process.exit(fail ? 1 : 0);
})();
