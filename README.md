# SoftSlayer plugins

Everything custom that runs on (or was built for) the SoftSlayer Minecraft server: our own plugins, the Discord bot,
forks of other people's plugins, and the small patches that keep third-party jars running on new Minecraft versions.

This repo is the succession plan. If you're picking the server up from Voqii, start here.

## What's what

| Folder / repo | What it is | Ours or a fork | Status (2026-11-12) |
|---|---|---|---|
| [Voqii/SlayerGuilds](https://github.com/Voqii/SlayerGuilds) (separate repo, private) | SimpleClans fork rebranded to Guilds: clan power, warps, Discord bridge, dialog menus | fork of SimpleClans | **`dialog-ui` at `3e163d6` is the version headed to production** (rivals/wars removed, dialog menus, reworked guild applications: leaders are notified, applications survive restarts; `40aa694` fixes a once-a-minute freeze from the Slayer Score reading mcMMO's database on the main thread; `7d3f18a` adds per-member guild tax with a $1k minimum and $10k cap, makes unpaid tax → grace → disband the only way a guild ends, and makes "reset everyone's KDR" console-only; `6271d38` sets the default per-member price to $1,000; `94eed71` makes guild-board posting leader-only; `dc13197` fixes `/guild bounty set` and `check`, which errored with "wrong number of arguments"; `3e163d6` stops the 5-second "Waiting for server response" screen after closing a menu with a button). Install and test steps for swapping it in for vanilla SimpleClans: [`slayerguilds/`](slayerguilds). `guilds-rebrand` (older) is on the official test server. Neither is merged to master. Its `CLAUDE.md` has the full status. |
| [Voqii/minecraft](https://github.com/Voqii/minecraft) (separate repo), branch `26.3-brigadier` | CustomJoinMessages 1.5.6-voqii: join/leave/AFK messages | fork of milan25's plugin | 1.5.6 is the current build: 1.5.5 (white `*` on custom/paid AFK messages, grey on defaults, coloured nicknames) plus no "is no longer AFK" broadcast when EssentialsX clears a stale AFK flag on join or quit. `main` is still the old 1.5.1, so build from `26.3-brigadier`. Notes in [`customjoinmessages/`](customjoinmessages). |
| [`slayerguilds/`](slayerguilds) | install guide + test checklist for SlayerGuilds (the code itself is in Voqii/SlayerGuilds) | docs | written for `94eed71`; still accurate for `3e163d6` (bug fixes only) |
| [`ss-bot/`](ss-bot) | Discord bot that relays guild chat to each guild's own Discord channel | ours | working with SlayerGuilds' bridge |
| [`doorknob/`](doorknob) | chat slur filter: other players see "I'm a doorknob!" | ours | 1.0.5: staff with `doorknob.see` see the real text tagged [Filtered]. 1.0.4 filtering confirmed in-game. |
| [`voicechat-discord/`](voicechat-discord) | Discord voice ↔ Simple Voice Chat bridge. `/dvc call` puts a player who has Simple Voice Chat into a Discord voice call (they hear the channel, it hears their mic), and several people can talk on Discord at once | fork of amsam0/voicechat-discord 3.2.1 (MIT) | 3.2.1-call.4: someone in the Discord voice channel has to let each player in (Let in / Deny buttons in the channel's chat), and the channel can see who's listening. call.3 fixes joining voice on production: its host only lets UDP replies in on the server's assigned ports, so Discord voice uses a fixed port: the server's own by default, `udp_port` per bot for another (production needs one, its query listener holds the server port). Unit, end-to-end and real-Discord tests pass; not yet re-tried on production. Needs its own Discord bot. Everything is in its `SS-FORK.md`. |
| [`slayerbot/`](slayerbot) | chat FAQ bot: answers common questions (discord, money, claims, the end...) plus a few in-jokes. Replaces ancHelperBot | ours (rewrite of Ancienty's ancHelperBot, no code reused) | 2.1.0 confirmed working in-game on the dev server. Its config is converted from production's ancHelperBot config. Remove the ancHelperBot jar when installing, or both will answer. |
| [`discord-mentions/`](discord-mentions) | `@MinecraftName` in game chat pings the linked Discord user, never a same-named stranger (DiscordSRV add-on) | ours | 1.1.0, loads fine but never tested end to end with a real bot token |
| [`chat-translate/`](chat-translate) | adds an English translation under non-English chat. Plugin + local LLM service (Gemma 3 4B on llama.cpp) | ours | testing on the dev server |
| [`customfishing-minigames/`](customfishing-minigames) | CustomFishing add-ons: DDR arrow game + Chrome-dino runner | ours (CustomFishing expansions, no fork) | DDR 1.0.2 and Dino 1.0.5 shipped |
| [`headmark/`](headmark) | lore watermark on MoreMobHeads player heads dropped in Death Valley / ClassPvP | ours | 1.1.1 for MC 26.3 (strips the emoji variation selector that drew a dotted box after the shield/sword emoji; heads dropped before 1.1.1 keep the box). Tested with production's MoreMobHeads 1.0.45 on a throwaway 26.3 server; not installed anywhere yet |
| [`blocklocker-clantags/`](blocklocker-clantags) | lets BlockLocker signs use a clan **tag** instead of the full clan name | ours | 1.0.0 |
| [`simplestaffchat/`](simplestaffchat) | SimpleStaffChat 4.4.2-voqii: staff, dev and adult chat channels (the "admin chat" channel is the 18+ adult chat) | fork of RefracDevelopment/SimpleStaffChat 4.3.5 (MIT, upstream archived) | runs on 26.3, plus bug and security fixes. 4.4.1 takes `/s` back from TimingSystem, which grabs it for `/settings`. `/a` needs a `commands.yml` alias because mcMMO owns it; see its `VOQII-FORK.md`. 4.4.2 makes InteractiveChat's `[item]`, `[inv]` and `[ender]` work in these channels (the same bridge class is in SlayerGuilds for guild chat, uncommitted there for now). Bot-tested against IC 2026.1.3.0; not on production |
| [`kudos/`](kudos) | Kudos 7.1.1-voqii: players give each other kudos (`/kudo`) | fork of Urbance/Kudos 7.1.0 (GPL-3, now on Codeberg) | fixes the chat lag you get with InteractiveChat + Kudos: kudos placeholders now read from memory instead of running ~5 queries on a fresh connection every time. 7.1.1 also stops suggesting vanished players in tab completion. 7.1.0 on the dev server since 2026-10-19, neither on production yet. See its `VOQII-FORK.md` |
| [`vanish-query/`](vanish-query) | VanishQuery 1.1.0: shapes the server's query player list, which the Discord #online-players status message reads: hides vanished players (EssentialsX only hides them from the server-list ping) and adds each player's nickname and AFK state | ours | tested on a throwaway 26.3 server, not installed anywhere yet. No config |
| [`kitpvp/`](kitpvp) | KitPvP 2.3.18-voqii (the jar is renamed SlayerPVP on the server): kit-based PvP arena with signs, kit menu and abilities | patches for jlftt/KitPvP (no license upstream, so patches only, no source or jar) | fixes kits with potions on 26.3, adds kit drop points (picking a kit in the lobby teleports you into the arena), built-in combat logging (logging out mid-fight counts as a death, `/spawn` etc. blocked in combat) and `kp.inventory.keep` so staff watching fights aren't wiped. 2.3.16/2.3.17 stop lobby items and arena respawns leaking into other worlds. 2.3.18 can limit the arena to WorldGuard regions so the world can be shared with another minigame, and adds `JoinCommands`/`LeaveCommands`. 2.3.13 on the dev server since 2026-10-20; 2.3.14 to 2.3.18 bot-tested, not on production yet. Build steps and setup in its README |
| [`timingsystem/`](timingsystem) | TimingSystem 3.5-voqii.7: the `/tt` boat-racing plugin | patches for FrostHexABG/TimingSystem 3.5 (MPL-2.0) | boats only hide other players during a time trial or heat, not in any boat anywhere; `/t times` shows each player's track stats on hover; no more "wrong BoatUtilsMode" resets when you drive onto a start line yourself; medal cups on closed (test) tracks aren't announced to everyone. New in .5 to .7: the `/settings` boat list is a file (`boats.yml`) where staff add named and lored boats with `/settings boatadmin add` and lock them behind permissions; players start with only the oak boat and unlock birch and spruce by races or time spent racing (configurable); a boat's coloured name shows above it on the track; race grid order can be reversed for a handicap (`grid.mode`); and a one-shot `setup-commands.txt` for drop-in bundles. Bot-tested on a throwaway 26.3 server, not on production yet. Build steps in its README |
| [`lootchest/`](lootchest) | LootChest 2.5.9-voqii: runs on MC 26.x, per-chest respawn variance, despawn fix, `/lc mute` | fork of Guarmanda/LootChest (GPL-3) | live (`-26.3-mute` jar) |
| [`jar-patches/`](jar-patches) | one-class fixes injected into BetterSleeping, BlueSlimeCore, DragonDropElytra and LibsDisguises | patches to third-party jars | all were needed for MC 26.2. Check whether upstream has caught up before you re-apply them. |
| [`loresmith/`](loresmith) | LoreSmith 1.0.1: `/lore` opens menus to rename items and write coloured lore (gradients, rainbow, colour picker), no client mod needed | ours | on the dev server, tested with the bot client; not on production |
| [`timing-ghost/`](timing-ghost) | TimingGhost 1.2.0: race a see-through ghost of your best TimingSystem time-trial run, the track record, or the player ranked right above you (`/ttghost pb`, `best` or `next`) | ours (TimingSystem add-on) | 1.2.0 makes ghosts follow the track after `/te move` (they used to keep driving the old spot); ghosts saved before 1.2.0 are lined up with the moved track the first time they are raced, or hidden if they no longer fit. Unit-tested, not yet run on a server; jar sent for production. 1.1.0 is on the dev server |
| [`timing-records/`](timing-records) | TimingRecords 1.0.1: announces new #1 TimingSystem time-trial records in chat | ours (TimingSystem add-on) | 1.0.1 skips closed (test) tracks unless `announce.closed-tracks: true`. 1.0.0 is on the dev server; not on production |
| [`timing-placeholders/`](timing-placeholders) | TimingPlaceholders 1.0.0: PlaceholderAPI placeholders (`%tsx_...%`) for everything TimingSystem tracks: leaderboards, personal bests, slowest/average/latest times, checkpoint splits, attempts and time played, medals, track info, player settings and teams, race history, and live run/race state (148 placeholders, plus `_raw`/`_seconds` variants) | ours (TimingSystem add-on) | Made to feed ajLeaderboards, holograms, TAB, [`player-titles/`](player-titles) earn rules and similar. Tested on a throwaway server with seeded data; live-race placeholders not tested against a real heat. Not on production |
| [`player-titles/`](player-titles) | PlayerTitles 1.1.0: WoW-style titles. Players collect them and pick one in `/titles`; it shows in the InteractiveChat hover on their name as `Title: Parkour Grandmaster`. Staff create titles in game (none are built in), can make one unique (giving it moves it from the old holder), hide it until earned, or have it granted automatically when any PlaceholderAPI number reaches a value (TimingSystem medals, races, records, mcMMO levels, balance...) | ours | 30 bot-test checks and an InteractiveChat hover test pass on a throwaway 26.3 server; earn rules tested against real TimingSystem medals. Not on any server yet. Drop it if a maintained title plugin already does the job |
| [`boat-trails/`](boat-trails) | BoatTrails 1.0.0: cosmetic particle trails behind a boat, one permission per trail (`boattrails.trail.<id>`), picked with `/boattrail`. Visual only | ours | 14 bot-test checks; on the dev server. Never seen on a real client, so the offsets may need tuning |
| [`lunge-flag/`](lunge-flag) | LungeFlag 1.0.1: WorldGuard flag `lunge`; where it is `deny` the spear Lunge enchantment is switched off and given back when the player leaves | ours | on production. 1.0.1 cut its main-thread cost after a production profile |
| [`tools/mc-dialog-probe/`](tools/mc-dialog-probe) | scripted bot client for testing SlayerGuilds' dialog/chest menus | ours (test tool) | — |

Everything else on the server (EssentialsX, LuckPerms, WorldGuard, mcMMO, etc.) is stock upstream, so it isn't in here.

Built jars of our own plugins, as deployed on 2026-10-14, are attached to the
[`deployed-2026-10-14` release](https://github.com/Voqii/softslayer-plugins/releases/tag/deployed-2026-10-14).
Jars built since then are in [`built-2026-10-15`](https://github.com/Voqii/softslayer-plugins/releases/tag/built-2026-10-15)
(Doorknob 1.0.5, DiscordMentions 1.1.0, CustomJoinMessages 1.5.5-voqii), and SlayerBot 2.1.0 plus SlayerGuilds
`ea2bdf5` are in [`built-2026-10-16`](https://github.com/Voqii/softslayer-plugins/releases/tag/built-2026-10-16).
voicechat-discord 3.2.1-call.1 and SlayerGuilds `40aa694` (the lag fix) and `6271d38` (tax/purge from `7d3f18a` + the $1,000 per-member default) and `94eed71` (leader-only board posts), plus HeadMark 1.1.0, are in
[`built-2026-10-17`](https://github.com/Voqii/softslayer-plugins/releases/tag/built-2026-10-17).
Kudos 7.1.0-voqii is in [`built-2026-10-19`](https://github.com/Voqii/softslayer-plugins/releases/tag/built-2026-10-19).
Kudos 7.1.1-voqii, VanishQuery 1.1.0, SlayerGuilds `3e163d6`, CustomJoinMessages 1.5.6-voqii, voicechat-discord 3.2.1-call.2,
SimpleStaffChat 4.4.1-voqii, LoreSmith 1.0.1, TimingGhost 1.0.0, TimingRecords 1.0.0 and TimingSystem 3.5-voqii.2 are in
[`built-2026-10-29`](https://github.com/Voqii/softslayer-plugins/releases/tag/built-2026-10-29).
TimingSystem 3.5-voqii.7, PlayerTitles 1.1.0, TimingPlaceholders 1.0.0, BoatTrails 1.0.0, LungeFlag 1.0.1,
SimpleStaffChat 4.4.2-voqii and HeadMark 1.1.1 are in
[`built-2026-11-12`](https://github.com/Voqii/softslayer-plugins/releases/tag/built-2026-11-12). KitPvP has no jar (no license upstream).
No third-party jars are committed or attached. Download those from their own pages.

## Client mods staff use

Two are ours, below. FZMM (head/item tools) and its library owo-lib had no builds for MC 26.2/26.3, so we ported them. Each fork has
`voqii/26.2` and `voqii/26.3` branches. Compare them to upstream to see exactly what was patched.

- [Voqii/FZMM-Mod](https://github.com/Voqii/FZMM-Mod): `a281a1a` 26.2 port, `0c8f003` duplicate-stack crash fix in the
  "Useful block states" tab, `d6a8507` 26.3 port.
- [Voqii/owo-lib](https://github.com/Voqii/owo-lib): `voqii/26.2` = kouhe3's community 26.2 port + our zero-size scissor
  guard (`a0d374c6`). `voqii/26.3` = Raghav314's 26.3 port + one commit so it publishes locally (`892f7f06`).
- Build order: owo-lib first (`./gradlew publishToMavenLocal`), then FZMM (`./gradlew build`). FZMM's build looks in
  `mavenLocal()` for `owo-lib 0.13.1+26.3`. Once upstream ships official 26.x builds, use those instead.
- [`client-mods/bookshelf-sneak/`](client-mods/bookshelf-sneak): holds sneak while your crosshair is on a bookshelf, so
  BetterBookshelfs' storage menu (which has no permission check) doesn't open on a normal click. Ours, Fabric 26.3.
- [`client-mods/hotbar-reload/`](client-mods/hotbar-reload): re-reads saved hotbars when `hotbar.nbt` changes on disk, so a
  script can push hotbars without restarting the client. Ours, Fabric 26.3.
- Brightness Aura 1.6.6 had no 26.3 build either: [`client-mods/brightness-aura/`](client-mods/brightness-aura) has a
  two-instruction bytecode patch for the 26.2 jar (`python3 patch.py in.class out.class`). Use the official build once it exists.

## Building

The build machine has no JDK or Maven installed. Everything compiles inside Docker:

- Maven projects (`doorknob`, `discord-mentions`, `slayerbot`, `kudos`, `timing-ghost`, `timing-records`, `timing-placeholders`, `player-titles`, `boat-trails`, `lunge-flag`, SlayerGuilds, CustomJoinMessages; `vanish-query` and `loresmith` have their own `build.sh`; the three timing add-ons need TimingSystem's jar in `lib/` first):
  `docker run --rm -u $(id -u):$(id -g) -v "$PWD":/w -w /w maven:3.9-eclipse-temurin-25 mvn -Dmaven.repo.local=/w/.m2 package`
  (run it from the project folder; jar lands in `target/`).
- `build.sh` projects (`chat-translate/plugin`, `customfishing-minigames`, `blocklocker-clantags`, `lootchest/26.3`)
  compile with `eclipse-temurin:25-jdk` against the dev server's `/data/libraries`.
  A Paper/Purpur server jar (paperclip) doesn't contain the API classes. The scripts `docker cp` the libraries out of
  the running server container (`CONTAINER=mc-dev` by default) or take a `LIBS=` path.
- `voicechat-discord` is Gradle plus a Rust library (Discord voice). Both build in Docker; the steps and its
  test suites are in `voicechat-discord/SS-FORK.md`.
- Target Java 21 bytecode (`--release 21`). MC 26.x APIs themselves need a JDK 25 compiler.

## Things that will bite you

- **Netty-hooking plugins can kill every login.** If a plugin injects into the network pipeline and then fails to enable
  (seen with floodgate on 26.3, and AxiomPaper when CoreProtect wouldn't load), every connection dies, status pings
  included. It looks like a DNS or tunnel problem but it isn't. After any Minecraft version bump, check that a status ping works.
- **Never install FastAsyncWorldEdit next to WorldEdit.** FAWE claims the same main class. It replaces WorldEdit, it doesn't run beside it.
- **ViaVersion and ViaBackwards must be updated together** or ViaBackwards' protocols fail to load.
- **EssentialsX chat replaces the chat renderer at HIGHEST and ignores the message argument.** Any plugin that rewrites chat
  has to listen at MONITOR and edit the rendered component (see Doorknob's source).
- **SlayerGuilds/SimpleClans purge settings:** with upstream defaults (7/2/30 days), the first boot on production's database
  would delete inactive clans and roughly 850 clanless players. Check the `purge:` values before swapping jars on production.
- **Redeploy jars under a new filename.** Overwriting a jar in place can make the JVM serve stale classes from its cached JarFile.
- Purpur puts the build number into the version string (`26.2.build.2610`). Several plugins' version parsers choke on
  it, or on the new `26.x` numbering in general. That's what most of `jar-patches/` and the LootChest fork fix.

## Handover checklist

- Add the new maintainer as a collaborator here and on **Voqii/SlayerGuilds** (it's private).
- Bot tokens and bridge secrets are **not** in git. Make new ones: Discord Developer Portal → reset token, and set
  `secret` in `plugins/SimpleClans/bridge-config.yml` to match the bot's `.env`.
- The production server is on a Pterodactyl panel host that has no shell and can't accept inbound connections, so
  SlayerGuilds runs its bridge in `mode: remote` and pushes to the bot (`BRIDGE_MODE=listen`), which has to be reachable over HTTPS.
