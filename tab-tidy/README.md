# TabTidy 1.2.1

Hides commands a player can't use from their command list, so tab-complete and the client's red/white command
highlighting only show what they can actually run. Ours, no upstream. Hiding never blocks anything: a hidden command still
runs if typed and the player has the permission; the owning plugin still decides.

Paper already hides commands that declare a permission. TabTidy covers the rest (`PlayerCommandSendEvent`):

- **EssentialsX** (and Spawn/Chat): Essentials refuses a command unless the player has `essentials.<command>` (`/r` uses
  `essentials.msg`), so the same node is checked and a command is hidden exactly when Essentials would refuse it.
  BlueSlimeCore the same way with `blue.slime.core.command.<command>`.
- **`rules.yml`** (`plugins/TabTidy/rules.yml`, written on first start and never overwritten by a new jar): `rules:` maps a
  label to a list of permissions, and the label is shown only if the player has at least one. The shipped table was built
  on a copy of production by running every visible command as a default player and recording, with `/lp verbose`, the
  node the plugin checked before refusing. `show:` is never hidden, `hide:` always is (except for `tabtidy.bypass`).
- Namespaced duplicates (`plugin:command`) are hidden too. Labels another plugin has claimed are left alone.

`/tabtidy reload` (`tabtidy.reload`, op) re-reads `rules.yml`, no restart. `tabtidy.bypass` (default false) sees everything.
To find the node for a new command: `/lp verbose on`, have someone run it, `/lp verbose off`, add a rule.

1.2.1 fixes a slow tick: 1.2.0 checked "claimed by another plugin" against every command for every command (quadratic),
which a production profile caught as most of the time spent in slow ticks. It now uses an index; the resulting list is identical.

## Build

    LIBS=/path/to/server/libraries ./build.sh

Compiles in an `eclipse-temurin:25-jdk` container against a Paper/Purpur 26.3 `libraries/` folder (no plugin jars needed).
Output: `dist/TabTidy-1.2.1.jar`.

## Status (2026-11-29)

1.2.1 is on production (went live with the 2026-11-24 restart). Tested on a copy of production's plugins and permissions:
a default player went from 1096 visible commands to 446, all of them runnable, and staff ranks keep theirs.
