# IbrUtils 1.0.0-voqii.1

Our patch for [FrostHexABG/IBRUtils](https://github.com/FrostHexABG/IBRUtils), the ice-boat-racing helper BoatLabs uses to
show boat desync: during a TimingSystem heat, each driver gets a non-colliding lightning rod (an item display) at their
**server-side** boat position every tick, visible only to drivers in the same heat, so everyone can see where the server
thinks a boat is. `/togglerods` hides them for yourself, `/togglerods global` for everyone.

Upstream has no license, so like [`kitpvp/`](../kitpvp) only our patch is here: no source, no jar. It applies on top of
upstream commit `69d1a18` (2026-03-19, the latest when we forked).

## What the patch does (`0001`)

- **Upstream's `BoatKiller` is off.** It deletes every boat without a player in it, in every world, whenever a player loads
  the chunk: parked boats, and chest boats with their items. That is fine on a racing-only server and destroys things on a
  survival one. It now only runs with `boat-killer.enabled: true` in `config.yml` (default false) and warns at startup.
- Rods are not saved with the chunk (`setPersistent(false)`), so a crash can't leave them in the world, and they're removed on disable.
- Builds on 26.3 without Lombok (two getters written out), against paper-api 26.3 and a local TimingSystem jar.
- Permissions declared: `ibrutils.togglerods` (default true), `ibrutils.togglerods.global` (op).

## Build

    git clone https://github.com/FrostHexABG/IBRUtils.git && cd IBRUtils
    git checkout 69d1a18
    git am /path/to/softslayer-plugins/ibrutils/patches/*.patch
    mkdir -p lib && cp /path/to/TimingSystem-3.5-voqii.<n>.jar lib/TimingSystem.jar
    docker run --rm -u $(id -u):$(id -g) -v "$PWD":/w -w /w maven:3.9-eclipse-temurin-25 mvn -q -B -Dmaven.repo.local=/w/.m2 package

Jar: `target/IbrUtils-1.0.0-voqii.1.jar`. It depends on TimingSystem at runtime too.

## Status (2026-11-29)

On production (seen 2026-11-23). Bot-tested on a throwaway 26.3 server with TimingSystem: no rods before a race, one per
driver during a heat, none after; empty boats survive with the boat killer off; no exceptions. Whether the rods look right
on a real client wasn't checked by the bot (it mislabels display entities through ViaBackwards).
