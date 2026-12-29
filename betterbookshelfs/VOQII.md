# BetterBookshelfs 1.14.4-voqii.2

Patched build of BetterBookshelfs 1.14.4 by The_Spaceman (JasperBouwman, MIT), based on upstream commit cd25ff7
(Aug 2019, the last one; it matches the jar SoftSlayer ran). Built for Paper/Purpur 26.3, Java 21 bytecode.

## How it works now

| Who | OPEN shelf | VIEW shelf (library) |
|---|---|---|
| everyone with `betterbookshelfs.use` (default: all players) | put books in, take them out | read and copy (view-only screen) |
| `betterbookshelfs.librarian` (default: op) | same, plus sneak + right-click with an empty hand: switch to VIEW | edit it, plus sneak + right-click with an empty hand: switch to OPEN |

- **No keys any more (voqii.2).** Upstream locked shelves to the name of a tripwire hook: anyone who learned the name
  could rename a hook in an anvil and empty the library. The tripwire hook does nothing now. Sneak + right-click while
  holding something stays vanilla (placing a block against the shelf).
- **Copying without the 3-click cycle.** When a librarian closes a VIEW shelf, the copy rules run right away. With
  `settings.auto-copy: true` (default) every written book in a view-only shelf can be copied; rename a book
  `...<uncopy>` to keep it uncopyable (a hidden marker remembers that). `...<copy>` still works and clears the marker.
- **First start:** books that were uncopyable under the old rules get the marker, so nothing changes by itself.
- **Saves a moment after every change** (`settings.save-delay-ticks`, default 40), not only on a clean shutdown. A
  crash no longer rolls shelves back while players keep what they took (dupe). Only changed shelves are serialized
  again (about 1 ms on the main thread with SoftSlayer's 190 shelves, upstream's full save was 450 ms); the file
  is built and written off the main thread, through a temp file, so a full disk can't truncate it.
- **A break another plugin cancelled (WorldGuard) no longer empties the shelf** (MONITOR + ignoreCancelled).
- A shelf locked before anyone opened it no longer throws when opened.
- A shelf in a world that isn't loaded at startup no longer breaks the shutdown save; it's kept in the file.

## Rollback

Same file format as upstream: the old jar reads it. Shelves switched to VIEW by this version get a random lock name
in the file, so under the old jar they stay view-only and nobody has a key for them. Existing lock names stay in the
file untouched (this version ignores them).

## Permissions

    betterbookshelfs.librarian   default: op     edit any shelf, switch OPEN <-> VIEW
    betterbookshelfs.use         default: true   use OPEN shelves

## Settings (config.yml, added on first start)

    settings:
      auto-copy: true          # false = only <copy> books are copyable (upstream behaviour, but without the cycle)
      save-delay-ticks: 40
      log-save-time: false     # true = log the main-thread time of every save
      migrated-nocopy: true    # set by the first start; don't change

## Build

    MC_LIBS=/path/to/purpur-26.3/libraries ./build.sh out/BetterBookshelfs.jar
    # javac in eclipse-temurin:25-jdk (docker) against the server's libraries folder, --release 21
