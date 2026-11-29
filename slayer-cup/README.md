# Slayer Cup

A weekly racing championship built on top of [TimingSystem](https://github.com/FrostHexABG/TimingSystem) time trials.

Every week the server features **3 tracks**. Your best time-trial time of the week on each one scores F1-style
points for you (the **Drivers'** table) and for your guild (the **Constructors'** table). The week closes on
schedule, the results are archived and announced, and 4 weeks make a **season**. Prizes are cosmetic only: titles
and tags, never money or items.

There's nothing new to learn: you just race. SlayerCup reads the finishes TimingSystem already records. It does no
per-tick work and adds no movement listener.

- Plugin `SlayerCup` 1.0.0, Paper/Purpur 26.3 (`api-version: '26.3'`, Java 21 bytecode)
- Hard dependency: **TimingSystem** (built against 3.4.1, also works with 3.5)
- Optional: SimpleClans/SlayerGuilds (guild scoring), PlaceholderAPI, TimingGhost (the "Race the ghost" button),
  ViaVersion (client version detection), Floodgate (Bedrock), LuckPerms (default reward commands)

---

## How scoring works (for players)

**This week's tracks.** Type `/cup` to see them. Each week has 3 featured tracks, picked by staff or by a fair
rotation that always includes at least one easy track.

**Your best time counts.** On each featured track, only your fastest time this week matters. Race as often as you
like: a slower run never hurts you.

**Points per track**, by your position on that track's weekly board:

| Position | P1 | P2 | P3 | P4 | P5 | P6 | P7 | P8 | P9 | P10 | P11 and below |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Points | 25 | 18 | 15 | 12 | 10 | 8 | 6 | 4 | 2 | 1 | 0 |

**Plus 1 point just for finishing**, so P1 is worth 26 and every finisher gets at least 1. Your weekly total is the sum
over the featured tracks.

**Your guild (Constructors').** On each track, your guild scores the points of its **3 best drivers**. Drivers
without a guild still take a position (and push others down) but score only for themselves.

**The transfer window.** From **Saturday 00:00** until the weekly reset, guild changes don't count: your runs count
for the guild you were in when the window closed. A time always stays with the guild you were in when you set it.
New members need to have been in the guild for 24 hours, and need 1 hour of playtime, before their times count for
the guild.

**Ties** are decided by countback: the most wins, then the most P2s, and so on. Then by tracks finished, then by who
got there first.

**Seasons.** A season is 4 weeks. Season points are the sum of your weekly points. The champions get a title or tag.

**Live feedback.** After each run on a Cup track, the action bar shows your position and points. You get a chat
message when someone passes you on a track (`/cup notify off` turns these off), with a button to race the ghost or go
straight to the track.

---

## Install

1. Put `SlayerCup-1.0.0.jar` in `plugins/` next to TimingSystem.
2. Start the server once. This creates `plugins/SlayerCup/config.yml`, `messages.yml` and `cup.db` (SQLite).
3. Edit `tracks:`. The track names are TimingSystem **command names** (as in `/t list`, `/tt <name>`). Mark your
   beginner-friendly tracks `easy: true`. Check `week.timezone` too.
4. `/cup reload`, then `/cup tracks` to check this week's and next week's tracks.

The first cup opens immediately and runs until the next reset. Times already driven this week are picked up
automatically from TimingSystem (the startup "backfill").

Without SimpleClans everything still works, with guild scoring off. Without PlaceholderAPI or TimingGhost, those
features are simply absent. If the TimingSystem API isn't what SlayerCup expects, it logs one SEVERE line naming the
missing members and disables itself.

### Building

There's no host JDK on the build machine. `./build.sh` runs Maven in `maven:3.9-eclipse-temurin-25` (Java 21 release) with the
cache in `~/.m2-slayercup`. The 16 unit-test classes run as part of the build, and any failure fails it.
`./build.sh probe` also builds the test-only `CupProbe` plugin (`test-harness/cupprobe`, never shipped).

| File | sha256 |
|---|---|
| `lib/TimingSystem-3.4.1.jar` | `b7754d410b92039e5ad4a47c7a89ad6b0e2ef7909a75ba7c3a7a93351033f62b` |
| `lib/SimpleClans.jar` (SlayerGuilds build, `2.19.3-SNAPSHOT-aa4de8f-dirty`) | `1b8f16909733eff60662ca090604d5ea276e0715f748e16f05139c532fc46bb7` |

---

## Configuration

`config.yml` is commented. The main sections:

| Section | What it does |
|---|---|
| `week` | `timezone`, `reset-day`/`reset-time` (when a cup week starts), `freeze-day`/`freeze-time` (when the transfer window closes) |
| `season` | `length-weeks` (4), `anchor` (`auto` = the first cup ever, or a `YYYY-MM-DD` on the reset day) |
| `tracks` | `mode: rotate` (seeded rotation from `pool`) or `manual` (the `manual` list); `count`, `require-easy`, `avoid-repeat`, `require-open`, `seed` |
| `scoring` | `points`, `finisher-point`, `guild-top-drivers`, `min-time-ms` (5000: shorter "laps" are glitches), `track-min-time-ms` per track |
| `guilds` | `enabled`, `min-membership-hours` (24), `min-playtime-hours` (1), `require-verified` |
| `excluded-players` | names or uuids that never score (staff test accounts). The `slayercup.exclude` permission does the same |
| `backfill`, `reconcile` | startup timings; `honor-ts-deletions` (off: a time deleted in TimingSystem still counts in the Cup) |
| `announce` | which broadcasts are on, and their cooldowns; closing reminders (60 and 10 min before the close) |
| `passed` | "You were passed" notices: top-N only, cooldown per track, how many are shown on join |
| `ui` | `mode: auto` (dialogs on 1.21.6+ Java, chat for Bedrock and old clients) or `chat` |
| `rewards` | console commands per placement (see below) |
| `discord` | results post to a Discord webhook at each close (off by default) |
| `debug` | `enabled: false`. Turns on the `/cup debug` testing commands |

**When changes apply.** A cup's start, end, freeze, points table, top-N and time floors are frozen when the week
opens. Changing them only affects the next week (`/cup reload` says so). Messages, announcements, cooldowns, rewards
and UI settings apply immediately. `/cup reload` validates first: on any error it changes nothing and lists the bad
keys.

### Rewards

```yaml
rewards:
  weekly:
    drivers:
      1: ["lp user {player} permission settemp slayercup.title.weekly-champion true 7d"]
    constructors:
      scope: drivers      # drivers = guild members whose points counted; members = everyone in the guild at the freeze
      1: ["lp user {player} permission settemp slayercup.title.constructors true 7d"]
  season: ...
```

Placeholders: `{player}`, `{uuid}`, `{position}`, `{points}`, `{guild}`, `{week}`, `{season}`, `{kind}`.
Commands run as the console. With `allow-economy: false` (the default), any command starting with a word from
`economy-blocklist` (eco, pay, give, ...) is refused when the config loads.

**Reward commands must be idempotent.** LuckPerms temp nodes and meta are. Every grant is recorded in `cup_reward_log`
and is never granted twice. But if the server crashes between running a command and recording it, the command runs
again on the next start. The default `slayercup.title.*` nodes do nothing until your chat format or TAB shows them.

### Discord webhook

```yaml
discord:
  enabled: true
  webhook-url: "https://discord.com/api/webhooks/..."
  post-new-week: false
```

At each close the results block is posted with mentions disabled (`allowed_mentions: {parse: []}`). Only names, guild
tags and times are posted. If the post fails it retries once, then logs a single WARN.

---

## Commands and permissions

One command, `/cup`, with aliases `/slayercup` and `/scup`. Tab completion covers everything.

| Command | Permission | What it does |
|---|---|---|
| `/cup` | `slayercup.use` (everyone) | The Cup menu (a dialog on 1.21.6+ Java, a chat summary otherwise) |
| `/cup drivers [page]` | use | Drivers' standings |
| `/cup guilds` | use | Constructors' standings with each guild's counted drivers |
| `/cup track <name\|1-3>` | use | One featured track's weekly board, your gap to the driver above, and what you'd add for your guild |
| `/cup tracks` | use | This week's tracks and next week's preview |
| `/cup season` | use | Season standings (the open week included as provisional) |
| `/cup me [player]` | use | Positions, points and gaps on each track |
| `/cup history [n]` | use | Results from n cups back (default 1) |
| `/cup race <track>` | use | Takes you to a featured track (and with TimingGhost, sets up "race the driver above you") |
| `/cup notify <on\|off>` | use | "You were passed" notices |
| `/cup tracks set <t1> [t2] [t3]` | `slayercup.admin` (op) | Replaces this week's tracks. Times already driven are picked up |
| `/cup tracks next <t1> [t2] [t3]` / `clear-next` | admin | Sets or clears next week's tracks |
| `/cup close [confirm]` | admin | Closes the week now (results and rewards); a new cup runs until the normal reset |
| `/cup season close [confirm]` | admin | Closes the season now |
| `/cup recompute` | admin | Re-reads this week's times from TimingSystem and rebuilds the standings |
| `/cup reload` | admin | Reloads config.yml and messages.yml (validates first) |
| `/cup void <player> [track\|all] [reason]` | admin | Removes a player's results this week; their further runs there are rejected |
| `/cup unvoid <player> [track\|all]` | admin | Restores them (runs set during the void stay rejected) |
| `/cup audit <player> [track]` | admin | The last 15 logged runs with their result (IMPROVED, NOT_BETTER, VOIDED, ...) |
| `/cup rewards retry` | admin | Re-runs pending or failed reward commands |
| `/cup debug ...` | `slayercup.debug` (nobody by default) **and** `debug.enabled: true` | Testing tools: `clock`, `tick`, `inject`, `perf`, `client`, `close-partial`, `state` |

Other permissions: `slayercup.exclude` (default false; never scores, not even for ops) and
`slayercup.announce.receive` (default true; without it you get no Cup broadcasts). The server console and rcon count
as having every SlayerCup permission.

---

## PlaceholderAPI

Identifier `slayercup`, registered when PlaceholderAPI is present. Every value comes from an in-memory snapshot, so
it's safe from any thread (ajLeaderboards) and never touches the database. Missing numbers show `0` and missing text
shows `-`.

| Placeholder | Value |
|---|---|
| `%slayercup_week_points%` (also `_points`) | your Drivers' points this week |
| `%slayercup_week_rank%` (also `_rank`) | your Drivers' position this week |
| `%slayercup_season_points%`, `%slayercup_season_rank%` | your season totals |
| `%slayercup_guild_tag%` | your guild of record (the freeze snapshot while the transfer window is closed) |
| `%slayercup_guild_points%`, `%slayercup_guild_rank%`, `%slayercup_guild_season_points%` | your guild's Constructors' figures |
| `%slayercup_track_<1-3>_name%`, `_leader%`, `_time%`, `_my_time%`, `_my_pos%` | featured track slots |
| `%slayercup_top_driver_<1-10>_name%`, `_points%` | the weekly Drivers' table |
| `%slayercup_top_guild_<1-10>_tag%`, `_points%` | the weekly Constructors' table |
| `%slayercup_season_top_driver_<1-10>_name%`, `_points%` | the season table |
| `%slayercup_closes_in%` | `3d 4h`, `2h 5m`, `4m` |
| `%slayercup_week_label%`, `%slayercup_season%`, `%slayercup_week_in_season%`, `%slayercup_frozen%` | week info |

**ajLeaderboards:** track `%slayercup_week_points%` (it resets naturally each cup) and `%slayercup_season_points%`
with the board type **alltime**. ajLeaderboards' own weekly reset doesn't line up with the Cup reset.

---

## FAQ for staff

**Someone cheated or hit a glitch. How do I remove a time?**
`/cup void <player> <track> <reason>`. It's staff-only, with no public message. Check it first with
`/cup audit <player> <track>`. Deleting the time in TimingSystem does **not** remove it from the Cup: the Cup keeps
its own record, so a TS cleanup can't wipe a week's results by accident. If you do want TS deletions to count, set
`reconcile.honor-ts-deletions: true` and run `/cup recompute`.

**The BoatUtils mode bounce gave someone an impossible time.**
Void it. The global floor (`scoring.min-time-ms`, 5 s) already rejects partial-lap glitches. For a track where
anything under, say, 20 s is impossible, add it to `scoring.track-min-time-ms`.

**A track in the pool was renamed or deleted.**
It's skipped with a WARN. If a week ends up with no tracks, staff get a chat alert and the Cup retries every minute
and on `/cup recompute`. You can also `/cup tracks set ...` right away.

**Can I change this week's tracks?**
`/cup tracks set a b c`. Times already driven on the new tracks this week are added straight away (silently), and
players see "Staff changed this week's tracks". For next week use `/cup tracks next a b c`, and check with
`/cup tracks`.

**The server was down over the reset. What happens?**
On start, the missed week is closed with reason `missed`. The results are broadcast about 20 s later (marked "closed
while the server was offline") and the current week opens. Weeks the server missed entirely have no cup, but the
season still counts calendar weeks.

**It crashed in the middle of a close.**
The close is resumable: on start it logs `Resuming close of week N` and finishes. No result is written twice and no
reward is granted twice (as long as the reward commands are idempotent, see above).

**Someone joined a guild on Saturday to help it win.**
That's the transfer window: from the freeze until the reset, runs count for the guild a player was in at the freeze.
New members also need `min-membership-hours` (24) and `min-playtime-hours` (1) before their times count for any guild.
The top-3-per-track cap limits what alts can add.

**A guild changed its tag.**
The Cup follows the rename for the current week and season. Archived weeks keep the old text.

**A player says they get no "passed" messages.**
They may have run `/cup notify off`. Notices only go to drivers in the top 10 of that track. When someone keeps
passing you, the cooldown (5 min per track) collapses the messages into one. Offline players get theirs on their next
join (at most 3 tracks).

**Will this lag the server?**
SlayerCup has exactly one repeating task (a 1-minute clock check) and no per-tick listeners. A finish on a
non-featured track costs one set lookup. A featured finish costs about 1 ms including the chat and action-bar
packets. All database work runs on one background thread. `/cup debug perf` (debug mode) shows the numbers.

**Bedrock / old clients?**
Bedrock (Floodgate) players and clients older than 1.21.6 (via ViaVersion) get the chat version of every screen.
Bedrock players get the commands to type instead of clickable buttons. `ui.mode: chat` forces chat for everyone.

**Testing a rollover without waiting a week?**
On a test server only: `debug.enabled: true`, then `/cup debug clock +7d` and `/cup debug tick`. The clock offset is
saved, so remember `/cup debug clock reset`. **Never enable debug on production.**

---

## For developers

- `com.voqii.slayercup.core` is pure Java (scoring, tie-breaks, rotation, calendar, season tables, backfill merge),
  and `CorePurityTest` enforces that. Everything else is the Paper/TS/SimpleClans glue.
- `ts/TsBridge` is the only class calling TimingSystem (besides the finish listener). `guild/SimpleClansProvider` and
  `GuildListener` are the only SimpleClans classes, and `hooks/CupExpansion` is the only PlaceholderAPI class. Each is
  loaded only when its plugin is present.
- Storage: `plugins/SlayerCup/cup.db`, SQLite WAL, one connection on a single writer thread (`SlayerCup-DB`).
- Integration harness: `test-harness/` (`cup.sh`, `config.test.yml`, `cupprobe/`, `sink.py`, `tests/`). See
  plan/PLAN.md §10. `DEVIATIONS.md` lists where the build differs from the plan and why.

## Status (2026-11-29)

Built as a pitch for the server and never deployed. 1.0.0: all MVP features plus the Discord results webhook (empty
`discord.webhook-url` = off); 84 unit tests pass in the build. The integration suite in `test-harness/` and an independent
review were started but not finished, so test it on a throwaway server before using it. `plan/PLAN.md` mentioned above is
not in this repo. `lib/` needs a TimingSystem jar and a SlayerGuilds/SimpleClans jar (not in git), see the table above.
