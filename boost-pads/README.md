# BoostPads 1.1.1

Boost strips for ice-boat tracks, with no BoatUtils and no client mod. Ours, no upstream.

**Block pads:** put the pad block (default `OBSIDIAN`) directly under the ice. A boat driven over it gets a speed kick in the
direction it's moving (`direction: motion`) or facing (`facing`). New speed = current speed x `multiplier` (1.5), clamped to
`min-speed`/`max-speed` (1.0 / 4.0 blocks per tick; blue ice tops out near 3.6). `cooldown-ticks` (10) stops a wide strip
from firing every tick. `search-depth` is how far under the boat to look.

**Region pads (WorldGuard, optional):**

    /rg flag <region> boost-pad allow          makes the region a pad (fires once when the boat enters it)
    /rg flag <region> boost-multiplier 2.0     optional, overrides config.yml
    /rg flag <region> boost-min-speed 1.5      optional
    /rg flag <region> boost-max-speed 3.0      optional

The flags are registered in `onLoad`, so installing needs a full restart, not `/reload`. Without WorldGuard only block pads work.

Commands: `/boostpads reload | debug` (`boostpads.admin`, op). `debug` shows the driver an action bar with the boost and the
speed measured right after it. `boostpads.use` (default true): deny it to make a player immune.

**How it works:** boat physics run on the driver's client, so the server can't just set the boat's velocity: vanilla zeroes a
client-driven boat's motion on the server every tick and then sends the driver "speed 0", which stopped boats dead 1 to 3
ticks after a boost (1.1.0's bug, worst at angles). 1.1.1 sends the push (a set-entity-motion packet) to the driver's client
only and leaves the server-side boat alone. That packet is built by reflection, so check it after a Minecraft update.

## Build

    docker run --rm -u $(id -u):$(id -g) -v "$PWD":/w -w /w maven:3.9-eclipse-temurin-25 mvn -q -B -Dmaven.repo.local=/w/.m2 package

Jar: `target/BoostPads-1.1.1.jar`.

## Status (2026-11-29)

On production (1.1.1). Block pads and region pads were confirmed in game on a test track; the 1.1.1 dead-stop fix was
reproduced and verified with a scripted boat driver (12 of 12 runs stopped before, 12 of 12 clean after).
