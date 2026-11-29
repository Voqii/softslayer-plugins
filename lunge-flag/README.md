# LungeFlag 1.0.1

A WorldGuard flag, `lunge`, that turns off the spear Lunge enchantment inside a region. Spears otherwise work normally.
Ours, no upstream. It exists because nothing else did this per region: SpearControl strips the enchantment permanently on
every world, WorldGuardExtraFlags' spear flag blocks all spear use, and EssentialsX AntiBuild doesn't cover the jab.

While a player is in a `lunge deny` region, Lunge is taken off the spears they carry and its level is kept in the item's
persistent data; when they leave (walk out, teleport, change world) it's put back exactly, and other enchantments are never
touched. Players online at shutdown get theirs back. Someone who logs off inside a denied region keeps a spear without Lunge
until they next log in elsewhere (the level is still on the item).

    rg flag __global__ -w world_parkour lunge deny       a whole world
    rg flag arena lunge deny                              one region
    rg flag arena lunge allow                             a higher-priority region can undo it

`lungeflag.bypass` (default false, even for ops) keeps Lunge in denied regions. `config.yml`: `message` (action bar when
Lunge is switched off, empty for none) and `sweep-ticks` (safety re-check, default 10). The flag is registered in `onLoad`,
so adding the plugin needs a full restart, not `/reload`.

**1.0.1 performance:** a production profile showed 1.0.0 at about 0.27 ms per tick. Moving only rescans the inventory when
the region verdict actually changes, inventory events and the sweep do the full scans, the restore reads item data without
copying the stack, and each player is checked at most once per tick.

## Build

    docker run --rm -u $(id -u):$(id -g) -v "$PWD":/w -w /w maven:3.9-eclipse-temurin-25 mvn -q -B -Dmaven.repo.local=/w/.m2 package

Needs WorldGuard 7 (WorldEdit) on the server. No ProtocolLib or PacketEvents.

## Status (2026-11-29)

On production: 1.0.1 since the 2026-11-24 restart (a profile that day showed it at 0.05 ms per tick, down from 0.26). Bot-tested on a throwaway Purpur 26.3 server with WorldGuard 7.0.20,
WorldGuardExtraFlags 4.2.4, Multiverse-Core and -Inventories, and LuckPerms: strip and restore in an arena and in a
world-wide parkour region, other enchantments kept, world inventories untouched, bypass works. The action-bar message
isn't verifiable with a scripted client.
