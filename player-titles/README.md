# PlayerTitles 1.2.2

WoW-style titles. Players collect titles and pick one to wear in `/titles`; the one they wear shows in the
[InteractiveChat](https://www.spigotmc.org/resources/interactivechat.90025/) hover on their name in chat as
`Title: Parkour Grandmaster`. Ours, no upstream. No titles are built in: staff create them in game as they come up.

## For players

- `/titles` opens the menu (54 slots, paginated). Click a title you own to wear it, click it again or the barrier to take
  it off. Greyed-out titles are ones you haven't earned yet; they show how to get them and, for automatic ones,
  `Progress: 3 / 10`. Secret (hidden) titles only appear once you own them.
- `/titles equip <id>`, `/titles clear`, `/titles list`. A player's first title is equipped automatically.
- `/titles show` (alias `flex`) announces your equipped title in chat, with a hover saying how it's earned
  (`show-cooldown-seconds`, 30; admins are exempt). In the menu, titles you don't own keep their colours with a bold red LOCKED.
- `/titles hide [on|off]` turns other players' above-head titles on or off for you (only when `nametag.enabled` is on).

## For staff (`playertitles.admin`, op by default)

    /titles create <id> <display text>      /titles create parkour_gm &6Parkour Grandmaster
    /titles describe <id> <how to earn it>
    /titles unique <id> true                one of a kind: giving it moves it from the old holder to the new one
    /titles hidden <id> true                secret until someone owns it
    /titles display <id> <text>             /titles delete <id>           /titles all        /titles who <id>
    /titles give <player> <id>              /titles revoke <player> <id>  /titles reload

Colours are `&` codes and `&#rrggbb`. Titles live in `plugins/PlayerTitles/titles.yml` (edit and `/titles reload`);
who owns and wears what is in `plugins/PlayerTitles/titles.db` (SQLite, read into memory at start). Giving a title to an
offline player works if they have joined before. Anything that can run a console command can hand one out, so
CustomFishing, parkour, BetonQuest or TimingSystem rewards just run `titles give %player% <id>`.

### Automatic titles (earn rules)

A title can be earned by any PlaceholderAPI number. When a player's number reaches the value they get the title
(checked shortly after they join and then every `check-interval-seconds`), with a "Title unlocked" message.

    /titles earn <id> <%placeholder%> <at-least>      /titles earn <id> off      /titles check <online player>

    /titles create netherite_ace &8Netherite Ace
    /titles earn netherite_ace %tsx_player_medals_netherite% 10        (needs TimingPlaceholders and the TimingSystem medals add-on)
    /titles earn veteran %tsx_player_total_runs% 500
    /titles earn swordmaster %mcmmo_level_swords% 500                  (any plugin with a PlaceholderAPI expansion)

Unique titles ignore earn rules.

## Setup

Needs PlaceholderAPI and InteractiveChat (both soft dependencies; without PlaceholderAPI the placeholders and earn rules
are off). Add one line to the player-name hover in `plugins/InteractiveChat/config.yml`, under
`PlayerNameInteraction` > `Hover` > `Text`, then `/interactivechat reload`:

    - '&eTitle: &f%titles_title%'

IC attaches that hover only to player names inside chat text it rewrites, so it works for a name written in a message
(`hey Steve`) and for the sender's own name when IC renders it. Placeholders: `%titles_title%` (coloured, `None` text when
empty, set by `none-text` in `config.yml`), `%titles_title_plain%`, `%titles_id%`, `%titles_has_title%`, `%titles_count%`,
`%titles_total%`, `%titles_title_or_empty%` (empty instead of the `None` text, for TAB suffixes and the like). A one-shot `plugins/PlayerTitles/setup-commands.txt` is run once after startup, then renamed
`.done-<ms>`, for bundles that need a permission line (for example granting `playertitles.admin` to a group).

### Title above the head (1.2.x, off by default)

`nametag.enabled: true` puts a second line with the player's title above their name (a text display riding the player).
The wearer never sees their own, and it's hidden while they're vanished, invisible or in spectator. Other players see it
only if they turn it on with `/titles hide`; `nametag.default-visible` is the starting choice for everyone who never used it.
`height` (0.85 blocks above the head), `scale` and `view-range` tune it. The height wasn't checked on a real client.

## Build

    docker run --rm -u $(id -u):$(id -g) -v "$PWD":/w -w /w maven:3.9-eclipse-temurin-25 mvn -q -B -Dmaven.repo.local=/w/.m2 package

The jar is `target/PlayerTitles-1.2.2.jar`. The Paper API needs a JDK 25 compiler; the bytecode targets Java 21.

## Status (2026-11-29)

`test/t.js` (30 checks: create/give/equip, menu clicks, unique transfer, offline give, restart persistence, delete) and
`test/ic.js` (the IC hover shows the title) pass on a throwaway Purpur 26.3 server with scripted bots; `test/boot.sh` starts
that server; `test/show.js` (15 checks) covers `/titles show`, the LOCKED look and the above-head line. The earn rules were tested end to end against real TimingSystem medals. IC 2026.1.3.0 with PacketEvents works
on 26.3; 2026.1.1.0 with ProtocolLib doesn't (and wants Vault). Not on production (the 2026-11-23 production plugin list
doesn't have it); 1.1.0 was on the staff test server and 1.2.x on a demo server for the team. 1.2.0 to 1.2.2 were built and
tested but had not been committed in the working copy; this folder is that code, the same as the 1.2.2 jar.
If an existing title plugin already covers this, prefer it over maintaining this one.
