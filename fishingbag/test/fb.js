// FishingBag bot test against the offline clone (fish-bot). node fb.js <host>
module.paths.push(require('path').join(__dirname, '../../tools/mc-dialog-probe/node_modules'));
const mineflayer = require('mineflayer'); const { execFileSync } = require('child_process');
const rcon = c => execFileSync('docker', ['exec', 'fish-bot', 'rcon-cli', '--', ...c.split(' ')]).toString().replace(/\x1b\[[0-9;]*m/g, '').trim();
const sleep = ms => new Promise(r => setTimeout(r, ms));
const flat = c => { if (c == null) return ''; if (typeof c === 'string') { try { return flat(JSON.parse(c)); } catch { return c; } } if (Array.isArray(c)) return c.map(flat).join(''); if (c.type && c.value !== undefined) return flat(c.value); let s = c.text?.value ?? c.text ?? c['']?.value ?? c[''] ?? ''; if (c.extra) s += flat(c.extra.value?.value ?? c.extra); return typeof s === 'string' ? s : flat(s); };
let pass = 0, fail = 0; const ok = (c, m) => { console.log((c ? 'PASS ' : 'FAIL ') + m); c ? pass++ : fail++; };
const NAME = 'Angler' + (Date.now() % 1000);
const count = (item) => +((rcon(`minecraft:clear ${NAME} ${item} 0`).match(/(\d+) matching/) || [0, 0])[1]);
const inv = () => rcon(`data get entity ${NAME} Inventory`);
const mk = () => new Promise(res => {
  const b = mineflayer.createBot({ host: process.argv[2], port: 25565, username: NAME, version: '26.1', auth: 'offline', physicsEnabled: false });
  const w = b._client.write.bind(b._client); b._client.write = (n, d) => { if (/^(position|position_look|look|flying|player_input|move_player)/.test(n)) return; return w(n, d); };
  b.log = []; b._client.on('packet', (d, m) => { if (m.name === 'system_chat') b.log.push(flat(d.content).replace(/§./g, '')); });
  b.once('spawn', async () => { await sleep(1500); try { b._client.write('player_loaded', {}); } catch (e) {} res(b); });
});
const lore = it => (it && (it.customLore || [])).map(flat).join(' | ');
const nm = it => it ? (it.customName ? flat(it.customName) : it.name) : '';
(async () => {
  let b = await mk();
  const cmd = async c => { b.chat(c); await sleep(1500); return b.currentWindow; };
  const click = async (slot, mode = 0, btn = 0) => { await b.clickWindow(slot, btn, mode); await sleep(900); return b.currentWindow; };
  rcon(`mv tp ${NAME} world`); await sleep(1500);

  // 1. names and tabs
  let win = await cmd('/fishingbag');
  ok(win && /Fishing Bag/.test(flat(win.title)), '/fishingbag opens "Fishing Bag": ' + (win && flat(win.title)));
  ok(win && /^Fish$/.test(nm(win.slots[2])) && /Tackle Box/.test(nm(win.slots[4])) && /Rods/.test(nm(win.slots[6])), 'tabs: Fish, Tackle Box, Rods');
  ok(/No fish/.test(nm(win.slots[31])), 'opens on the Fish tab');
  b.closeWindow(win); await sleep(300);
  win = await cmd('/tacklebox');
  ok(win && /tackle box is empty/i.test(nm(win.slots[31])), '/tacklebox opens the bag on the Tackle Box tab');
  b.closeWindow(win); await sleep(300);
  win = await cmd('/fishingbag rods');
  const show = s => nm(win.slots[s]) + ' [' + lore(win.slots[s]) + ']';
  console.log('  rods:', [19, 21, 23, 25, 37, 39].map(show).join('\n        '));
  ok(/Beginner/.test(nm(win.slots[19])) && /Unlocked/.test(lore(win.slots[19])), '/fishingbag rods: beginner rod unlocked from the start');
  ok(/Catch 50 Halfmoon/.test(lore(win.slots[21])) && /0 \/ 50/.test(lore(win.slots[21])) && /10 Silver Scales/.test(lore(win.slots[21])), 'silver rod: catches bar + scale cost');
  ok(/first/.test(lore(win.slots[23])), 'golden rod needs the silver rod first');
  ok(/\?\?\?/.test(nm(win.slots[39])) || /\?\?\?/.test(nm(win.slots[37])), 'coming-soon slot for the next island');
  b.closeWindow(win); await sleep(300);

  // 2. equip in world_fishing; unbreakable; model data
  rcon(`mv tp ${NAME} world_fishing`); await sleep(2000);
  win = await cmd('/fishingbag rods'); b.log.length = 0; win = await click(19); await sleep(400);
  ok(count('fishing_rod') === 1 && b.log.some(l => /Equipped/.test(l)), 'beginner rod equipped in world_fishing');
  const comp = (sel, c) => rcon(`data get entity ${NAME} Inventory[{${sel}}].components."minecraft:${c}"`);
  const iv = comp('Slot:8b', 'unbreakable') + comp('Slot:8b', 'custom_model_data');
  ok(!/Found no/.test(iv) && /50001/.test(iv), 'equipped rod is unbreakable and has the beginner model (50001)');
  b.closeWindow(b.currentWindow); await sleep(300);

  // 3. broken / missing rod comes back within 5s
  rcon(`minecraft:clear ${NAME} fishing_rod`); await sleep(6000);
  ok(count('fishing_rod') === 1, 'a rod that vanished (e.g. broke) is given back within 5s');

  // 4. progress + paying scales
  rcon(`cfishing statistics add ${NAME} AMOUNT_OF_FISH_CAUGHT pike_fish 50`);
  win = await cmd('/fishingbag rods');
  ok(/READY TO UNLOCK/.test(lore(win.slots[21])) && /you have 0/.test(lore(win.slots[21])), 'silver rod READY after 50 Halfmoon catches: ' + lore(win.slots[21]).slice(-60));
  b.log.length = 0; win = await click(21);
  ok(b.log.some(l => /You need 10 Silver Scales/.test(l)), 'clicking without scales refuses');
  b.closeWindow(win); await sleep(300);
  rcon(`minecraft:give ${NAME} iron_nugget[custom_name={text:"Silver Scale",color:"gray",italic:false},custom_data={silver_scale:1}] 12`);
  rcon(`minecraft:give ${NAME} iron_nugget 5`); await sleep(500);
  win = await cmd('/fishingbag rods'); b.log.length = 0; win = await click(21);
  ok(b.log.some(l => /Unlocked/.test(l)), 'clicking with 12 scales unlocks the silver rod');
  ok(count('iron_nugget') === 7, 'exactly 10 scales taken, plain iron nuggets untouched (7 left)');
  win = await click(21); await sleep(300);
  const rods = b.inventory.items().filter(i => i.name === 'fishing_rod');
  ok(rods.length === 1 && /Silver/.test(nm(rods[0])), 'equipping silver swaps out the beginner rod: ' + rods.map(nm).join(','));
  ok(/Halfmoon silver star/.test(lore(win.slots[23])) && !/first/.test(lore(win.slots[23])), 'golden rod now shows its own requirements');
  b.closeWindow(win); await sleep(300);

  // 5. leaving the world takes the rod; coming back returns it
  rcon(`mv tp ${NAME} world`); await sleep(2000);
  ok(count('fishing_rod') === 0, 'teleporting out removes the rod');
  rcon(`mv tp ${NAME} world_fishing`); await sleep(2000);
  ok(count('fishing_rod') === 1, 'coming back gives it again');

  // 6. Brimstone fish carry their texture number; geode item exists
  rcon(`minecraft:clear ${NAME} cod`); rcon(`cfishing items give ${NAME} squid 1`); rcon(`cfishing items give ${NAME} frogfish_shiny 1`); await sleep(800);
  const iv2 = comp('id:"minecraft:cod"', 'custom_model_data') + rcon(`data get entity ${NAME} Inventory`).length + [0,1,2,3,4,5,6,7].map(i => comp('Slot:'+i+'b', 'custom_model_data')).join(' '); const cmds = iv2;
  ok(/60514/.test(iv2) && /60717/.test(iv2), 'squid has 60514 and frogfish_shiny has 60717: ' + cmds.slice(0, 160));
  rcon(`cfishing items give ${NAME} geode 1`); await sleep(500);
  ok(count('firework_star') === 1, 'geode item still builds after the config change');

  // 7. admin
  ok(/silver/.test(rcon(`fbadmin info ${NAME}`)), 'fbadmin info lists the unlock');
  rcon(`fbadmin reset ${NAME} silver`);
  ok(!/silver/.test(rcon(`fbadmin info ${NAME}`).replace(/selected \w+/, '')), 'fbadmin reset removes it');
  console.log(`${pass} pass, ${fail} fail`); b.quit(); await sleep(500); process.exit(fail ? 1 : 0);
})().catch(e => { console.log('ERROR', e); process.exit(2); });
