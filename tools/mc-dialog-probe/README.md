# mc-dialog-probe

Scripted Minecraft client (mineflayer) for testing dialog/chest menus on a throwaway OFFLINE-mode server
(never on mc-dev: it's online-mode). `npm install` first.

    V=1.21.11 node probe.js '[{"wait":2000},{"chat":"/guild"},{"click":"Bank"},{"click":"Deposit","inputs":{"amount":"5k"}},{"slot":49}]'

Steps: `chat` (sends a chat line/command), `click` (button whose label contains the text; `inputs` = dialog
input values), `slot` (clicks a slot in the open chest), `wait` (ms after the step, default 1500).
Prints every dialog (type, title, body, inputs, buttons), chest layouts and chat. `V=1.21.4` tests the
pre-dialog chest fallback. Server needs ViaVersion + ViaBackwards (copy from mc-dev's plugins).
`U=<name>` sets the username (default `DlgTester`), so several bots can run at once, e.g. a guild leader in
the background and an applicant in the foreground.

A throwaway server on port 25599 (put the Purpur jar and plugins — SimpleClans, Vault, EssentialsX, ViaVersion,
ViaBackwards — in `./sgtest` first; RCON on 25598 so it can't clash with another server):

    docker run -d --name sg-apptest --network host -e EULA=TRUE -e TYPE=CUSTOM -e CUSTOM_SERVER=/data/purpur-26.3-2642.jar \
      -e ONLINE_MODE=FALSE -e SERVER_PORT=25599 -e RCON_PORT=25598 -e LEVEL_TYPE=minecraft:flat -v "$PWD/sgtest":/data \
      itzg/minecraft-server:java25

Console commands: `docker exec sg-apptest rcon-cli --port 25598 <command>`. Remove it with `docker rm -f sg-apptest`.

Workarounds baked in: physics off and movement packets dropped (else "invalid move" kicks through Via);
`custom_click_action` payload is written as varint-length-prefixed anonymous NBT (minecraft-data's
option(nbt) definition is wrong and the server fails to decode it).

`SAVE=<file>` appends every dialog the probe sees to a JSONL file.

Other scripts here are one-off bot clients written for specific tests, kept as examples (same mineflayer setup, offline
server on 127.0.0.1): `afk.js` (idle bot), `join.js` (join and report spawn or kick), `two.js` (KitPvP combat log: one bot
hits another, which then quits), `kp.js` (KitPvP), `bounty.js` (SlayerGuilds bounties), `boatpad.js` (drives a boat over a
BoostPads pad with real `vehicle_move` packets and logs what the server sends back), `vanilla.js` (moves like a vanilla
26.1 client: position + tick_end every 50 ms, answers teleports; 26.3 kicks bots that don't), `oldver.js` (joins with an
older client version) and `trace.js` (logs every packet sent).
