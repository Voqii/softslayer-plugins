const mineflayer = require('mineflayer');
const { execSync } = require('child_process');
const rcon = c => { const o = execSync(`docker exec kp-test rcon-cli '${c}'`).toString().replace(/\x1b\[[0-9;]*m/g,'').trim(); return o; };
const sleep = ms => new Promise(r => setTimeout(r, ms));
function mk(name) {
  const b = mineflayer.createBot({ host: '127.0.0.1', port: 25599, username: name, version: '26.1', auth: 'offline', physicsEnabled: false });
  const w = b._client.write.bind(b._client);
  b._client.write = (n, d) => { if (/^(position|position_look|look|flying|player_input|move_player)/.test(n)) return; return w(n, d); };
  return b;
}
const count = n => { const o = rcon(`minecraft:clear ${n} minecraft:diamond 0`); const m = o.match(/Found (\d+)/); return m ? +m[1] : 0; };
(async () => {
  let S = mk('Setup'); await sleep(3000); rcon('op Setup'); await sleep(500); S.chat('/kp addspawn'); await sleep(1500); S.quit(); await sleep(1000);
  let bots = {}; for (const n of ['Keeper', 'Wild', 'Normal']) { bots[n] = mk(n); await sleep(2500); }
  await sleep(2000);
  rcon('lp user Keeper permission set kp.inventory.keep true'); rcon('lp user Wild permission set kp.* true'); await sleep(3000);
  for (const n in bots) rcon(`minecraft:give ${n} minecraft:diamond 5`);
  await sleep(500);
  console.log('before relog:', Object.keys(bots).map(n => n + '=' + count(n)).join(' '));
  for (const n in bots) bots[n].quit(); await sleep(2000);
  for (const n of ['Keeper', 'Wild', 'Normal']) { bots[n] = mk(n); await sleep(2500); }
  await sleep(2500);
  console.log('after relog into arena:', Object.keys(bots).map(n => n + '=' + count(n)).join(' '));
  rcon('minecraft:give Normal minecraft:diamond 5'); await sleep(300);
  bots.Keeper.chat('/kp spawn'); bots.Normal.chat('/kp spawn'); await sleep(7000);
  console.log('after /kp spawn:', 'Keeper=' + count('Keeper'), 'Normal=' + count('Normal'));
  for (const n in bots) bots[n].quit(); await sleep(500); process.exit(0);
})();
