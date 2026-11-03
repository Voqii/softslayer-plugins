# TimingRecords

Companion plugin for [TimingSystem](https://github.com/FrostHexABG/TimingSystem) (built against 3.5). When someone sets a new #1 time-trial time on a track, everyone online gets a chat announcement (and a sound).

- Listens to TimingSystem's public `TimeTrialFinishEvent`; no NMS, no database access.
- Three cases, each with its own message: beating someone else's record, the holder beating their own record, and the first-ever finish on a track (off by default).
- MiniMessage formatting; placeholders `<player>` `<track>` `<time>` `<previous_holder>` `<previous_time>` `<delta>`, inserted unparsed so names can't inject tags.
- `ignored-tracks` list, configurable sound. Closed tracks (`/te close`) never announce unless `announce.closed-tracks: true`.

Time trials only; event heats aren't covered.

## Commands

| Command | Permission | |
|---|---|---|
| `/timingrecords reload` | `timingrecords.admin` (op) | reload config.yml |
| `/timingrecords test` | `timingrecords.admin` | preview the record messages (only to you) |

Alias `/trecords`.

## Build

    docker run --rm -v $PWD:/src -v m2cache:/root/.m2 -w /src maven:3.9-eclipse-temurin-25 mvn -q -B package

`lib/TimingSystem-3.5.jar` is the upstream release jar (same file as TimingGhost's).
