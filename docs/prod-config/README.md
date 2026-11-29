# Production config notes (performance, BetonQuest)

Config changes made on production in 2026-11 and what was learned getting there. Production is on a Pterodactyl panel with
no shell, so all of these are line edits in the panel's file manager. Whole server config files are deliberately not in
this repo (they hold seeds and host-specific settings): only the lines that changed. Profiles came from spark
(`/spark profiler`); spark's config dumps redact `spigot.yml` seeds and Paper's feature seeds, so never rebuild those files
from a spark dump, edit the real ones.

## The four lag fixes (live since 2026-11-06)

Mean tick time went from ~73 ms with 29 players to 31-33 ms with 21 players, 20 TPS.

| File | Setting | Was | Now |
|---|---|---|---|
| `bukkit.yml` | `ticks-per`: `water-spawns`, `water-ambient-spawns`, `water-underground-creature-spawns`, `axolotl-spawns` | 1 | 20 |
| `spigot.yml` | `world-settings.default.hanging-tick-frequency` (item frames, paintings) | -1 | 100 |
| `purpur.yml` | villager lobotomize `wait-until-trade-locked` | true | false |
| `config/paper-world-defaults.yml` | `mobs-can-always-pick-up-loot` `zombies` | true | false |

`hanging-tick-frequency: -1` means "check every tick", not "off" (checked in the server bytecode). Restart to apply
(`purpur.yml` also takes `/purpur reload`). Zombies that had already picked up loot are persistent; remove them with
`/minecraft:kill` (EssentialsX owns `/kill`).

Also suggested at the time, not confirmed applied: BetonQuest `debug.history: 0`.

## Later tuning (as seen on 2026-11-23)

- `spigot.yml`: entity activation range monsters 32, misc 16, water 16, and `mob-spawn-range` 6 (default 8). Live.
- `gamerule spawn_mobs false` in the worlds that don't need natural mobs (fishing, shops, creative, kitpvp, parkour,
  classpvp, hide and seek): `execute in minecraft:<world> run gamerule spawn_mobs false`. Live.
- **`bukkit.yml` `ticks-per` does not apply on production.** Multiverse-Core 5.7.3 checks `apply-entity-spawn-limit`
  (true) instead of `apply-entity-spawn-rate` before applying spawn rates, so every world's `tick-rate: '@bukkit'` sets -1,
  which Purpur treats as "every tick". Tested on a copy of production's setup: edits to `ticks-per` change nothing at
  runtime. With the rates really applied (MV `'@unset'`), only the monster rate cut spawning cost (about -70% of
  `spawnForChunk`); slowing water/ambient to 400 *raised* hostiles near players by about 30% (cause unknown). Measure before
  promising spawn gains.
- ImageFrame `CacheControlMode: DYNAMIC` (was `MANUAL_PERSISTENT`, which loaded the colour cache of all ~209k maps at start
  and never let go: +7.7 GB heap). Needs a restart.
- WorldGuard 7.0.19+: set `regions.use-pre-creature-spawn-event: false` in WorldGuard's `config.yml` (`/wg reload`).
  Since WorldGuard PR #2300, a region with `deny-spawn` on a monster type (Death Valley denies creeper and slime) cancels
  natural spawns at Paper's pre-spawn event, which charges the per-player mob backoff, so nearly all monster spawning in
  that region stops. With the old event path `deny-spawn` still works and spawning comes back.
- Load scales with players and with which bases are loaded (~1.4-2.2 ms per player per tick); villager halls, mob farms,
  hopper minecarts and dropped-item piles are the usual hotspots. Plugins were 4-9% of the tick in every profile.

## JVM flags (panel "flags" field)

The panel puts its own `-Xms/-Xmx` before the flags field, so an `-Xmx` in the field wins. Production runs ZGC since
2026-11-21 (pauses went from 80-90 ms with G1 to ~0.01 ms):

    -Xms16G -Xmx16G -XX:+UseZGC -XX:+DisableExplicitGC -XX:+PerfDisableSharedMem -Dterminal.jline=false -Dterminal.ansi=true -Dpaper.playerconnection.keepalive=120

