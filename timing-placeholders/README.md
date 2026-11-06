# TimingPlaceholders

PlaceholderAPI placeholders for everything [TimingSystem](https://github.com/FrostHexABG/TimingSystem) tracks (built against 3.5): time-trial leaderboards, every finish and checkpoint split, attempts and time played, medals, track info, player settings and teams, race history (events/heats/laps), and live run/race state. Identifier: `%tsx_...%`.

TimingSystem's own expansion only has `tracks_total` and `tracks_total_open`.

Everything is read from TimingSystem's memory (it keeps every finish, event, heat and lap loaded), except a player's attempts/time played across *all* tracks, which is one database query per player, run off the main thread and refreshed every minute. Leaderboards are cached for 10 s and cleared immediately when someone finishes or a heat ends.

Requires TimingSystem and PlaceholderAPI. No commands needed for normal use.

## Arguments

Two ways to write them; use whichever your other plugin accepts.

| Form | Example |
|---|---|
| colon | `%tsx_player_pb:arctic_crater%`, `%tsx_top_name:arctic_crater:3%` |
| colon + another player | `%tsx_player_pb:arctic_crater:Steve%`, `%tsx_player_records:Steve%` |
| underscore (no colons, e.g. for ajLeaderboards board names) | `%tsx_player_pb_arctic_crater%`, `%tsx_top_name_3_arctic_crater%`, `%tsx_player_records_Steve%` |

- `<track>` is the track's `/tt` name (case doesn't matter).
- `<n>` is a leaderboard position, 1 = fastest.
- Player placeholders are about the player viewing them, unless you add a player name (or UUID) at the end.
- Every time has variants: `_raw` = milliseconds, `_seconds` = seconds with 3 decimals (`83.456`). Gaps and time played have `_raw`. Dates have `_raw` (Unix seconds); the format is set in config.yml.
- Nothing to show (no time, unknown track or player, position not reached) gives `-` (config `none`).
- Closed tracks (`/te close`, admin test tracks) are left out of player and server totals (records, podiums, finishes, ...) unless `include-closed-tracks: true`. Placeholders for one named track always work.

## ajLeaderboards

ajLeaderboards ranks players by a placeholder's value for each player. Example, the slowest-time-on-a-track gag board:

    /ajlb add tsx_player_slowest_seconds_arctic_crater

Then `%ajlb_lb_tsx_player_slowest_seconds_arctic_crater_1_alltime_name%` / `..._value%` show the player with the slowest finish. ajLeaderboards puts the highest value on top, which is what you want for "slowest". For a fastest-first board, list it under `reverse-sort` in ajLeaderboards' config.

ajLeaderboards only records a player's value while they're online after the board is added, so players who haven't logged in since won't appear yet. For a single "slowest ever" line that covers everyone, use `%tsx_slowest_name:<track>%` / `%tsx_slowest_time:<track>%` directly instead.

## Commands

| Command | Permission | |
|---|---|---|
| `/tsx test <placeholder> [player]` | `timingplaceholders.admin` (op) | show what a placeholder gives, e.g. `/tsx test player_pb:arctic_crater` |
| `/tsx list [group]` | same | list the placeholders in game |
| `/tsx reload` | same | reload config.yml and clear caches |

## All placeholders

### Server

| Placeholder | What it shows |
|---|---|
| `%tsx_server_tracks%` | number of tracks |
| `%tsx_server_tracks_open%` | number of open tracks |
| `%tsx_server_tracks_boat%` | open boat tracks |
| `%tsx_server_tracks_elytra%` | open elytra tracks |
| `%tsx_server_tracks_parkour%` | open parkour tracks |
| `%tsx_server_finishes%` | time-trial finishes on all tracks |
| `%tsx_server_attempts%` | unfinished time-trial runs on all tracks |
| `%tsx_server_runs%` | finishes + unfinished runs |
| `%tsx_server_racers%` | players with at least one finish |
| `%tsx_server_players%` | players TimingSystem knows |
| `%tsx_server_time_spent%` (+ `_raw`) | total time-trial time played on all tracks |
| `%tsx_server_events%` | events |
| `%tsx_server_events_running%` | events running now |
| `%tsx_server_heats_running%` | heats racing now |
| `%tsx_server_teams%` | teams |

