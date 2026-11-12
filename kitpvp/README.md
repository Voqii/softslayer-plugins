# KitPvP 2.3.18-voqii (SlayerPVP)

Our patches for [jlftt/KitPvP](https://github.com/jlftt/KitPvP), a maintained fork of Cervinakuy's KitPvP.
Neither repo has a license, so the source isn't copied here: only our six patches, which apply on top of
jlftt's commit `1833630` (2.3.13). No jar is attached for the same reason. Build it yourself, see below.

## What the patches do

**`0001` Potions in kits load on MC 1.20.5+.** Stock KitPvP looks up a kit's potion by its effect. On modern
servers that lookup returns the long or strong variant, and KitPvP then fails with `Potion Type is not
upgradable` or `Extended potion type cannot be used directly`. The whole kit fails, so `/kp kit` and
`/kp preview` both break. Stock 2.3.12 failed on 60 of the 92 potion types on 26.3, including plain Swiftness,
Strength, Regeneration and Poison. The patch picks the potion type by name, and new kits save the potion type
itself, so Turtle Master and plain water/awkward bottles survive too. All 92 save and reload on 26.3. Old kit
files load without changes. The one exception is Turtle Master saved by an old version: it was stored as
Slowness, so re-save those kits.

**`0002` Kit drop points.** Picking a kit (sign, menu or `/kp kit`) teleports the player to a random drop point
in their world:

- `/kp adddrop` adds a drop point where you stand (permission `kp.command.addspawn`).
- `/kp deldrops` removes all of the world's drop points (permission `kp.command.delarena`).
- `Arena.TeleportOnKit: true` in `config.yml` turns it on. It's added automatically. Worlds with no drop
  points behave as before.

That gives the layout: `/kp addspawn` points in the lobby (where you land on entry, after a death, and with
`/kp spawn`), and `/kp adddrop` points out in the arena.

**`0003` Combat logging and staff inventories (2.3.14 + 2.3.15).**

- Combat logging is built in, so the arena doesn't need CombatLogX. A hit between two players puts both in
  combat for `Combat.Logout.Seconds` (15). While in combat, `BlockedCommands` (spawn, home, warp, tpa, hub...
  including `plugin:command` forms) are refused and an action-bar countdown shows. Logging out in an arena while
  in combat kills you: items drop like any death and the last player who hit you gets the kill and streak. Kicks
  don't count unless `PunishKicks: true`, and a server shutdown never does. Settings are under `Combat.Logout`
  in `config.yml`, added automatically. `kp.combatlog.bypass` (default **false**, but `kp.*` in LuckPerms grants
  it) skips all of it. If CombatLogX also runs in the arena world, add the world to its disabled worlds.
- `kp.inventory.keep` (default op, and a child of `kp.arena.bypass`): KitPvP never clears your inventory when you
  join, enter or leave the arena world, respawn, pick a kit or use `/kp spawn`. For staff who come in to watch
  fights. `/kp clear` still clears.

**`0004` Lobby items never leave the arena (2.3.16).** Leaving the arena world (or quitting in it) always removes
the kit selector, leave clock and other `Items.*` lobby items. Stock KitPvP only cleared anything with
`Arena.ClearInventoryOnLeave` on (off by default), and `kp.inventory.keep` skipped that clear too, so lobby items
could be carried into other worlds. Full clears still follow `ClearInventoryOnLeave` and `kp.inventory.keep`.

**`0005` No arena respawn after leaving mid-countdown (2.3.17).** With FancyDeath, a dead player spends
`Death.Title.Time` seconds as a spectator and can still run `/spawn`, `/hub`, `/home`... When the countdown ended,
KitPvP respawned them into the arena wherever they were by then, so lobby items, game mode, health and food were
applied in the other world (with Multiverse-Inventories, that world's inventory). The countdown, and the 1-tick
respawn without FancyDeath, now stop if the player has left the arena and only undo spectator mode.

**`0006` Arena limited to WorldGuard regions (2.3.18).** Stock KitPvP treats a whole world as the arena, so a world
shared with another minigame (here, boat racing) had every teleport into it hijacked to the arena spawn and its inventory
rules applied. `Arena.Regions.<world>` in `config.yml` lists WorldGuard regions; outside them the world is left alone (no
spawn teleport, inventory clear or kit rules), and an empty list keeps the old whole-world behaviour. Entering and leaving
is tracked per player (world change, teleport, walking across the edge, respawn; a death and respawn inside the arena
is not a re-entry), and `Arena.JoinCommands` / `Arena.LeaveCommands` run only on real entries and exits (players with
`kp.arena.bypass` skip them, and quitting doesn't run the leave commands).

Upstream 2.3.13 also adds `kp.arena.bypass` (default: op). Players with it keep their inventory, effects and
gamemode when they enter the arena world.

## Build

    git clone https://github.com/jlftt/KitPvP.git && cd KitPvP
    git checkout 1833630
    git am /path/to/softslayer-plugins/kitpvp/patches/*.patch
    docker run --rm -u $(id -u):$(id -g) -v "$PWD":/w -w /w maven:3.9-eclipse-temurin-25 \
      mvn -q -B -Dmaven.repo.local=/w/.m2 -DskipTests package

Install `target/KitPvP-2.3.18-voqii.jar`, not the `original-` one.

## Setting it up on SoftSlayer

- Lobby: stand on each lobby spot and run `/kp addspawn`. If old spawns are out on the arena floor, clear them
  first with `/kp delarena` (it only removes the spawn points, nothing else).
- Arena: stand where fighters should land and run `/kp adddrop`. Add several so players don't all land on the
  same block.
- Hotbar clock: it only runs what `Items.Leave.Commands` says, and the default is empty, so it does nothing.
  Set e.g. `- 'player: spawn'` and run `/kp reload`.
- `/kp spawn` takes your kit away on purpose (`Arena.ClearKitOnCommandSpawn`). It's the "back to the lobby"
  command, not the way into the arena.
- Signs: line 1 `[KitPvP]`, line 2 the type in lowercase (`kit`, `menu`, `refill`...), line 3 the kit name.

## Status (2026-11-12)

On the dev server. The potion fix was tested by saving and reloading every potion type on a throwaway 26.3
server. Drop points were tested end to end with a scripted bot: it picked a kit and landed on a drop point.
2.3.16 and 2.3.17 fix lobby items leaking into other worlds on production (bot-tested on a throwaway server).
2.3.18 was bot-tested with WorldGuard 7.0.20 and a `kparena` region: teleports outside the region are left alone,
entries and exits fire once, and a death inside the arena doesn't re-fire the entry commands. Walking across the region
edge wasn't tested (the scripted bot gets kicked for invalid movement on 26.3).

Testers need `kp.kit.*` and `kp.ability.*`. Without `kp.ability.*`, 10 of the 13 stock kits can't use their
ability items.
