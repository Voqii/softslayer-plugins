# ChatClock 1.0.0

Hover a chat line to see when it was sent, in your own timezone. Ours, no upstream.

- Everyone sees UTC until they pick a zone. `/clock` lists clickable presets (40 named zones, e.g. `saskatchewan` =
  America/Regina); it also takes raw timezone ids (`Europe/Berlin`) and fixed offsets (`-6`, `+5:30`, which warn that they
  don't follow daylight saving). `/clock 12h` / `/clock 24h` switch the format, `/clock utc` resets. Stored in the player's
  persistent data, no database.
- How: `AsyncChatEvent` at MONITOR wraps whatever renderer is already there (EssentialsChat's) per viewer and puts the hover
  on the whole line. Parts with their own hover (InteractiveChat player names, `[item]`) keep theirs.
- Not covered: `/msg`, lines relayed from Discord, and broadcasts (none of them are chat events).
- `config.yml`: the two time formats, which one new players get, and the hover lines (`{time}`, `{zone}`).

## Build

    docker run --rm -u $(id -u):$(id -g) -v "$PWD":/w -w /w maven:3.9-eclipse-temurin-25 mvn -q -B -Dmaven.repo.local=/w/.m2 package

Jar: `target/ChatClock-1.0.0.jar`. `test/boot.sh` starts a throwaway Purpur 26.3 container from a `test/server/` folder you
fill yourself (InteractiveChat, EssentialsX + Chat, ProtocolLib) and runs the bot test `t.js`.

## Status (2026-11-29)

On production (1.0.0, seen 2026-11-23). Bot-tested with InteractiveChat 2026.1.3.0 and EssentialsX/Chat 2.22.1 using
production's Essentials config.