### Track info

| Placeholder | What it shows |
|---|---|
| `%tsx_track_name:<track>%` | display name |
| `%tsx_track_command_name:<track>%` | name used in /tt |
| `%tsx_track_id:<track>%` | TimingSystem id |
| `%tsx_track_type:<track>%` | Boat / Elytra / Parkour |
| `%tsx_track_open:<track>%` | open (yes/no) |
| `%tsx_track_timetrial:<track>%` | time trials enabled (yes/no) |
| `%tsx_track_weight:<track>%` | menu sort weight |
| `%tsx_track_owner:<track>%` | owner |
| `%tsx_track_contributors:<track>%` | contributors, comma-separated |
| `%tsx_track_created:<track>%` (+ `_raw`) | date created |
| `%tsx_track_updated:<track>%` (+ `_raw`) | date last changed |
| `%tsx_track_checkpoints:<track>%` | number of checkpoints |
| `%tsx_track_tags:<track>%` | tags, comma-separated |
| `%tsx_track_options:<track>%` | track options, comma-separated |
| `%tsx_track_boatutils_mode:<track>%` | BoatUtils mode |
| `%tsx_track_finishes:<track>%` | finishes |
| `%tsx_track_attempts:<track>%` | unfinished runs |
| `%tsx_track_runs:<track>%` | finishes + unfinished runs |
| `%tsx_track_players:<track>%` | players with a time |
| `%tsx_track_finish_rate:<track>%` | % of runs that finished |
| `%tsx_track_time_spent:<track>%` (+ `_raw`) | total time played on the track |
| `%tsx_track_medal_netherite:<track>%` (+ `_raw`, `_seconds`) | time needed for Netherite Cup (medals add-on) |
| `%tsx_track_medal_emerald:<track>%` (+ `_raw`, `_seconds`) | time needed for Emerald Cup (medals add-on) |
| `%tsx_track_medal_diamond:<track>%` (+ `_raw`, `_seconds`) | time needed for Diamond Medal (medals add-on) |
| `%tsx_track_medal_gold:<track>%` (+ `_raw`, `_seconds`) | time needed for Gold Medal (medals add-on) |
| `%tsx_track_medal_silver:<track>%` (+ `_raw`, `_seconds`) | time needed for Silver Medal (medals add-on) |
| `%tsx_track_medal_copper:<track>%` (+ `_raw`, `_seconds`) | time needed for Copper Medal (medals add-on) |

### Track leaderboard

| Placeholder | What it shows |
|---|---|
| `%tsx_record_name:<track>%` | record holder |
| `%tsx_record_time:<track>%` (+ `_raw`, `_seconds`) | record time |
| `%tsx_record_date:<track>%` (+ `_raw`) | date the record was set |
| `%tsx_top_name:<track>:<n>%` | name at position *n* |
| `%tsx_top_time:<track>:<n>%` (+ `_raw`, `_seconds`) | time at position *n* |
| `%tsx_top_date:<track>:<n>%` (+ `_raw`) | date of the time at position *n* |
| `%tsx_top_gap:<track>:<n>%` (+ `_raw`) | gap from position *n* to the record |
| `%tsx_last_name:<track>%` | last place on the leaderboard (slowest personal best) |
| `%tsx_last_time:<track>%` (+ `_raw`, `_seconds`) | last place's time |
| `%tsx_slowest_name:<track>%` | who set the slowest finish ever |
| `%tsx_slowest_time:<track>%` (+ `_raw`, `_seconds`) | slowest finish ever |
| `%tsx_slowest_date:<track>%` (+ `_raw`) | date of the slowest finish |
| `%tsx_latest_name:<track>%` | who finished most recently |
| `%tsx_latest_time:<track>%` (+ `_raw`, `_seconds`) | most recent finish time |
| `%tsx_latest_date:<track>%` (+ `_raw`) | date of the most recent finish |
| `%tsx_average_time:<track>%` (+ `_raw`, `_seconds`) | average of all finishes |
| `%tsx_average_pb:<track>%` (+ `_raw`, `_seconds`) | average personal best |
| `%tsx_median_pb:<track>%` (+ `_raw`, `_seconds`) | median personal best |