ZGC with a 32 GB heap would not start on that host (about 3 hours down; only the owner can edit the flags). 16 GB works;
20 GB was proposed. Rollback (G1, Aikar's flags):

    -XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200 -XX:+UnlockExperimentalVMOptions -XX:+DisableExplicitGC -XX:+AlwaysPreTouch -XX:G1NewSizePercent=40 -XX:G1MaxNewSizePercent=50 -XX:G1HeapRegionSize=16M -XX:G1ReservePercent=15 -XX:G1HeapWastePercent=5 -XX:G1MixedGCCountTarget=4 -XX:InitiatingHeapOccupancyPercent=20 -XX:G1MixedGCLiveThresholdPercent=90 -XX:G1RSetUpdatingPauseTimePercent=5 -XX:SurvivorRatio=32 -XX:+PerfDisableSharedMem -XX:MaxTenuringThreshold=1 -Dusing.aikars.flags=https://mcflags.emc.gs/ -Dterminal.jline=false -Dterminal.ansi=true -Daikars.new.flags=true -Dpaper.playerconnection.keepalive=120

## FarmControl: hostile mobs only

[`farmcontrol/`](farmcontrol) is a FarmControl 1.3.0 config (`config.yml` + `profiles.yml`, drop in `plugins/FarmControl/`,
then restart or `/fc reload`). Every 30 s, piles of 15+ hostile mobs within 5 blocks of each other (mob-farm pits, spawner
piles) lose their awareness: no targeting or pathfinding, but they still fall, get pushed by water, die and drop loot and XP,
so farms keep working; hitting one wakes it. It never touches animals or villagers, never kills or removes anything, skips
named/leashed/tamed mobs and Citizens NPCs, and only runs in world, world_nether, world_the_end, world_resource and
world_resourcenether. The older production profiles `trim-animal-farms` / `hard-nerf-animal-farms` killed zoo animals and
are deliberately gone. FarmControl showed up in production's profile on 2026-11-24. `/fc status` shows what it's doing.

## BetonQuest (production: 3.3.0-DEV-52)

- **`pickrandom` runs dry.** In that build `PickRandomAction` removes each picked entry from the cached list it was parsed
  into, so after enough rolls it does nothing for anyone until `/bq reload`. Don't use it. One `command` action instead:
  `execute store result score %player% <objective> run random value 1..100000`, then
  `execute if score %player% <objective> matches <a>..<b> run ...` per outcome. The Geodes package in
  [`brimstone-bay/`](../../brimstone-bay) works this way.
- BetonQuest 3 syntax: they're *actions* (not events), `package>id` is the separator, `pickrandom` weights are `w~action`
  (at most one decimal), items need a `simple ` prefix, matching a plugin item by name needs
  `name:@[minimessage]<!italic><colour>Name`, an NPC by name is `citizens <Name> byName` plus `npc_conversations`. The
  `command` action breaks on double quotes (use SNBT single quotes). The plugin has no `q` command alias (only
  `bq`/`betonquest`/`quest`/`quests`), so a CustomFishing action running `q event ...` (production's silver-fish quest
  hook) most likely does nothing.
- **MerryMelon package:** it was written in BetonQuest 2.x syntax but its `package.yml` claimed `3.2.0-QUEST-2`, so the
  migrations were skipped and only 20 actions loaded (the receptionist NPC wasn't linked). Fix: set
  `version: 2.2.1-QUEST-1` in its `package.yml` and let BetonQuest's own migrator convert it on start, then fix by hand what
  the migrator gets wrong (its package-separator rewrite turned `east. &e` into `east> &e` in a text line), the
  `npcs`/`npc_conversations` links and three missing items (coal, oak_log, melon_slice). Two players were stuck with an
  in-progress tag from removed quests; delete those tags from the database. The fixed package itself isn't in this repo.
