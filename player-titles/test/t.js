const mineflayer = require('mineflayer');
const fs = require('fs');
const { execFileSync } = require('child_process');
const rcon = c => execFileSync('docker', ['exec', 'pt-test', 'rcon-cli', ...c.split(' ')]).toString().replace(/\x1b\[[0-9;]*m/g, '').trim();
const sleep = ms => new Promise(r => setTimeout(r, ms));
const flat = c => { if (c == null) return ''; if (typeof c === 'string') return c; if (Array.isArray(c)) return c.map(flat).join(''); if (c.type && c.value !== undefined) return flat(c.value); let s = c.text?.value ?? c.text ?? c['']?.value ?? c[''] ?? ''; if (c.extra) s += flat(c.extra.value?.value ?? c.extra); return typeof s === 'string' ? s : flat(s); };
let pass = 0, fail = 0; const ok = (c, m) => { console.log((c ? 'PASS ' : 'FAIL ') + m); c ? pass++ : fail++; };
const mk = name => {
  const b = mineflayer.createBot({ host: process.argv[2], port: 25565, username: name, version: '26.1', auth: 'offline', physicsEnabled: false });
  const w = b._client.write.bind(b._client); b._client.write = (n, d) => { if (/^(position|position_look|look|flying|player_input|move_player)/.test(n)) return; return w(n, d); };
  b.chatLog = []; b._client.on('packet', (d, m) => { if (m.name === 'system_chat') b.chatLog.push(flat(d.content).replace(/§./g, '')); });
  b.on('kicked', r => console.log('KICKED', name, JSON.stringify(r)));
  return new Promise(r => b.once('spawn', () => r(b)));
};
const say = async (b, cmd, ms = 900) => { b.chatLog.length = 0; b.chat(cmd); await sleep(ms); return b.chatLog.join(' | '); };
const papi = (n, p) => rcon(`papi parse ${n} ${p}`);
const D = process.env.HOME + '/player-titles/test/server/plugins/PlayerTitles';

(async () => {
  const log = execFileSync('docker', ['logs', 'pt-test']).toString() + '';
  ok(/SETUPRAN/.test(log) && /setup command: titles create setupmade/.test(log), 'setup-commands.txt ran once after startup (say + titles create)');
  ok(!fs.existsSync(D + '/setup-commands.txt') && fs.readdirSync(D).some(f => f.startsWith('setup-commands.txt.done-')), 'setup file renamed to .done-<ts>');
  ok(/Registered %titles/.test(log), 'PlaceholderAPI expansion registered');

  const admin = await mk('Admin'); await sleep(1200);
  const p1 = await mk('P1'); await sleep(1200);
  const p2 = await mk('P2'); await sleep(1200);
  rcon('op Admin'); rcon('deop P1'); rcon('deop P2'); await sleep(500);

  let m = await say(admin, '/titles all'); ok(/setupmade/.test(m), 'title made by the setup file is listed');
  m = await say(admin, '/titles create parkour_gm &6Parkour Grandmaster'); ok(/Created Parkour Grandmaster/.test(m), 'admin: create');
  await say(admin, '/titles describe parkour_gm Finish every parkour course');
  await say(admin, '/titles create king_bw &c&lKing of Bedwars'); await say(admin, '/titles unique king_bw true');
  await say(admin, '/titles create secret &8Secret'); await say(admin, '/titles hidden secret true');
  await say(admin, '/titles create hexy &#ff8800Hexed');
  m = await say(p1, '/titles create hack nope'); ok(!/Created/.test(m), 'normal player cannot create titles');
  m = await say(p1, '/titles give P1 parkour_gm'); ok(!/Gave/.test(papi('P1', '%titles_has_title%') === 'true' ? 'Gave' : ''), 'normal player cannot give');

  // none equipped yet
  console.log('  none ->', JSON.stringify(papi('P1', '%titles_title%')));
  ok(/None/.test(papi('P1', '%titles_title%')), 'no title: placeholder shows the none-text');
  ok(papi('P1', '%titles_has_title%') === 'false', 'has_title false');

  // grant + auto equip
  rcon('titles give P1 parkour_gm'); await sleep(500);
  ok(p1.chatLog.some(l => /Title unlocked: Parkour Grandmaster/.test(l)), 'player is told when a title unlocks');
  console.log('  title ->', JSON.stringify(papi('P1', '%titles_title%')));
  ok(/Parkour Grandmaster/.test(papi('P1', '%titles_title_plain%')) && papi('P1', '%titles_id%') === 'parkour_gm', 'first title auto-equipped, placeholders resolve');
  const raw = execFileSync('docker', ['exec', 'pt-test', 'rcon-cli', 'papi', 'parse', 'P1', '%titles_title%']).toString();
  console.log('  raw', JSON.stringify(raw)); ok(/\x1b\[|§/.test(raw), '%titles_title% carries colour codes (rcon renders them as ANSI)');
  rcon('titles give P1 hexy'); await sleep(300);
  ok(papi('P1', '%titles_count%') === '2', 'count placeholder: 2 owned');
  console.log('  count/total ->', papi('P1', '%titles_count%'), papi('P1', '%titles_total%'));

  // GUI
  p1.chat('/titles'); await sleep(1200);
  const w = p1.currentWindow; ok(!!w, '/titles opens the GUI');
  if (w) {
    const names = w.slots.slice(0, 45).map((i, n) => i && [n, i.name, i.customName ? flat(i.customName) : '']).filter(Boolean);
    console.log('  gui:', JSON.stringify(names));
    ok(names.filter(n => n[1] === 'name_tag').length >= 3, 'owned and locked titles all shown as name tags, in colour');
    ok(w.slots.slice(0, 45).some(i => i && /LOCKED/.test((i.customLore || []).map(flat).join('|'))), 'locked titles carry a LOCKED line');
    ok(!names.some(n => /Secret/.test(n[2])), 'hidden title not shown until owned');
    const hexSlot = w.slots.findIndex(i => i && i.name === 'name_tag' && /Hexed/.test(flat(i.customName)));
    p1.clickWindow(hexSlot, 0, 0); await sleep(1000);
    ok(papi('P1', '%titles_id%') === 'hexy', 'clicking a title in the GUI equips it');
    const w2 = p1.currentWindow; const eq = w2.slots.findIndex(i => i && /Hexed/.test(flat(i.customName)));
    p1.clickWindow(eq, 0, 0); await sleep(1000);
    ok(papi('P1', '%titles_has_title%') === 'false', 'clicking the equipped title removes it');
    p1.closeWindow(p1.currentWindow);
  }
  m = await say(p1, '/titles equip parkour_gm'); ok(papi('P1', '%titles_id%') === 'parkour_gm', '/titles equip works');
  m = await say(p1, '/titles equip king_bw'); ok(/don't have/.test(m) && papi('P1', '%titles_id%') === 'parkour_gm', 'cannot equip a title you do not own');
  m = await say(p1, '/titles clear'); ok(papi('P1', '%titles_has_title%') === 'false', '/titles clear');

  // unique
  rcon('titles give P1 king_bw'); await sleep(300); await say(p1, '/titles equip king_bw');
  ok(papi('P1', '%titles_id%') === 'king_bw', 'P1 wears the unique title');
  rcon('titles give P2 king_bw'); await sleep(400);
  ok(papi('P1', '%titles_has_title%') === 'false' && papi('P2', '%titles_id%') === 'king_bw', 'unique title moved to P2 and was taken from P1 (unequipped)');
  m = await say(admin, '/titles who king_bw'); ok(/held by 1: P2/.test(m), '/titles who shows the single holder');

  // offline give
  p2.quit(); await sleep(1200);
  rcon('titles give P2 parkour_gm'); await sleep(300);
  const p2b = await mk('P2'); await sleep(1200);
  ok(papi('P2', '%titles_count%') === '2', 'title given while offline is there on join');

  // restart persistence
  await say(p1, '/titles equip hexy'); await sleep(500);
  p1.quit(); p2b.quit(); admin.quit(); await sleep(1500);
  execFileSync('docker', ['restart', 'pt-test']); let i = 0;
  while (i++ < 60) { try { rcon('list'); break; } catch (e) { await sleep(3000); } }
  await sleep(3000);
  const p1b = await mk('P1'); const p2c = await mk('P2'); await sleep(1500);
  ok(papi('P1', '%titles_id%') === 'hexy' && papi('P2', '%titles_id%') === 'king_bw', 'owned + equipped survive a restart');
  ok(papi('P1', '%titles_count%') === '2' && papi('P2', '%titles_count%') === '2', 'collections survive a restart');
  const log2 = execFileSync('docker', ['logs', 'pt-test']).toString();
  ok((log2.match(/Running one-time setup/g) || []).length === 1, 'setup commands did not run again');

  // delete purges
  rcon('titles delete hexy'); await sleep(500);
  ok(papi('P1', '%titles_has_title%') === 'false' && papi('P1', '%titles_count%') === '1', 'delete removes the title from every player');
  console.log(fs.readFileSync(D + '/titles.yml', 'utf8').split('\n').filter(l => !l.startsWith('#')).join('\n'));
  console.log(`${pass} pass, ${fail} fail`); p1b.quit(); p2c.quit(); await sleep(500); process.exit(fail ? 1 : 0);
})();
