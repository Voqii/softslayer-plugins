// End-to-end test for VCModerate on a throwaway server: Alice (no perms) makes a password-locked group,
// Bob (no perms) can't use /vcmod, Carol (op) lists and joins it without the password and hears Alice.
const { connect, powerAt, concat } = require(process.env.HOME + '/vcd-call/ss-build/e2e/svc-client.js');
const { execSync } = require('child_process');
const HOST = '127.0.0.1', PORT = 25611;
const varint = (n) => { const o = []; do { let b = n & 0x7f; n >>>= 7; if (n) b |= 0x80; o.push(b); } while (n); return Buffer.from(o); };
const utf = (s) => { const b = Buffer.from(s, 'utf8'); return Buffer.concat([varint(b.length), b]); };
const sleep = (ms) => new Promise(r => setTimeout(r, ms));
let pass = 0, fail = 0;
const check = (name, ok, extra = '') => { ok ? pass++ : fail++; console.log(`${ok ? 'PASS' : 'FAIL'} ${name} ${extra}`); };
const groupAudio = (c, sender) => [...c.audio.values()].filter(ch => ch.type === 3 && (!sender || ch.sender === sender));

(async () => {
  const log = (n) => (m) => process.env.DEBUG && console.log(n, m);
  const alice = await connect({ host: HOST, port: PORT, username: 'SvcAlice', log: log('A') });
  const bob = await connect({ host: HOST, port: PORT, username: 'SvcBob', log: log('B') });
  const carol = await connect({ host: HOST, port: PORT, username: 'SvcCarol', log: log('C') });
  await sleep(1500);
  // Alice creates "Secret Den" with password hunter2, type NORMAL (0)
  alice.bot._client.write('custom_payload', { channel: 'voicechat:create_group',
    data: Buffer.concat([utf('Secret Den'), Buffer.from([1]), utf('hunter2'), Buffer.from([0, 0])]) });
  await sleep(1500);

  bob.chat('/vcmod list');
  await sleep(2000); const bobMsg = bob.messages.join(' | ');
  check('no-perm player is refused', /vcmod list/.test(bobMsg) && !/group\(s\)|Secret Den|\[VC\]/.test(bobMsg), `-> "${bobMsg}"`);

  carol.chat('/vcmod list');
  const list = await carol.waitFor(/Secret Den/, 8000).catch(() => '');
  check('list shows the locked group and its member', /\[locked\].*Secret Den.*\(1\).*SvcAlice/.test(list), `-> "${list}"`);

  carol.chat('/vcmod join secret');
  const joined = await carol.waitFor(/Joined/, 8000).catch(() => '');
  check('join by name prefix skips the password', /Joined Secret Den.*password skipped/.test(joined), `-> "${joined}"`);
  await sleep(1000);

  carol.chat('/vcmod list');
  await sleep(1500);
  check('list now shows 2 members', carol.messages.some(m => /Secret Den.*\(2\).*SvcCarol/.test(m)));

  await alice.speak(440, 1500);
  await sleep(1000);
  const cA = groupAudio(carol);
  const cPcm = concat(cA.flatMap(ch => ch.pcm));
  check('Carol hears Alice in the group', cPcm.length > 0 && powerAt(cPcm, 440) > 50 * powerAt(cPcm, 1000), `(${cA.reduce((a, c) => a + c.packets, 0)} packets)`);
  check('Bob (outside the group) gets no group audio', groupAudio(bob).length === 0);

  carol.chat('/vcmod leave');
  const left = await carol.waitFor(/Left the group/, 8000).catch(() => '');
  check('leave works', !!left);

  bob.chat('/voicechat join Secret Den wrongpw');
  await sleep(1500);
  const logs = execSync('docker logs vcmod-e2e 2>&1').toString();
  check('console logs the join', /SvcCarol joined voice group 'Secret Den' \(locked\) via \/vcmod; members: SvcAlice, SvcCarol/.test(logs));
  check('no exceptions in server log', !/Exception|SEVERE/.test(logs.split('Done (')[1] || ''));

  for (const c of [alice, bob, carol]) c.quit();
  console.log(`\n${pass} passed, ${fail} failed`);
  process.exit(fail ? 1 : 0);
})().catch(e => { console.error('ERROR', e); process.exit(2); });
