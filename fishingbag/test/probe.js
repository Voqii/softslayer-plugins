module.paths.push(require('path').join(__dirname, '../../tools/mc-dialog-probe/node_modules'));
const mineflayer = require('mineflayer'); const { execFileSync } = require('child_process');
const rcon = c => execFileSync('docker', ['exec', 'fish-bot', 'rcon-cli', '--', ...c.split(' ')]).toString().replace(/\x1b\[[0-9;]*m/g, '').trim();
const b = mineflayer.createBot({ host: process.argv[2] || '127.0.0.1', username: 'Probe1', version: '26.1', auth: 'offline', physicsEnabled: false });
const w = b._client.write.bind(b._client); b._client.write = (n, d) => { if (/^(position|position_look|look|flying|player_input|move_player)/.test(n)) return; return w(n, d); };
b.once('spawn', async () => { await new Promise(r => setTimeout(r, 2000));
  rcon('minecraft:clear Probe1'); for (const f of ['tuna_fish', 'squid', 'pike_fish_silver_star']) rcon(`cfishing items give Probe1 ${f} 1`);
  await new Promise(r => setTimeout(r, 800)); for (let i=0;i<3;i++){ console.log(i, rcon('data get entity Probe1 Inventory['+i+'].components."minecraft:custom_model_data"')); console.log(i, rcon('data get entity Probe1 Inventory['+i+'].components."minecraft:item_name"').slice(0,200)); console.log(i, rcon('data get entity Probe1 Inventory['+i+'].components."minecraft:custom_data"').slice(0,300)); } b.quit(); process.exit(0); });
