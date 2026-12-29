# SoftSlayer plugins

Everything custom that runs on (or was built for) the SoftSlayer Minecraft server: our own plugins, the Discord bot,
forks of other people's plugins, and the small patches that keep third-party jars running on new Minecraft versions.

This repo is the succession plan. If you're picking the server up from Voqii, start here.

## What's what

| Folder / repo | What it is | Ours or a fork | Status (2026-11-29) |
|---|---|---|---|
| [Voqii/SlayerGuilds](https://github.com/Voqii/SlayerGuilds) (separate repo, private) | SimpleClans fork rebranded to Guilds: clan power, warps, Discord bridge, dialog menus | fork of SimpleClans | **On production at `e3a420b1`**, which is now both `master` and `dialog-ui` (the branches are identical). It is `3e163d6` (rivals/wars removed, dialog menus, reworked applications, the Slayer Score lag fix, per-member guild tax with a $1k minimum and $10k cap where unpaid tax → grace → disband is the only way a guild ends, leader-only board posts, `/guild bounty` fix, no "Waiting for server response" after closing a menu) plus a contributor's guild-website API (bans and mutes checked against LiteBans). The InteractiveChat `[item]`-in-guild-chat bridge is not committed there yet. Install and test steps: [`slayerguilds/`](slayerguilds). Its `CLAUDE.md` has the full status. |
| [Voqii/minecraft](https://github.com/Voqii/minecraft) (separate repo), branch `26.3-brigadier` | CustomJoinMessages 1.5.6-voqii: join/leave/AFK messages | fork of milan25's plugin | On production. 1.5.6 = 1.5.5 (white `*` on custom/paid AFK messages, grey on defaults, coloured nicknames) plus no "is no longer AFK" broadcast when EssentialsX clears a stale AFK flag on join or quit. `main` is still the old 1.5.1, so build from `26.3-brigadier`. Notes in [`customjoinmessages/`](customjoinmessages). |
| [`slayerguilds/`](slayerguilds) | install guide + test checklist for SlayerGuilds (the code itself is in Voqii/SlayerGuilds) | docs | written for `94eed71`; still accurate for `e3a420b1` |
| [`ss-bot/`](ss-bot) | Discord bot that relays guild chat to each guild's own Discord channel | ours | working with SlayerGuilds' bridge |
| [`doorknob/`](doorknob) | chat slur filter: other players see "I'm a doorknob!" | ours | 1.0.5 on production: staff with `doorknob.see` see the real text tagged [Filtered] |
| [`voicechat-discord/`](voicechat-discord) | Discord voice ↔ Simple Voice Chat bridge. `/dvc call` puts a player who has Simple Voice Chat into a Discord voice call (they hear the channel, it hears their mic), and several people can talk on Discord at once | fork of amsam0/voicechat-discord 3.2.1 (MIT) | **3.2.1-call.5 is live on production** (real calls with Simple Voice Chat players). call.5 fixes clicking heard in Discord while a Minecraft player talks and makes music bots sound right in Simple Voice Chat; call.3/.4 make Discord voice use a fixed UDP port, which production's host needs (`udp_port` per bot, see [`tools/udp-probe/`](tools/udp-probe)). Someone in the Discord voice channel lets each player in (Let in / Deny buttons). Needs its own Discord bot. Everything is in its `SS-FORK.md`. |
| [`slayerbot/`](slayerbot) | chat FAQ bot: answers common questions (discord, money, claims, the end...) plus a few in-jokes. Replaces ancHelperBot | ours (rewrite of Ancienty's ancHelperBot, no code reused) | 2.1.0 on production. Remove the ancHelperBot jar when installing, or both will answer. |
| [`discord-mentions/`](discord-mentions) | `@MinecraftName` in game chat pings the linked Discord user, never a same-named stranger (DiscordSRV add-on) | ours | 1.1.0 on production |
| [`chat-translate/`](chat-translate) | adds an English translation under non-English chat. Plugin + local LLM service (Gemma 3 4B on llama.cpp) | ours | **abandoned 2026-11-10**, never on production; kept for reference only |
| [`customfishing-minigames/`](customfishing-minigames) | CustomFishing add-ons: DDR arrow game + Chrome-dino runner | ours (CustomFishing expansions, no fork) | DDR 1.1.0 and Dino 1.1.0 (Bedrock mode) on production with the Brimstone Bay release |
| [`customfishing-notregion/`](customfishing-notregion) | CustomFishing `!region` requirement (true when the hook is *outside* the listed WorldGuard regions), so a new fishing area doesn't mix with the old biome loot | ours (CustomFishing expansion) | 1.0.0 on production with the Brimstone Bay release |
| [`fishingbag/`](fishingbag) | FishingBag 1.0.0: `/fishingbag` with Fish / Tackle Box / Rods tabs on top of CustomFishing's bag, and rod progression (catch fish + pay scales to unlock; rods only exist in the fishing world) | ours (CustomFishing add-on) | on production with the Brimstone Bay release |
| [`bedrock-fishing/`](bedrock-fishing) | BedrockFishing 1.2.0 + the generators for the SlayerShoals Bedrock pack and Geyser item mapping: CustomFishing minigame bars and custom fish/rod textures for Bedrock (Geyser) players | ours | on production with the Brimstone Bay release; checked on an iPad |
| [`brimstone-bay/`](brimstone-bay) | the Brimstone Bay fishing release configs: 129 new fish, areas, geodes, staff rods, fishdex pages, Geologist quest, FishingBag rods | configs | live on production. The resource pack isn't in git (third-party models in it); see its README |
| [`headmark/`](headmark) | lore watermark on MoreMobHeads player heads dropped in Death Valley / ClassPvP | ours | 1.1.1 on production (strips the emoji variation selector that drew a dotted box after the shield/sword emoji) |
| [`blocklocker-clantags/`](blocklocker-clantags) | lets BlockLocker signs use a clan **tag** instead of the full clan name | ours | 1.0.0 on production |
| [`simplestaffchat/`](simplestaffchat) | SimpleStaffChat 4.4.2-voqii: staff, dev and adult chat channels (the "admin chat" channel is the 18+ adult chat) | fork of RefracDevelopment/SimpleStaffChat 4.3.5 (MIT, upstream archived) | 4.4.2 on production: runs on 26.3, bug and security fixes, takes `/s` back from TimingSystem (`/a` needs a `commands.yml` alias because mcMMO owns it; see its `VOQII-FORK.md`), and InteractiveChat's `[item]`, `[inv]` and `[ender]` work in these channels |
| [`kudos/`](kudos) | Kudos 7.1.2-voqii: players give each other kudos (`/kudo`) | fork of Urbance/Kudos 7.1.0 (GPL-3, now on Codeberg) | 7.1.2 on production. Fixes the chat lag with InteractiveChat + Kudos (placeholders read from memory instead of ~5 queries on a fresh connection each), and vanished players can't be found or tab-completed by `/kudo`. See its `VOQII-FORK.md` |
| [`vanish-query/`](vanish-query) | VanishQuery 1.1.0: shapes the server's query player list, which the Discord #online-players status message reads: hides vanished players (EssentialsX only hides them from the server-list ping) and adds each player's nickname and AFK state | ours | 1.1.0 on production. No config |
| [`betterbookshelfs/`](betterbookshelfs) (also [Voqii/betterbookshelfs](https://github.com/Voqii/betterbookshelfs), private) | BetterBookshelfs 1.14.4-voqii.2: bookshelves you can store books in, and the view-only library where players copy books | fork of JasperBouwman/BetterBookShelfs 1.14.4 (MIT, last updated 2019) | **Ready, not on production yet** (production runs upstream 1.14.4). Permissions instead of tripwire-hook keys (`betterbookshelfs.librarian` edits and switches shelves, `betterbookshelfs.use` uses open shelves), new library books copyable without the rename-and-cycle trick, saves after every change so a crash can't dupe books, a WorldGuard-blocked break no longer spills the shelf. See its `VOQII.md` |
| [`tab-tidy/`](tab-tidy) | TabTidy 1.2.1: hides commands a player can't use from tab-complete (EssentialsX/BlueSlimeCore nodes plus a `rules.yml` table built on a copy of production); hiding never blocks a command | ours | 1.2.1 on production (fixes 1.2.0's slow ticks) |
| [`chat-clock/`](chat-clock) | ChatClock 1.0.0: hover a chat line to see when it was sent, in your own timezone (`/clock`) | ours | on production |
| [`vpngate/`](vpngate) | VPNGate 1.1.0: new accounts must join once without a VPN/proxy before they can use one, so ban evaders show a real IP | ours | production runs 1.0.0; 1.1.0 (blocked accounts get a silent LiteBans kick like AcceptTheRules) is a tested jar-only swap |
| [`vc-moderate/`](vc-moderate) | VCModerate 1.0.0: staff can list and join any Simple Voice Chat group, password-locked included | ours | e2e-tested, not on production |
| [`kitpvp/`](kitpvp) | KitPvP 2.4.2-voqii (the jar is renamed SlayerPVP on the server): kit-based PvP arena with signs, kit menu and abilities, plus `/duel` | patches for jlftt/KitPvP (no license upstream, so patches only, no source or jar) | production runs 2.3.18 (potion fix, drop points, combat logging, `kp.inventory.keep`, no lobby-item leaks, WorldGuard-region arenas). 2.3.19 to 2.4.2 add kit pads, vanilla item strings, duels (1v1/2v2/4v4) and the drop-in [ClassPvP → KitPvP conversion](kitpvp/classpvp-to-kitpvp); bot-tested, not on production yet |
| [`timingsystem/`](timingsystem) | TimingSystem 3.5-voqii.13: the `/tt` boat-racing plugin | patches for FrostHexABG/TimingSystem 3.5 (MPL-2.0) | **3.5-voqii.12 is on production**: boats only hide others while racing, `/t times` hovers, no stale BoatUtils resets, quiet closed tracks, `boats.yml` with lored boats and unlocks by races/time, boat name tags, grid order modes, pale oak boats, `/race create` auto-start and timeouts, the drag fix. .13 (attempts and time spent no longer reset after a restart, an upstream bug) is tested, not deployed. Build steps in its README |
| [`ibrutils/`](ibrutils) | IbrUtils 1.0.0-voqii.1: lightning rods at each heat driver's server-side boat position, to show desync | patch for FrostHexABG/IBRUtils (no license upstream, so patch only, no jar) | on production. Upstream's boat killer (deletes every empty boat in loaded chunks, all worlds) is off unless enabled |
| [`boost-pads/`](boost-pads) | BoostPads 1.1.1: boost strips for ice-boat tracks without BoatUtils (pad block under the ice, or WorldGuard region pads) | ours | 1.1.1 on production |
| [`boat-trails/`](boat-trails) | BoatTrails 1.0.0: cosmetic particle trails behind a boat, one permission per trail (`boattrails.trail.<id>`), picked with `/boattrail`. Visual only | ours | on production. Never checked on a real client, so the offsets may need tuning |
| [`boat-cosmetics/`](boat-cosmetics) | jet-engine model and rainbow (pale oak) boat skin resource pack, plus the BoatFX 0.3.0 prototype that mounts the engine on a boat | ours | prototype, only on the fishing test server |
| [`slayer-cup/`](slayer-cup) | SlayerCup 1.0.0: weekly TimingSystem championship (3 featured tracks, F1 points for drivers and guilds, 4-week seasons, cosmetic prizes) | ours (TimingSystem add-on) | pitched and built, 84 unit tests pass; integration tests and review unfinished; never deployed |
| [`lootchest/`](lootchest) | LootChest 2.5.9-voqii: runs on MC 26.x, per-chest respawn variance, despawn fix, `/lc mute` | fork of Guarmanda/LootChest (GPL-3) | live (`-26.3-mute` jar) |
| [`jar-patches/`](jar-patches) | one-class fixes injected into BetterSleeping, BlueSlimeCore, DragonDropElytra and LibsDisguises | patches to third-party jars | all were needed for MC 26.2. Check whether upstream has caught up before you re-apply them. |
| [`loresmith/`](loresmith) | LoreSmith 1.0.1: `/lore` opens menus to rename items and write coloured lore (gradients, rainbow, colour picker), no client mod needed | ours | on production |
| [`timing-ghost/`](timing-ghost) | TimingGhost 1.2.0: race a see-through ghost of your best TimingSystem time-trial run, the track record, or the player ranked right above you (`/ttghost pb`, `best` or `next`) | ours (TimingSystem add-on) | 1.2.0 on production (ghosts follow the track after `/te move`) |
| [`timing-records/`](timing-records) | TimingRecords 1.0.1: announces new #1 TimingSystem time-trial records in chat | ours (TimingSystem add-on) | 1.0.1 on production (skips closed test tracks) |
| [`timing-placeholders/`](timing-placeholders) | TimingPlaceholders 1.0.0: PlaceholderAPI placeholders (`%tsx_...%`) for everything TimingSystem tracks: leaderboards, personal bests, slowest/average/latest times, checkpoint splits, attempts and time played, medals, track info, player settings and teams, race history, and live run/race state (148 placeholders, plus `_raw`/`_seconds` variants) | ours (TimingSystem add-on) | on production. Made to feed ajLeaderboards, holograms, TAB, [`player-titles/`](player-titles) earn rules and similar. Live-race placeholders not tested against a real heat |
| [`player-titles/`](player-titles) | PlayerTitles 1.2.2: WoW-style titles. Players collect them and pick one in `/titles`; it shows in the InteractiveChat hover on their name as `Title: Parkour Grandmaster`. Staff create titles in game, can make one unique, hide it until earned, or grant it automatically when any PlaceholderAPI number reaches a value. 1.2.x adds `/titles show` and an optional title line above the head | ours | bot-tested, not on production (1.1.0 was on the staff test server). Drop it if a maintained title plugin already does the job |
| [`lunge-flag/`](lunge-flag) | LungeFlag 1.0.1: WorldGuard flag `lunge`; where it is `deny` the spear Lunge enchantment is switched off and given back when the player leaves | ours | 1.0.1 on production |
| [`docs/prod-config/`](docs/prod-config) | the production config changes that fixed lag (bukkit/spigot/purpur/paper lines), spawn findings, JVM flags, a FarmControl hostile-farm profile, BetonQuest gotchas | docs + configs | the four lag fixes, ZGC and the spawn gamerules are live |
| [`tools/mc-dialog-probe/`](tools/mc-dialog-probe) | scripted bot client for testing dialog/chest menus, plus the one-off bot scripts used for other tests | ours (test tool) | — |
| [`tools/udp-probe/`](tools/udp-probe) | UdpProbe: checks which ports get UDP replies from the internet (found production's host UDP filter) | ours (diagnostic) | — |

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
[`built-2026-11-12`](https://github.com/Voqii/softslayer-plugins/releases/tag/built-2026-11-12).
Everything built since then (TimingSystem 3.5-voqii.13, Kudos 7.1.2-voqii, voicechat-discord 3.2.1-call.5, PlayerTitles 1.2.2,
the CustomFishing DDR/Dino 1.1.0 and NotRegion expansions, FishingBag, BedrockFishing, BoostPads, VPNGate, ChatClock,
TabTidy, VCModerate, BoatFX, SlayerCup) is in
[`built-2026-11-29`](https://github.com/Voqii/softslayer-plugins/releases/tag/built-2026-11-29). KitPvP and IbrUtils have no
jar (no license upstream).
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
  BetterBookshelfs' storage menu (open shelves work for every player) doesn't open on a normal click. Ours, Fabric 26.3.
- [`client-mods/hotbar-reload/`](client-mods/hotbar-reload): re-reads saved hotbars when `hotbar.nbt` changes on disk, so a
  script can push hotbars without restarting the client. Ours, Fabric 26.3.
- Brightness Aura 1.6.6 had no 26.3 build either: [`client-mods/brightness-aura/`](client-mods/brightness-aura) has a
  two-instruction bytecode patch for the 26.2 jar (`python3 patch.py in.class out.class`). Use the official build once it exists.

## Building

The build machine has no JDK or Maven installed. Everything compiles inside Docker:

- Maven projects (`doorknob`, `discord-mentions`, `slayerbot`, `kudos`, `timing-ghost`, `timing-records`, `timing-placeholders`, `player-titles`, `boat-trails`, `lunge-flag`, `boost-pads`, `vpngate`, `chat-clock`, `boat-cosmetics/plugin`, SlayerGuilds, CustomJoinMessages; `vanish-query`, `loresmith` and `slayer-cup` have their own `build.sh`; the three timing add-ons and SlayerCup need TimingSystem's jar in `lib/` first; VPNGate needs its database downloaded first, see its README):
  `docker run --rm -u $(id -u):$(id -g) -v "$PWD":/w -w /w maven:3.9-eclipse-temurin-25 mvn -Dmaven.repo.local=/w/.m2 package`
  (run it from the project folder; jar lands in `target/`).
- `build.sh` projects (`chat-translate/plugin`, `customfishing-minigames`, `customfishing-notregion`, `fishingbag`, `bedrock-fishing`, `tab-tidy`, `vc-moderate`, `tools/udp-probe`, `blocklocker-clantags`, `lootchest/26.3`)
  compile with `eclipse-temurin:25-jdk` against the dev server's `/data/libraries`.
  A Paper/Purpur server jar (paperclip) doesn't contain the API classes. The scripts `docker cp` the libraries out of
  the running server container (`CONTAINER=mc-dev` by default) or take a `LIBS=` path.
- `voicechat-discord` is Gradle plus a Rust library (Discord voice). Both build in Docker; the steps and its
  test suites are in `voicechat-discord/SS-FORK.md`.
- Forks without a license upstream (`kitpvp`, `ibrutils`) and TimingSystem are patch series: clone upstream, check out the
  commit named in the folder's README, `git am` the patches, build. Each series was checked to reproduce our tree exactly.
- Target Java 21 bytecode (`--release 21`). MC 26.x APIs themselves need a JDK 25 compiler.
- Always cap build and test containers (`--memory`); an uncapped throwaway server once froze the build host.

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
- **Multiverse-Core 5.7.3 ignores `bukkit.yml` `ticks-per`** (every world's `tick-rate: '@bukkit'` becomes "every tick"),
  and **BetonQuest 3.3.0-DEV-52's `pickrandom` runs out** after a few rolls until `/bq reload`. Details and workarounds in
  [`docs/prod-config/`](docs/prod-config).
- **IbrUtils upstream deletes every empty boat** (chest boats and their items too) in every chunk a player loads. Our patch
  turns that off; never install the upstream jar on a survival server.
- Purpur puts the build number into the version string (`26.2.build.2610`). Several plugins' version parsers choke on
  it, or on the new `26.x` numbering in general. That's what most of `jar-patches/` and the LootChest fork fix.

## Handover checklist

- Add the new maintainer as a collaborator here and on **Voqii/SlayerGuilds** (it's private).
- Bot tokens and bridge secrets are **not** in git. Make new ones: Discord Developer Portal → reset token, and set
  `secret` in `plugins/SimpleClans/bridge-config.yml` to match the bot's `.env`.
- The production server is on a Pterodactyl panel host that has no shell and can't accept inbound connections, so
  SlayerGuilds runs its bridge in `mode: remote` and pushes to the bot (`BRIDGE_MODE=listen`), which has to be reachable over HTTPS.
- The voicechat-discord bridge bot's token is in its config on the server only; reset it in the Developer Portal if you
  take over, and give the bot View Channel, Send Messages, Read Message History and Change Nickname in the voice channel.
- The server resource pack (`ResourcePackSlayer.zip`) isn't in git: it has paid third-party models in it. Get it from the
  owner; `brimstone-bay/` and `bedrock-fishing/` say what our parts of it are.
