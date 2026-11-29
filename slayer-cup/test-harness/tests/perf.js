// Builder perf probe: 20 live finishes across 4 bots, then /cup debug perf. node tests/perf.js <host> <port> <container>
const mineflayer = require('mineflayer');
const { execFileSync } = require('child_process');
const HOST = process.argv[2], PORT = +process.argv[3], NAME = process.argv[4];
const rcon = c => execFileSync('docker', ['exec', NAME, 'rcon-cli', c]).toString().replace(/\x1b\[[0-9;]*m/g, '').trim();
const sleep = ms => new Promise(r => setTimeout(r, ms));
const bots = [];
const mk = name => new Promise(res => { const b = mineflayer.createBot({ host: HOST, port: PORT, username: name, version: '26.1', auth: 'offline', physicsEnabled: false });
  const w = b._client.write.bind(b._client); b._client.write = (n, d) => { if (/^(position|position_look|look|flying|player_input|move_player)/.test(n)) return; return w(n, d); };
  b.once('spawn', () => { bots.push(b); res(); }); });
(async () => {
  for (const n of ['Ace', 'Bo', 'Cal', 'Dee']) { await mk(n); await sleep(1200); }
  const names = ['Ace', 'Bo', 'Cal', 'Dee'];
  for (let i = 0; i < 20; i++) { rcon(`cp_probe run bravo ${names[i % 4]} ${70000 - i * 300}`); await sleep(2600); }
  console.log(rcon('cup debug perf'));
  for (const b of bots) b.quit(); await sleep(500); process.exit(0);
})();
