// Staff (verified, op) watches chat; VpnNewbie joins from the "VPN" range and should be LiteBans silent-kicked.
const mineflayer = require('mineflayer');
const { execFileSync } = require('child_process');
const [host, phase] = [process.argv[2], process.argv[3]];
const rcon = c => execFileSync('docker', ['exec', 'vpng-test', 'rcon-cli', ...c.split(' ')]).toString().replace(/\x1b\[[0-9;]*m/g, '').trim();
const mk = (name, onMsg) => {
  const b = mineflayer.createBot({ host, port: 25570, username: name, auth: 'offline', physicsEnabled: false });
  b.on('error', e => console.log('ERR', name, e.message));
  b.on('kicked', r => console.log('KICKED', name, JSON.stringify(r)));
  b.on('end', r => console.log('END', name, r));
  if (onMsg) b.on('message', m => console.log('CHAT@' + name, '|', m.toString()));
  return b;
};
const sleep = ms => new Promise(r => setTimeout(r, ms));
(async () => {
  if (phase === 'staff') {             // real join -> verified
    const s = mk('Staff'); await new Promise(r => s.once('spawn', r)); await sleep(1500); s.quit(); await sleep(500); process.exit(0);
  }
  const s = mk('Staff', true); await new Promise(r => s.once('spawn', r)); await sleep(1500);
  const n = mk(phase || 'VpnNewbie'); let spawned = false; n.once('spawn', () => { spawned = true; console.log('SPAWN', n.username); });
  await sleep(8000);
  console.log('newbie spawned:', spawned);
  console.log(rcon('vpngate check ' + n.username));
  s.quit(); await sleep(500); process.exit(0);
})();
