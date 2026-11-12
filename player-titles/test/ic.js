const mineflayer = require('mineflayer');
const { execFileSync } = require('child_process');
const rcon = c => execFileSync('docker', ['exec', 'pt-test', 'rcon-cli', ...c.split(' ')]).toString().replace(/\x1b\[[0-9;]*m/g, '').trim();
const sleep = ms => new Promise(r => setTimeout(r, ms));
const mk = name => {
  const b = mineflayer.createBot({ host: process.argv[2], port: 25565, username: name, version: '26.1', auth: 'offline', physicsEnabled: false });
  const w = b._client.write.bind(b._client); b._client.write = (n, d) => { if (/^(position|position_look|look|flying|player_input|move_player)/.test(n)) return; return w(n, d); };
  b.raw = []; b._client.on('packet', (d, m) => { if (/chat/.test(m.name)) b.raw.push(JSON.stringify(d)); });
  return new Promise(r => b.once('spawn', () => r(b)));
};
(async () => {
  const a = await mk('P1'); await sleep(1500); const o = await mk('P2'); await sleep(1500);
  rcon('titles create parkour_gm &6Parkour Grandmaster'); rcon('titles give P1 parkour_gm'); await sleep(500);
  a.raw.length = 0; o.raw.length = 0;
  o.chat('hey P1 how are you'); await sleep(2500);
  const all = (a.raw.concat(o.raw)).join('\n');
  console.log('chat packets seen by P2:', o.raw.length);
  const m = all.match(/Title:[^"]{0,80}/g); console.log('hover mentions:', JSON.stringify(m));
  console.log(/Parkour Grandmaster/.test(all) ? 'PASS IC hover shows the title' : 'FAIL no title in the hover');
  if (!/Parkour Grandmaster/.test(all)) console.log(all.slice(0, 1500));
  process.exit(0);
})();
