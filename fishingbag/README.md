# FishingBag 1.0.0

Tabs and rod progression on top of CustomFishing's fishing bag (CustomFishing add-on, ours). `/fishingbag` opens three tabs:

- **Fish**: your catches, stored in CustomFishing's own bag (nothing moves, the same bag underneath).
- **Tackle Box** (`/tacklebox`, `/fishingbag tacklebox`): bait, lures, hooks and spare gear. It's the same bag, so bait in here
  is still used automatically.
- **Rods** (`/fishingbag rods`): the rod progression. Each rod needs the one before it plus catch requirements (CustomFishing
  statistics, counted per area = a list of loot groups, optionally per tier), and some cost scales (vanilla items with a
  `custom_data` id such as `silver_scale`), paid from the inventory on Unlock. Unlocks are saved in
  `plugins/FishingBag/players.yml`, so changing the config never re-locks anyone.

Rods are "instances": picking one puts it in the hotbar only while the player is in a fishing world (`fishing-worlds`). It
can't be dropped, stored, traded or carried out; a sweep every 5 s gives a missing rod back in the fishing world and strips
it elsewhere. Rods from the bag are unbreakable (CustomFishing skips durability on unbreakable rods). Special NPC-sold rods
(Starlight, Magical) are not part of it. `fishingbag.rod.<id>` (default false, even for ops) unlocks a rod outright.

Staff: `/fbadmin info|unlock|reset <player> [rod]`, `/fbadmin reload` (`fishingbag.admin`, op). The shipped `config.yml` is
the one production got with the Brimstone Bay release (see [`brimstone-bay/`](../brimstone-bay)): beginner, silver, golden,
blazing (bone rod, casts into lava), master, and a "coming with the next island" placeholder.

## Build

    CF_JAR=/path/to/CustomFishing-2.3.28.jar LIBS=/path/to/server/libraries ./build.sh

Compiles in an `eclipse-temurin:25-jdk` container against a CustomFishing 2.3.28+ jar and a Paper/Purpur 26.3 server's
`libraries/` folder (see the top README). Output: `build/FishingBag-1.0.0.jar`. `test/fb.js` is the scripted-bot test
(23 checks) used on a throwaway copy of the fishing server.

## Status (2026-11-29)

On production since the Brimstone Bay release (seen 2026-11-23). The rod numbers in the config were a first proposal for the
fishing team to tune.
