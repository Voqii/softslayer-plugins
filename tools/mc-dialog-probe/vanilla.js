// Vanilla-like 26.1 client: one position + tick_end every 50 ms; mineflayer answers teleports with
// teleport_confirm + position_look (what vanilla <=26.2 does). Reports any kick.
const mineflayer = require('mineflayer');
const name = process.argv[2] || 'Vanilla', ms = +(process.argv[3] || 30000);
const b = mineflayer.createBot({ host: '127.0.0.1', port: 25599, username: name, version: '26.1', auth: 'offline', physicsEnabled: false });
let ticks = 0, teleports = 0, timer = null, allowNext = false, mine = false;
// Only two sources of movement packets, like vanilla: our tick loop, and the reply to a teleport
// (teleport_confirm immediately followed by position_look). mineflayer's own physics sends are dropped.
const w = b._client.write.bind(b._client);
b._client.write = (n, d) => {
  if (n === 'teleport_confirm') { allowNext = true; return w(n, d); }
  if (/^(position|position_look|look|flying)$/.test(n)) {
    if (mine) return w(n, d);
    if (allowNext && n === 'position_look') { allowNext = false; return w(n, d); }
    return;
  }
  return w(n, d);
};
b._client.on('position', () => teleports++);
b.on('spawn', () => {
  if (timer) return;
  console.log(name, 'SPAWNED');
  timer = setInterval(() => {
    const p = b.entity.position;
    mine = true;
    b._client.write('position', { x: p.x, y: p.y, z: p.z, flags: { onGround: true, hasHorizontalCollision: false } });
    mine = false;
    b._client.write('tick_end', {});
    ticks++;
  }, 50);
});
b.on('kicked', r => { console.log(name, 'KICKED after', ticks, 'ticks,', teleports, 'teleports:', JSON.stringify(r).slice(0, 200)); process.exit(2); });
b.on('error', e => console.log(name, 'ERROR', e.message));
setTimeout(() => { console.log(name, 'OK: no kick in', ticks, 'ticks,', teleports, 'teleports'); b.quit(); setTimeout(() => process.exit(0), 300); }, ms);
