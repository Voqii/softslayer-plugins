# BoatTrails 1.0.0

Cosmetic particle trails behind a boat, handed out by permission (made as a prize for a boat-racing tournament). Purely
visual: it can't change speed or handling, since boats are simulated by the client. Ours, no upstream.

- A trail is a permission, `boattrails.trail.<id>`. The permission nodes are registered with default **false**, so ops
  don't get every trail automatically; `boattrails.trail.*` grants all of them.
- `/boattrail [id|off|reload]` (alias `/btrail`) picks a trail or turns it off. A player with trails and no choice gets the
  first one they own, in `config.yml` order. The choice is stored on the player. `boattrails.admin` allows `reload`.
- Only the driver of a boat makes a trail, not while vanished (`vanished` metadata) or in spectator mode, and not below
  `min-speed` (0.08 blocks per tick, so parked boats are quiet).
- `config.yml`: `interval-ticks`, `min-speed`, `offset-behind`, `offset-up`, `view-distance`, and `trails:` where each
  trail has a MiniMessage `name` and a list of particles (any Bukkit particle; `DUST` takes `color` and `size`). Six trails
  ship: gold, silver, bronze, candycane, festive, snow.

## Build

    docker run --rm -u $(id -u):$(id -g) -v "$PWD":/w -w /w maven:3.9-eclipse-temurin-25 mvn -q -B -Dmaven.repo.local=/w/.m2 package

## Status (2026-11-29)

`test/run.js` (14 checks, with the small `test/probe` helper plugin that drives a boat by teleporting it) passes on a
throwaway Purpur 26.3 server; it's on the dev server. Not verified with a real client: the offset behind and above the
boat may need tuning. TimingSystem hides other boats during a race, but the particles would still show. On production (1.0.0, seen 2026-11-23).