### Player on a track

| Placeholder | What it shows |
|---|---|
| `%tsx_player_pb:<track>%` (+ `_raw`, `_seconds`) | personal best |
| `%tsx_player_pb_date:<track>%` (+ `_raw`) | date of the personal best |
| `%tsx_player_position:<track>%` | leaderboard position |
| `%tsx_player_medal:<track>%` | medal/cup name for the personal best (medals add-on) |
| `%tsx_player_medal_tier:<track>%` | medal as a number: 6 netherite ... 1 copper, 0 none |
| `%tsx_player_gap_record:<track>%` (+ `_raw`) | personal best minus the record |
| `%tsx_player_gap_next:<track>%` (+ `_raw`) | gap to the player one place ahead |
| `%tsx_player_next_name:<track>%` | the player one place ahead |
| `%tsx_player_slowest:<track>%` (+ `_raw`, `_seconds`) | slowest finish |
| `%tsx_player_average:<track>%` (+ `_raw`, `_seconds`) | average finish |
| `%tsx_player_latest:<track>%` (+ `_raw`, `_seconds`) | most recent finish |
| `%tsx_player_latest_date:<track>%` (+ `_raw`) | date of the most recent finish |
| `%tsx_player_first_date:<track>%` (+ `_raw`) | date of the first finish |
| `%tsx_player_finishes:<track>%` | finishes |
| `%tsx_player_attempts:<track>%` | unfinished runs |
| `%tsx_player_runs:<track>%` | finishes + unfinished runs |
| `%tsx_player_finish_rate:<track>%` | % of runs that finished |
| `%tsx_player_time_spent:<track>%` (+ `_raw`) | time played on the track |
| `%tsx_player_split:<track>:<n>%` (+ `_raw`) | personal best's time at checkpoint *n* |
| `%tsx_player_race_best_lap:<track>%` (+ `_raw`, `_seconds`) | best lap in races (events/heats) on the track |

### Player totals

