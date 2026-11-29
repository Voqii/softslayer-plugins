# Deviations from plan/PLAN.md

Where the spec and the real APIs (or the spec's own tests) disagreed, the build follows the real source. Each item
says what changed and why.

## API facts that differ from the spec

1. **`TimeTrialFinish.getDate()` returns `long`** in the 3.4.1 jar (spec T3 says it's read as an int column). Only the
   type differs; it's still epoch seconds.
2. **`TagChangeEvent` fires before SimpleClans validates and applies the tag.** In this fork `/clan tag` can be voted
   on, rejected or changed after the event (`TagCommands.java:53-90`, `TagManager.retag`). So the MONITOR handler only
   remembers the clan and its old tag, and one tick later reads `clan.getTag()`/`getColorTag()` back. A rejected tag
   changes nothing. The spec said to rewrite at MONITOR straight from the event.
3. **SimpleClans' plain tag is lower case.** `Clan.getTag()` returns `ojs` for a clan made with `OJS`. The Cup keys
   guilds by that plain tag (audit rows show `ojs`), and shows the coloured tag (`getColorTag()`, `OJS`) to players.
4. **The console doesn't have `default: false` permissions.** Bukkit grants ops (and the console) only `default: op`
   and `true` permissions, so `slayercup.debug` was refused from rcon. The spec assumed "console has every
   permission". The command now treats the server console and rcon as having every SlayerCup permission.
5. **rcon only returns what's sent while the command runs.** `/cup audit`, `/cup history` and `/cup rewards retry`
   read the database. Players get the answer asynchronously as specified. The console and rcon wait up to 3 s for
   the DB thread, otherwise rcon (which the IT suite uses) would get an empty reply. These are rare staff-only reads
   of at most 15 indexed rows, but strictly speaking the main thread waits on the DB here.
6. **`CraftTask.getPeriod()` is read by reflection** for `/cup debug perf` (there's no period getter in the Bukkit
   API). If that fails, the plugin's own clock task is still reported with period 1200.
7. **PlaceholderAPI 2.11.6's transitive dependencies are excluded in the pom.** They don't resolve from the listed
   repos and none are needed to compile an expansion. It's tested against PlaceholderAPI 2.12.3 at runtime.

## Behaviour choices the spec left open (or got slightly wrong)

8. **Week end is built from its own local date:** `end = ZonedDateTime.of(startDate + 7 days, resetTime, zone)`, not
   `start.plusWeeks(1)`. The two only differ when the reset time is in a DST gap (for example 02:30, which becomes
   03:30). Then `plusWeeks` would leave a 1 h gap or overlap between consecutive weeks. Every spec example
   (167 h/169 h weeks, the 03:30 start) is unchanged. `WeekCalendarTest.resetInDstGapMovesForward` checks the tiling.
9. **`forcedFrom(now, current, attempt)` returns `attempt + 1`**, where the argument is the previous cup's attempt.
10. **Backfill "strictly better" means a strictly lower time.** With the spec's `Best.beats` (equal time plus an earlier
    `setAt`), a live row could be replaced by its own TimingSystem copy whenever TS stored the date one second
    earlier than the Cup clock read it. Live offers still use `beats`.
11. **Backfill never re-adds a finish the Cup rejected.** Finish ids logged as `VOIDED`, `BELOW_FLOOR`, `EXCLUDED` or
    `CLOSED` are skipped by backfill. Otherwise a run set during a void would come back through the next recompute
    after `/cup unvoid` (the spec requires "runs during the void stay rejected").
12. **`reconcile.honor-ts-deletions`** (off by default) hides only the affected row: it sets `cup_best.voided = 1` with
    no `cup_void` entry, and logs a `cup_run_log` row with source `RECONCILE` and result `TS_DELETED`. The driver can
    still score with a new run, and that run replaces the hidden row. It runs only on `/cup recompute` and the
    5-minute reconcile pass, never on the startup or fallback pass, so a half-loaded TimingSystem can't trigger mass
    voids. Caveat: TimingSystem collapses two finishes by one player in the same second (T4), so such a collapsed live
    row would also look deleted. That's another reason it's off by default.
13. **Guild display in messages:** guild tags are bracketed (`[OJS]`) in tables, results and row suffixes, and bare in
    sentence broadcasts and the action bar (`OJS overtake NOVA ...`). This matches both kinds of spec examples
    (IT-04 expects `1. [OJS] 42` and `NOVA overtake OJS for 1st`).
14. **Reward placeholders add `{kind}`** (`weekly-drivers`, `weekly-constructors`, `season-drivers`,
    `season-constructors`). The spec's test config uses `{kind}` but §7 didn't list it.
15. **Constructors reward `scope: drivers`:** for a week, it means the guild's counted drivers (those whose points
    counted, the top N per track). For a season, it means every driver whose best was credited to the guild in a
    closed cup of that season, because `cup_result` stores no per-guild driver list. `scope: members` uses the freeze
    snapshot (or the current members when the cup had no snapshot).
