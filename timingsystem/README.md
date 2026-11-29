# TimingSystem 3.5-voqii.13

Our patches for [FrostHexABG/TimingSystem](https://github.com/FrostHexABG/TimingSystem) (MPL-2.0), the `/tt`
boat-racing plugin. They apply on top of upstream's `3.5` release (commit `132ccf8`). Under the MPL, the
changed files stay MPL-2.0.

## What the patches do

**`0001` Loneliness only while racing (3.5-voqii).** With `loneliness.enabled` (the default), sitting in any boat
anywhere hid every other player and dropped them from the tab list. Now it only applies during a time trial or
a heat; heats keep their own collision modes. Players become visible again whenever a run ends, however it ends.

**`0002` Track stats on `/t times` (3.5-voqii.2).** Hovering a time in `/t times` shows that player's position,
best time and its date, gap to #1, finishes, attempts and time spent on the track, the same numbers the `/tt`
menu shows for your own tracks. Only the time carries the hover, so the name stays free for chat plugins' own
hovers (InteractiveChat profiles).

**`0003` No reset for a stale BoatUtils mode (3.5-voqii.3).** TimingSystem only sends a track's BoatUtils mode when
it spawns your boat (`/tt <track>`, a reset), and forgets it when a run ends early (leaving the boat, a teleport, a
death). Driving onto a start line yourself, or coming from another track, then failed the mode check with "You did not
have the correct BoatUtilsMode active" and reset you to the track spawn, even on vanilla tracks. Now the track's mode
is sent at that moment and the run carries on. Only an OpenBoatUtils too old for the track's mode still ends the run,
where you are, with "You need a later version of boat utils" (resetting just started the same failing run again).

**`0004` No server-wide medal broadcast for closed tracks (3.5-voqii.4).** A closed track (`/te close`) is hidden
from the `/tt` menu and `/tt <track>`, and admins with `/settings override` can still time-trial it, which makes it a
private test track. The medals add-on's "unlocked Emerald/Netherite Cup" broadcast didn't check that and told everyone
anyway; now it only goes out for open tracks. The driver still gets their own medal message.

**`0005` Boat list in `boats.yml`, grid order modes (3.5-voqii.5).** The `/settings` boat menu now comes from
`plugins/TimingSystem/boats.yml` (written on first start with all 18 vanilla boats). A boat is a material plus a name,
lore and custom model data, or a whole saved item. `/settings boatadmin add <id> [lock|<permission>]` saves the item
in your hand (FZMM lore and all), and `remove`, `permission`, `list` and `reload` do the rest (permission
`timingsystem.boat.admin`). A locked boat shows "Locked" in the menu and can't be picked; if a boat becomes locked after
someone picked it, they get the default boat again. The default unlock node is `timingsystem.boat.unlock.<id>`. Picks are
stored in a new table `ts_boat_selection` (created if missing, no schema version bump), and the old `boat`/`chestBoat`
columns stay in sync so an older jar still works. Also adds `grid.mode` in `config.yml`: `FASTEST_FIRST` (default,
unchanged), `FASTEST_LAST` (handicap: the fastest drivers start at the back, drivers with no time at the front) or
`RANDOM`, applied by `/round fillheats`, and `/heat set gridorder <heat> <mode>` for one heat (permission
`timingsystem.heat.set.gridorder`).

**`0006` One-shot `setup-commands.txt` (3.5-voqii.6).** A file at `plugins/TimingSystem/setup-commands.txt` is run as
console commands once, after the server has finished starting, and then renamed to `setup-commands.txt.done-<ms>`. This
exists so a drop-in bundle can include its own permission setup (for example a `lp group ... permission set` line) without
the owner typing anything. Delete the file to skip it.

**`0007` Oak-only default, unlocks by racing, boat name tag (3.5-voqii.7).** Out of the box a player has only the oak
boat and the chest boats are no longer generated (they're kept free for custom-textured boats later). A boat can carry an
`unlock:` requirement of total races, hours spent racing, or both (`mode: any` or `all`). The defaults are birch at 100
races or 1 hour and spruce at 500 races or 5 hours; the other woods are permission-only until thresholds are chosen.
"Races" are time-trial and heat runs on open tracks, finished or abandoned (closed test tracks don't count), and "time" is
the time spent in those runs; both are read from `ts_attempts` and `ts_finishes` when a player joins and then kept up to
date from the attempt/finish events. The player gets a "Boat unlocked:" message when they cross the line, and the menu icon
shows "Unlock: 100 races or 1.0h racing" plus their progress. Staff change a requirement in game with
`/settings boatadmin unlock <id> <races> <hours> [any|all]` (`0 0` removes it). A boat with a custom name also passes that
coloured name on to the spawned boat entity (visible to spectators and other racers; `name-tag: false` in `boats.yml` turns it off).
The lore can't live on the entity (picking a boat up gives back a plain one), so it shows only on the menu icon.

**`0008` Boat types by item name (3.5-voqii.8).** `/settings boatadmin add` refused pale oak boats ("Hold a boat or raft
item") because the list of woods was written out by hand and stopped before pale oak. The wood is now read from the item's
material name everywhere (menu, spawning, the default boat), so pale oak, poplar and any later wood work without a code change.

**`0009` Auto-start for `/race create` (3.5-voqii.9).** `race.autoStart` in `config.yml` (`"60s"`, `"2m"`; `0` = off, the
default) starts a created race by itself after that long, with clickable reminders at 30 and 10 seconds. If fewer than
`race.autoStartMinDrivers` (1) have joined by then, the race is cancelled and its event deleted. `/race start` still starts
it early and cancels the timer. Only `/race create` races use it, not the quick-race API or `/event` heats.

**`0010` Quick race timeouts (3.5-voqii.10).** A `/race create` race can no longer hold the race slot until staff run
`/race end`. `race.maxDuration` (10m): a running race is ended like `/race end` after this long (finished drivers keep their
result, the rest are ranked by how far they got; 60 s warning). `race.finishGrace` (2m): once the first driver finishes, the
others get this long. `race.maxWait` (10m): a created race that never starts is cancelled (never earlier than autoStart + 60 s).
`0` turns each one off. The timers belong to the current quick-race heat and stop on `/race end`, a new create, a normal
finish and plugin disable. QuickRaceAPI races get the same watchdog; `/event` heats are not affected. The defaults apply
even when `config.yml` has no `race:` section (Bukkit doesn't write new keys into an existing file), so add the section by
hand to change them.

**`0011` Finish-grace message goes server-wide (3.5-voqii.11).** "X finished first on <track>! The other drivers have 2m..."
went only to the drivers still running, so the winner and anyone watching never saw it. Now everyone does.

**`0012` Menus no longer block inventory drags (3.5-voqii.12).** After opening any TimingSystem menu once (`/settings`,
`/track`, `/tt`), dragging a stack across slots stopped working in every inventory until a restart: the menu listener
cancelled all drags while it believed a menu was open, and it never noticed the menu closing. Now it only acts while its
menu really is the open top inventory, and only blocks drags into that menu.

**`0013` Attempts and time spent survive a restart (3.5-voqii.13).** Upstream 3.5 bug: after a restart, a player's first
unfinished run on a track created a cached attempt count of 1, so their stored history was never loaded, and
"Attempts" and "Time spent" (in `/tt`, `/t times`, the boat unlocks and TimingPlaceholders) only counted runs since the
restart. The history is now loaded before the new attempt is added. The database itself was never wrong.

## Build

    git clone https://github.com/FrostHexABG/TimingSystem.git && cd TimingSystem
    git checkout 132ccf8
    git am /path/to/softslayer-plugins/timingsystem/patches/*.patch
    docker run --rm -u $(id -u):$(id -g) -v "$PWD":/w -w /w maven:3.9-eclipse-temurin-21 \
      mvn -q -B -Dmaven.repo.local=/w/.m2 -DskipTests package

Use JDK 21: Lombok fails on 25. If JitPack can't build the `java-mojang-api` dependency, install a stand-in jar
into the local Maven repo made from the `org/shanerx/mojang` (and its unirest, Apache HTTP/commons, org.json,
json-simple) classes bundled in the official 3.5 jar. The resulting jar has the same class list as the official
one plus `TimeTrialController$1`.

## Status (2026-11-29)

Both tested with scripted bots on a throwaway 26.3 server: outside a time trial other players stay visible in a
boat, during one they're hidden, and after it they're back; the `/t times` hovers show the right numbers.
`0003` was tested the same way: on 3.5-voqii.2 a stale mode reset the run in all four cases (vanilla track, BA track
without the mod, coming from a Rally track, outdated mod); on 3.5-voqii.3 the first three keep going with the right mode
and the outdated mod gets the "later version" message.
`0004` was tested on old and new jars with a normal player listening: on 3.5-voqii.3 a cup on a closed track was
announced to them, on 3.5-voqii.4 they hear nothing, and open tracks still announce.

`0005` to `0007` were tested on a throwaway 26.3 server with scripted bots: 15 checks on `boats.yml` (generation, lore'd
items, lock enforcement, fallback when a pick becomes locked, restart persistence, grid modes) and 20 on unlocks (counting
races and time from the database, the unlock message, `all` versus `any`, closed tracks not counting, normal players
locked out of `boatadmin`). The boat name tag was checked in the entity data only, not on a real client. Grid order isn't
applied to quick races or a manual `/heat add`, and event heats don't count towards a boat unlock.

`0008` to `0013` were each tested with scripted bots on a throwaway 26.3 server, old jar against new: pale oak boats
(7 checks, 3.5-voqii.7 fails them), auto-start (12), quick race timeouts (28, driving simulated by a helper plugin, not real
boats), drags after closing a menu (3.5-voqii.11 fails, .12 passes) and attempts after a restart (checked against a copy
of production's TimingSystem database: .12 showed 3 attempts, .13 the stored 1011).

Medals and run counts also feed [`player-titles/`](../player-titles) through [`timing-placeholders/`](../timing-placeholders).

Production runs 3.5-voqii.12 (seen in its plugin list on 2026-11-23). 3.5-voqii.13 is built and tested, not deployed: it is a jar-only swap.