| Placeholder | What it shows |
|---|---|
| `%tsx_player_name%` | name |
| `%tsx_player_total_finishes%` | finishes on all tracks |
| `%tsx_player_total_attempts%` | unfinished runs on all tracks (refreshed from the DB) |
| `%tsx_player_total_runs%` | finishes + unfinished runs |
| `%tsx_player_total_time_spent%` (+ `_raw`) | time played on all tracks |
| `%tsx_player_tracks_finished%` | tracks with a time |
| `%tsx_player_tracks_unfinished%` | open tracks without a time |
| `%tsx_player_records%` | track records held (#1) |
| `%tsx_player_podiums%` | top-3 positions |
| `%tsx_player_top10%` | top-10 positions |
| `%tsx_player_best_position%` | best position on any track |
| `%tsx_player_average_position%` | average leaderboard position |
| `%tsx_player_medals_netherite%` | tracks with Netherite Cup (medals add-on) |
| `%tsx_player_medals_emerald%` | tracks with Emerald Cup (medals add-on) |
| `%tsx_player_medals_diamond%` | tracks with Diamond Medal (medals add-on) |
| `%tsx_player_medals_gold%` | tracks with Gold Medal (medals add-on) |
| `%tsx_player_medals_silver%` | tracks with Silver Medal (medals add-on) |
| `%tsx_player_medals_copper%` | tracks with Copper Medal (medals add-on) |
| `%tsx_player_medals_total%` | tracks with any medal/cup |

### Player settings

| Placeholder | What it shows |
|---|---|
| `%tsx_player_boat%` | boat wood type |
| `%tsx_player_chest_boat%` | uses a chest boat |
| `%tsx_player_color%` | chosen colour (hex) |
| `%tsx_player_short_name%` | short name |
| `%tsx_player_sound%` | sounds on |
| `%tsx_player_verbose%` | verbose messages on |
| `%tsx_player_timetrial_enabled%` | time trials on |
| `%tsx_player_compact_scoreboard%` | compact scoreboard on |
| `%tsx_player_boatutils%` | has the BoatUtils mod (online players) |

### Player teams

| Placeholder | What it shows |
|---|---|
| `%tsx_player_team%` | first team |
| `%tsx_player_teams%` | all teams, comma-separated |
| `%tsx_player_teams_count%` | number of teams |

### Player races

| Placeholder | What it shows |
|---|---|
| `%tsx_player_race_events%` | events raced in |
| `%tsx_player_race_heats%` | finished heats driven |
| `%tsx_player_race_finals%` | finished final-round heats |
| `%tsx_player_race_wins%` | final heats won |
| `%tsx_player_race_podiums%` | final heats in the top 3 |
| `%tsx_player_race_poles%` | qualifying heats won |
| `%tsx_player_race_fastest_laps%` | heats with the fastest lap |
| `%tsx_player_race_laps%` | race laps completed |
| `%tsx_player_race_dqs%` | disqualifications |
| `%tsx_player_race_win_rate%` | % of final heats won |

### Live time trial

| Placeholder | What it shows |
|---|---|
| `%tsx_live_in_run%` | in a time-trial run right now |
| `%tsx_live_track%` | track of the current run |
| `%tsx_live_time%` (+ `_raw`, `_seconds`) | current run's time so far |
| `%tsx_live_checkpoint%` | checkpoints passed in the current run |
| `%tsx_live_checkpoints%` | checkpoints on the current track |
| `%tsx_live_pb%` (+ `_raw`, `_seconds`) | personal best on the current track |
| `%tsx_live_session_track%` | track of the current /tt session (stays after a run) |
| `%tsx_live_session_finishes%` | finishes this session |
| `%tsx_live_session_attempts%` | unfinished runs this session |
| `%tsx_live_session_best%` (+ `_raw`, `_seconds`) | best finish this session |
| `%tsx_live_last_track%` | last track time-trialled |

### Live race

| Placeholder | What it shows |
|---|---|
| `%tsx_race_in_heat%` | driving in a running heat |
| `%tsx_race_event%` | event name |
| `%tsx_race_round%` | round name |
| `%tsx_race_heat%` | heat name |
| `%tsx_race_track%` | heat's track |
| `%tsx_race_state%` | driver state (running, finished, ...) |
| `%tsx_race_position%` | current position |
| `%tsx_race_start_position%` | grid position |
| `%tsx_race_drivers%` | drivers in the heat |
| `%tsx_race_lap%` | current lap |
| `%tsx_race_total_laps%` | laps in the heat |
| `%tsx_race_pits%` | pit stops made |
| `%tsx_race_total_pits%` | pit stops required |
| `%tsx_race_best_lap%` (+ `_raw`, `_seconds`) | best lap this heat |
| `%tsx_race_last_lap%` (+ `_raw`, `_seconds`) | last completed lap |
| `%tsx_race_lap_time%` (+ `_raw`, `_seconds`) | current lap's time so far |


## Notes

- Live-race placeholders (`race_*`) were not tested against a real running heat; everything else was tested on a throwaway server with seeded data against hand-worked values, and the live time-trial ones with a simulated run.
- TimingSystem's data isn't thread-safe. Plugins that ask for placeholders off the main thread (TAB can) may very rarely get `-` for one refresh.

## Build

    docker run --rm -v $PWD:/src -v m2cache:/root/.m2 -w /src maven:3.9-eclipse-temurin-25 mvn -q -B package

`lib/TimingSystem-3.5.jar` is the upstream release jar (same as TimingRecords).