16. **A reward row with an invalid `{player}` name** is stored as `FAILED` with `{player}` left unexpanded, so
    `/cup rewards retry` can never run it with an unsafe name.
17. **Rewards left `PENDING` by a crash are re-sent on the next enable** (logged), not only by `/cup rewards retry`.
    The `INSERT OR IGNORE` key still prevents duplicates, and the README says commands must be idempotent.
18. **Season standings shown during a season include the open cup as provisional** (`/cup season`, PAPI
    `season_*`). The archived `cup_season_points` cache only holds closed cups.
19. **`/cup season close confirm`** closes the season from its archived cups (rewards and broadcast). The automatic
    season close at rollover is skipped for a season that is already `CLOSED`, so the season never pays out twice.
20. **The next-week override (`cup_meta.next_tracks`) is cleared when the next cup's tracks are picked**, just before
    the close job is queued, rather than inside step 5's transaction. A crash in that window loses the override,
    nothing worse.
21. **"Freeze snapshot taken late" is logged only when it's at least 2 minutes late.** The clock check runs once a
    minute, so a 1-minute delay is normal (IT-06 expects `Freeze snapshot taken: N members` at 00:01).
22. **Missed-close results are broadcast 20 s after the close completes** (which starts at enable), not 20 s after
    enable. That's effectively the same thing.
23. **Startup backfill trigger:** on a small TimingSystem DB, TS logs `Finish loading finishes` before SlayerCup has
    enabled, so the log handler never sees it, and the fallback timer (`backfill.startup-wait-seconds`) runs the pass.
    This works, but on such servers the startup pass always comes from the fallback.
24. **Live run UI cost:** the scoring part of a live featured finish takes ~0.1-0.2 ms. Measured on the dev machine, the whole
    handler averages about 0.9-1.2 ms (max 3.3 ms over 40 warm finishes, worst case: a new P1, a Drivers' lead change
    and passed notices on every run). Most of that is MiniMessage rendering plus packets to every online player. That
    is above §8's 250 µs aspirational mean for featured finishes, but inside IT-17's LIVE gate (max < 5 ms). IT-17's
    mean and p99 limits apply to INJECT runs, which measured 85 µs mean and 0.3 ms p99. `/cup debug perf` splits out
    attribution and UI time so the tester can see this. A warm-up at enable renders every message once, so the first
    finish of the day doesn't pay parser start-up.
25. **API additions to the core** beyond §9.3: `ScoringEngine.assemble` (re-rank one track, reassemble the tables),
    `WeekBests.markDeleted/isDeleted/renameGuild/voidKeys/size/trackIds`, `Best.withVoided/withGuild`,
    `MergeReport.zero/plus/withElapsed`, `WeekCalendar.startDateContaining`. All are pure, and `CorePurityTest` still
    passes.
26. **CupProbe adds `cp_probe run <track> <player> <ms>`** (identical to `lp_probe run`). LonelyProbe's source refers
    to `LonelinessController`, which only exists in TS 3.5. It loaded fine on 3.4.1 in my sanity boot, because the
    JVM resolves classes lazily, but `cp_probe run` doesn't depend on that.

## Not built in this phase

- **S2 (podium) and S3 (most-improved):** not built. Their config keys are reserved (`podium.enabled: false`,
  `awards.most-improved: false`) and nothing reads them yet.
