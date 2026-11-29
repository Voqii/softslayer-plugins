// Drives a boat over a BoostPads pad by sending vehicle_move like a client, and logs
// every velocity / vehicle_move packet the server sends for that boat.
// usage: node boatpad.js <angleDeg> <startX> <startZ> [speed]
const mineflayer = require('mineflayer');
const [ANG, SX, SZ, SP] = [+process.argv[2] || 0, +process.argv[3] || 85, +process.argv[4] || 2, +process.argv[5] || 1.5];
const Y = -60;
const b = mineflayer.createBot({ host: '127.0.0.1', port: 25598, username: 'BoatBot', version: '26.1', auth: 'offline', physicsEnabled: false });
const w = b._client.write.bind(b._client);
let lastTp = 0;
b._client.write = (n, d) => { if (n === 'position_look' && Date.now() - lastTp < 200) return w(n, d); if (/^(position|position_look|look|flying|move_player)/.test(n)) return; return w(n, d); };
let boatId = null, tick = 0, driving = false;
let pos = { x: SX + 0.5, y: Y, z: SZ + 0.5 };
const rad = ANG * Math.PI / 180;
const yaw = -ANG; // MC yaw: 0 = +z; we drive along +x rotated toward +z by ANG
let dir = { x: Math.cos(rad), z: Math.sin(rad) };
let v = { x: dir.x * SP, z: dir.z * SP };
const log = (...a) => console.log(String(tick).padStart(3), ...a);
b._client.on('packet', (d, m) => {
  if (m.name === 'position') lastTp = Date.now();
  if (['position', 'player_rotation', 'game_event'].includes(m.name)) log('S->C', m.name, JSON.stringify(d).slice(0, 160));
  if (m.name === 'set_passengers' && d.passengers.includes(b.entity?.id)) { boatId = d.entityId; log('MOUNTED boat', boatId); }
  if (boatId != null && m.name === 'entity_velocity' && d.entityId === boatId) {
    const vv = d.velocity; log('VELOCITY', JSON.stringify(vv));
    v = { x: vv.x, z: vv.z }; // a real client does entity.setDeltaMovement(packet)
  }
  if (m.name === 'vehicle_move') { log('SERVER VEHICLE_MOVE (teleport back)', d.x.toFixed(2), d.z.toFixed(2)); pos = { x: d.x, y: d.y, z: d.z }; }
  if (m.name === 'system_chat') { const t = JSON.stringify(d.content); if (!t.includes('Gamemode')) log('CHAT', t.slice(0, 200)); }
});
b.on('spawn', async () => {
  try { w('player_loaded', {}); } catch (e) {}
  await new Promise(r => setTimeout(r, 3500));
  const say = (c) => b.chat(c);
  say(`/tp BoatBot ${pos.x} ${Y} ${pos.z}`);
  await new Promise(r => setTimeout(r, 800));
  say(`/kill @e[type=oak_boat]`);
  await new Promise(r => setTimeout(r, 300));
  say(`/summon oak_boat ${pos.x} ${Y} ${pos.z} {Rotation:[${yaw}f,0f]}`);
  await new Promise(r => setTimeout(r, 500));
  say(`/ride BoatBot mount @e[type=oak_boat,limit=1,sort=nearest]`);
  await new Promise(r => setTimeout(r, 1000));
  if (boatId == null) { console.log('not mounted'); process.exit(1); }
  driving = true;
  const iv = setInterval(() => {
    tick++;
    // ice-ish physics: friction, then paddle acceleration along heading
    v.x = v.x * 0.989 + dir.x * 0.04; v.z = v.z * 0.989 + dir.z * 0.04;
    pos.x += v.x; pos.z += v.z;
    w('vehicle_move', { x: pos.x, y: Y, z: pos.z, yaw, pitch: 0, onGround: true });
    w('player_input', { inputs: { forward: true } });
    if (process.env.STEER) w('steer_boat', { leftPaddle: tick % 2 === 0, rightPaddle: true });
    const sp = Math.hypot(v.x, v.z);
    if (tick % 2 === 0 || (pos.x > 98 && pos.x < 112)) log(`pos ${pos.x.toFixed(2)} ${pos.z.toFixed(2)}  v ${v.x.toFixed(2)},${v.z.toFixed(2)} |${sp.toFixed(2)}|`);
    if (pos.x > (+process.env.STOPX || 125) || tick > 60) { clearInterval(iv); b.quit(); setTimeout(() => process.exit(0), 300); }
  }, 50);
});
b.on('kicked', r => { console.log('KICKED', JSON.stringify(r)); process.exit(1); });
b.on('error', e => console.log('ERR', e.message));
