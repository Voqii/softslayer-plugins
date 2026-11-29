# CustomFishing-NotRegion 1.0.0

A CustomFishing requirement expansion that adds `!region`: true when the hook is **not** inside any of the listed
WorldGuard regions. CustomFishing only ships the positive `region` requirement. Ours, no fork.

It's what lets a new fishing area sit inside an old biome-based loot setup without the two mixing: the old loot and game
groups get `!region: [brimstone_bay]` and the new area's groups get `region: [brimstone_bay]` (see the
[`brimstone-bay/`](../brimstone-bay) configs). Same arguments as `region`: a list of region ids, or a section with `values`
and `position` (`other` = the hook, the default; anything else = the player). It's true in worlds with no WorldGuard region
manager, so they behave exactly as before.

## Build

    CF_JAR=/path/to/CustomFishing-2.3.28.jar LIBS=/path/to/server/libraries WG=/path/to/worldguard-bukkit.jar WE=/path/to/worldedit-bukkit.jar ./build.sh

Compiles in an `eclipse-temurin:25-jdk` container. Output: `build/CustomFishing-NotRegion-1.0.0.jar`, which goes in
`plugins/CustomFishing/expansions/requirement/`. Expansion jars can't see CustomFishing's config `Section` class, so the
arguments are read with plain lists and reflection.

## Status (2026-11-29)

On production with the Brimstone Bay release. Checked with `/cfishing debug loot` inside and outside a region on a throwaway
server, and the generated loot tables were compared against production's old ones for every biome/world/rod/bait context
outside the region (identical).
