package com.voqii.timingplaceholders;

import me.makkuusen.timing.system.ApiUtilities;
import me.makkuusen.timing.system.TimingSystem;
import me.makkuusen.timing.system.api.TimingSystemAPI;
import me.makkuusen.timing.system.event.Event;
import me.makkuusen.timing.system.heat.Heat;
import me.makkuusen.timing.system.heat.Lap;
import me.makkuusen.timing.system.participant.Driver;
import me.makkuusen.timing.system.team.Team;
import me.makkuusen.timing.system.team.TeamManager;
import me.makkuusen.timing.system.timetrial.TimeTrial;
import me.makkuusen.timing.system.timetrial.TimeTrialController;
import me.makkuusen.timing.system.timetrial.TimeTrialFinish;
import me.makkuusen.timing.system.timetrial.TimeTrialSession;
import me.makkuusen.timing.system.tplayer.Settings;
import me.makkuusen.timing.system.tplayer.TPlayer;
import me.makkuusen.timing.system.track.Track;
import me.makkuusen.timing.system.track.medals.Medals;
import me.makkuusen.timing.system.track.medals.TrackMedalsData;
import me.makkuusen.timing.system.track.options.TrackOption;
import me.makkuusen.timing.system.track.tags.TrackTag;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Every %tsx_...% placeholder, and the parser that maps a request onto one.
 *
 * <p>Two ways to pass arguments:
 * <ul>
 *   <li>colon form: {@code %tsx_player_pb:arctic_crater%}, {@code %tsx_top_name:arctic_crater:3%},
 *       {@code %tsx_player_pb:arctic_crater:Steve%} (a trailing extra argument names another player);</li>
 *   <li>underscore form, for tools that dislike colons (e.g. ajLeaderboards board names):
 *       {@code %tsx_player_pb_arctic_crater%}, {@code %tsx_top_name_3_arctic_crater%},
 *       {@code %tsx_player_records_Steve%}.</li>
 * </ul>
 */
final class Registry {

    enum Args { NONE, TRACK, TRACK_N }

    /** Who/what a placeholder is about; arguments already resolved. */
    static final class Ctx {
        Track track;
        int n;
        TPlayer player;     // target player (viewer, or the name passed as argument); may be null
        UUID uuid;          // target uuid; may be null
        OfflinePlayer viewer;
    }

    @FunctionalInterface
    interface Fn {
        Object apply(Ctx c);
    }

    record Def(String key, Args args, boolean needsPlayer, Fn fn, String group, String desc) {}

    final Map<String, Def> defs = new LinkedHashMap<>();
    private final TimingPlaceholders plugin;
    private final Stats stats;

    /** Marker for "nothing to show". */
    static final Object NONE = new Object();

    Registry(TimingPlaceholders plugin, Stats stats) {
        this.plugin = plugin;
        this.stats = stats;
        registerServer();
        registerTrack();
        registerTrackBoard();
        registerPlayerOnTrack();
        registerPlayer();
        registerLive();
        registerRace();
    }

    // ================================================================== parsing

    String resolve(OfflinePlayer viewer, String params) {
        String name;
        List<String> args = new ArrayList<>();
        Def def;
        if (params.indexOf(':') >= 0) {
            String[] parts = params.split(":", -1);
            name = parts[0].toLowerCase(Locale.ROOT);
            def = defs.get(name);
            if (def == null) return null;
            for (int i = 1; i < parts.length; i++) args.add(parts[i]);
        } else {
            String lower = params.toLowerCase(Locale.ROOT);
            def = null;
            for (Def d : defs.values()) {
                if ((lower.equals(d.key) || lower.startsWith(d.key + "_"))
                        && (def == null || d.key.length() > def.key.length())) {
                    def = d;
                }
            }
            if (def == null) return null;
            String rest = params.length() > def.key.length() ? params.substring(def.key.length() + 1) : "";
            if (def.args == Args.TRACK_N) {
                int us = rest.indexOf('_');
                if (us < 0) return none();
                args.add(rest.substring(0, us));
                args.add(rest.substring(us + 1));
            } else if (!rest.isEmpty()) {
                args.add(rest);
            }
            // underscore form: TRACK_N is "<n>_<track>", but colon form is "<track>:<n>"
            if (def.args == Args.TRACK_N) {
                String n = args.get(0);
                args.set(0, args.get(1));
                args.set(1, n);
            }
        }

        Ctx c = new Ctx();
        c.viewer = viewer;
        int i = 0;
        if (def.args != Args.NONE) {
            if (args.size() <= i) return none();
            Optional<Track> t = TimingSystemAPI.getTrack(args.get(i++));
            if (t.isEmpty()) return none();
            c.track = t.get();
        }
        if (def.args == Args.TRACK_N) {
            if (args.size() <= i) return none();
            try {
                c.n = Integer.parseInt(args.get(i++).trim());
            } catch (NumberFormatException e) {
                return none();
            }
            if (c.n < 1) return none();
        }
        if (args.size() > i && !args.get(i).isEmpty()) {
            c.player = stats.playerByName(args.get(i));
            if (c.player == null) return none();
            c.uuid = c.player.getUniqueId();
        } else if (viewer != null) {
            c.uuid = viewer.getUniqueId();
            c.player = TimingSystem.players.get(c.uuid);
        }
        if (def.needsPlayer && c.uuid == null) return none();

        Object out;
        try {
            out = def.fn.apply(c);
        } catch (RuntimeException e) {
            // TimingSystem's maps aren't thread-safe; a placeholder read off-thread can lose a race.
            return none();
        }
        if (out == null || out == NONE) return none();
        if (out instanceof Boolean b) return b ? plugin.yes() : plugin.no();
        return out.toString();
    }

    private String none() {
        return plugin.none();
    }

    // ================================================================== helpers for registering

    private void reg(String key, Args args, boolean player, String group, String desc, Fn fn) {
        defs.put(key, new Def(key, args, player, fn, group, desc));
    }

    @FunctionalInterface
    interface LongFn {
        Long apply(Ctx c);
    }

    /** A race/lap time: "key" = formatted like TimingSystem (1:23.456), "key_raw" = milliseconds. */
    private void time(String key, Args args, boolean player, String group, String desc, LongFn fn) {
        reg(key, args, player, group, desc, c -> {
            Long v = fn.apply(c);
            return v == null || v < 0 ? NONE : ApiUtilities.formatAsTime(v);
        });
        reg(key + "_raw", args, player, group, "(milliseconds)", c -> {
            Long v = fn.apply(c);
            return v == null || v < 0 ? NONE : v;
        });
        // Seconds with 3 decimals: for ajLeaderboards, which sorts/displays plain numbers.
        reg(key + "_seconds", args, player, group, "(seconds, e.g. 83.456)", c -> {
            Long v = fn.apply(c);
            return v == null || v < 0 ? NONE : String.format(Locale.ROOT, "%d.%03d", v / 1000, v % 1000);
        });
    }

    /** A gap: "+1.234" / "_raw" milliseconds. */
    private void gap(String key, Args args, boolean player, String group, String desc, LongFn fn) {
        reg(key, args, player, group, desc, c -> {
            Long v = fn.apply(c);
            return v == null ? NONE : (v < 0 ? "-" : "+") + ApiUtilities.formatAsTime(Math.abs(v));
        });
        reg(key + "_raw", args, player, group, "(milliseconds)", c -> {
            Long v = fn.apply(c);
            return v == null ? NONE : v;
        });
    }

    /** Time played: "3h 12m" / "_raw" milliseconds. */
    private void spent(String key, Args args, boolean player, String group, String desc, LongFn fn) {
        reg(key, args, player, group, desc, c -> {
            Long v = fn.apply(c);
            return v == null ? NONE : ApiUtilities.formatAsTimeSpent(v);
        });
        reg(key + "_raw", args, player, group, "(milliseconds)", c -> {
            Long v = fn.apply(c);
            return v == null ? NONE : v;
        });
    }

    /** A date stored as Unix seconds: "key" = config date-format, "key_raw" = Unix seconds. */
    private void date(String key, Args args, boolean player, String group, String desc, LongFn fn) {
        reg(key, args, player, group, desc, c -> {
            Long v = fn.apply(c);
            return v == null || v <= 0 ? NONE : plugin.formatDate(v);
        });
        reg(key + "_raw", args, player, group, "(Unix seconds)", c -> {
            Long v = fn.apply(c);
            return v == null || v <= 0 ? NONE : v;
        });
    }

    private static String pct(int part, int whole) {
        if (whole <= 0) return null;
        return String.format(Locale.ROOT, "%.1f", part * 100.0 / whole);
    }

    private static Long time(TimeTrialFinish f) {
        return f == null ? null : f.getTime();
    }

    private static Long date(TimeTrialFinish f) {
        return f == null ? null : f.getDate();
    }

    private Stats.Board board(Ctx c) {
        return stats.board(c.track);
    }

    private List<TimeTrialFinish> mine(Ctx c) {
        return c.uuid == null ? null : board(c).byPlayer.get(c.uuid);
    }

    private TimeTrialFinish pb(Ctx c) {
        List<TimeTrialFinish> l = mine(c);
        return l == null ? null : l.getFirst();
    }

    private TimeTrialFinish nth(Ctx c) {
        List<TimeTrialFinish> pbs = board(c).pbs;
        return c.n <= pbs.size() ? pbs.get(c.n - 1) : null;
    }

    private static final String[] MEDAL_KEYS = {"netherite", "emerald", "diamond", "gold", "silver", "copper"};

    private static TrackMedalsData medalData(Track t, String key) {
        var m = t.getTrackMedals();
        return switch (key) {
            case "netherite" -> m.getNetherite();
            case "emerald" -> m.getEmerald();
            case "diamond" -> m.getDiamond();
            case "gold" -> m.getGold();
            case "silver" -> m.getSilver();
            default -> m.getCopper();
        };
    }

    private static Medals medalEnum(String key) {
        return switch (key) {
            case "netherite" -> Medals.NETHERITE_CUP;
            case "emerald" -> Medals.EMERALD_CUP;
            case "diamond" -> Medals.DIAMOND_MEDAL;
            case "gold" -> Medals.GOLD_MEDAL;
            case "silver" -> Medals.SILVER_MEDAL;
            default -> Medals.COPPER_MEDAL;
        };
    }

    // ================================================================== server-wide

    private void registerServer() {
        String g = "Server";
        reg("server_tracks", Args.NONE, false, g, "number of tracks", c -> TimingSystemAPI.getTracks().size());
        reg("server_tracks_open", Args.NONE, false, g, "number of open tracks", c -> TimingSystemAPI.getOpenTracks().size());
        reg("server_tracks_boat", Args.NONE, false, g, "open boat tracks",
                c -> TimingSystemAPI.getOpenTracks().stream().filter(Track::isBoatTrack).count());
        reg("server_tracks_elytra", Args.NONE, false, g, "open elytra tracks",
                c -> TimingSystemAPI.getOpenTracks().stream().filter(Track::isElytraTrack).count());
        reg("server_tracks_parkour", Args.NONE, false, g, "open parkour tracks",
                c -> TimingSystemAPI.getOpenTracks().stream().filter(Track::isParkourTrack).count());
        reg("server_finishes", Args.NONE, false, g, "time-trial finishes on all tracks",
                c -> stats.countedTracks().stream().mapToLong(t -> stats.board(t).countAll).sum());
        reg("server_attempts", Args.NONE, false, g, "unfinished time-trial runs on all tracks",
                c -> stats.countedTracks().stream().mapToLong(t -> t.getTimeTrials().getTotalAttempts()).sum());
        reg("server_runs", Args.NONE, false, g, "finishes + unfinished runs",
                c -> stats.countedTracks().stream().mapToLong(t -> stats.board(t).countAll + t.getTimeTrials().getTotalAttempts()).sum());
        reg("server_racers", Args.NONE, false, g, "players with at least one finish",
                c -> stats.countedTracks().stream().flatMap(t -> stats.board(t).byPlayer.keySet().stream()).distinct().count());
        reg("server_players", Args.NONE, false, g, "players TimingSystem knows", c -> TimingSystem.players.size());
        spent("server_time_spent", Args.NONE, false, g, "total time-trial time played on all tracks",
                c -> stats.countedTracks().stream().mapToLong(Track::getTotalTimeSpent).sum());
        reg("server_events", Args.NONE, false, g, "events", c -> TimingSystemAPI.getEvents().size());
        reg("server_events_running", Args.NONE, false, g, "events running now", c -> TimingSystemAPI.getActiveEvents().size());
        reg("server_heats_running", Args.NONE, false, g, "heats racing now", c -> TimingSystemAPI.getRunningHeats().size());
        reg("server_teams", Args.NONE, false, g, "teams", c -> TeamManager.getAllTeams().size());
    }

    // ================================================================== track info

    private void registerTrack() {
        String g = "Track info";
        reg("track_name", Args.TRACK, false, g, "display name", c -> c.track.getDisplayName());
        reg("track_command_name", Args.TRACK, false, g, "name used in /tt", c -> c.track.getCommandName());
        reg("track_id", Args.TRACK, false, g, "TimingSystem id", c -> c.track.getId());
        reg("track_type", Args.TRACK, false, g, "Boat / Elytra / Parkour", c -> c.track.getTypeAsString());
        reg("track_open", Args.TRACK, false, g, "open (yes/no)", c -> c.track.isOpen());
        reg("track_timetrial", Args.TRACK, false, g, "time trials enabled (yes/no)", c -> c.track.isTimeTrial());
        reg("track_weight", Args.TRACK, false, g, "menu sort weight", c -> c.track.getWeight());
        reg("track_owner", Args.TRACK, false, g, "owner",
                c -> c.track.getOwner() == null ? NONE : c.track.getOwner().getName());
        reg("track_contributors", Args.TRACK, false, g, "contributors, comma-separated", c -> {
            String s = c.track.getContributorsAsString();
            return s == null || s.isBlank() ? NONE : s;
        });
        date("track_created", Args.TRACK, false, g, "date created", c -> c.track.getDateCreated());
        date("track_updated", Args.TRACK, false, g, "date last changed", c -> c.track.getDateChanged());
        reg("track_checkpoints", Args.TRACK, false, g, "number of checkpoints", c -> c.track.getNumberOfCheckpoints());
        reg("track_tags", Args.TRACK, false, g, "tags, comma-separated", c -> {
            String s = c.track.getTrackTags().get().stream().map(TrackTag::getValue).collect(Collectors.joining(", "));
            return s.isEmpty() ? NONE : s;
        });
        reg("track_options", Args.TRACK, false, g, "track options, comma-separated", c -> {
            String s = c.track.getTrackOptions().getTrackOptions().stream()
                    .map(o -> o.name().toLowerCase(Locale.ROOT)).collect(Collectors.joining(", "));
            return s.isEmpty() ? NONE : s;
        });
        reg("track_boatutils_mode", Args.TRACK, false, g, "BoatUtils mode",
                c -> c.track.getBoatUtilsMode() == null ? NONE : c.track.getBoatUtilsMode().name().toLowerCase(Locale.ROOT));
        reg("track_finishes", Args.TRACK, false, g, "finishes", c -> board(c).countAll);
        reg("track_attempts", Args.TRACK, false, g, "unfinished runs", c -> c.track.getTimeTrials().getTotalAttempts());
        reg("track_runs", Args.TRACK, false, g, "finishes + unfinished runs",
                c -> board(c).countAll + c.track.getTimeTrials().getTotalAttempts());
        reg("track_players", Args.TRACK, false, g, "players with a time", c -> board(c).pbs.size());
        reg("track_finish_rate", Args.TRACK, false, g, "% of runs that finished",
                c -> pct(board(c).countAll, board(c).countAll + c.track.getTimeTrials().getTotalAttempts()));
        spent("track_time_spent", Args.TRACK, false, g, "total time played on the track", c -> c.track.getTotalTimeSpent());
        for (String m : MEDAL_KEYS) {
            time("track_medal_" + m, Args.TRACK, false, g, "time needed for " + medalEnum(m).getName() + " (medals add-on)",
                    c -> TimingSystem.configuration.isMedalsAddOnEnabled() && medalData(c.track, m).getTime() > 0
                            ? medalData(c.track, m).getTime() : null);
        }
    }

    // ================================================================== track leaderboard

    private void registerTrackBoard() {
        String g = "Track leaderboard";
        reg("record_name", Args.TRACK, false, g, "record holder", c -> {
            var pbs = board(c).pbs;
            return pbs.isEmpty() ? NONE : Stats.nameOf(pbs.getFirst());
        });
        time("record_time", Args.TRACK, false, g, "record time", c -> {
            var pbs = board(c).pbs;
            return pbs.isEmpty() ? null : pbs.getFirst().getTime();
        });
        date("record_date", Args.TRACK, false, g, "date the record was set", c -> {
            var pbs = board(c).pbs;
            return pbs.isEmpty() ? null : pbs.getFirst().getDate();
        });

        reg("top_name", Args.TRACK_N, false, g, "name at position <n>", c -> Stats.nameOf(nth(c)));
        time("top_time", Args.TRACK_N, false, g, "time at position <n>", c -> time(nth(c)));
        date("top_date", Args.TRACK_N, false, g, "date of the time at position <n>", c -> date(nth(c)));
        gap("top_gap", Args.TRACK_N, false, g, "gap from position <n> to the record", c -> {
            TimeTrialFinish f = nth(c);
            return f == null ? null : f.getTime() - board(c).pbs.getFirst().getTime();
        });

        reg("last_name", Args.TRACK, false, g, "last place on the leaderboard (slowest personal best)", c -> {
            var pbs = board(c).pbs;
            return pbs.isEmpty() ? NONE : Stats.nameOf(pbs.getLast());
        });
        time("last_time", Args.TRACK, false, g, "last place's time", c -> {
            var pbs = board(c).pbs;
            return pbs.isEmpty() ? null : pbs.getLast().getTime();
        });

        reg("slowest_name", Args.TRACK, false, g, "who set the slowest finish ever", c -> Stats.nameOf(board(c).slowest));
        time("slowest_time", Args.TRACK, false, g, "slowest finish ever", c -> time(board(c).slowest));
        date("slowest_date", Args.TRACK, false, g, "date of the slowest finish", c -> date(board(c).slowest));

        reg("latest_name", Args.TRACK, false, g, "who finished most recently", c -> Stats.nameOf(board(c).latest));
        time("latest_time", Args.TRACK, false, g, "most recent finish time", c -> time(board(c).latest));
        date("latest_date", Args.TRACK, false, g, "date of the most recent finish", c -> date(board(c).latest));

        time("average_time", Args.TRACK, false, g, "average of all finishes",
                c -> board(c).countAll == 0 ? null : board(c).sumAll / board(c).countAll);
        time("average_pb", Args.TRACK, false, g, "average personal best",
                c -> board(c).pbs.isEmpty() ? null : Stats.sum(board(c).pbs) / board(c).pbs.size());
        time("median_pb", Args.TRACK, false, g, "median personal best", c -> {
            var pbs = board(c).pbs;
            if (pbs.isEmpty()) return null;
            int m = pbs.size() / 2;
            return pbs.size() % 2 == 1 ? pbs.get(m).getTime() : (pbs.get(m - 1).getTime() + pbs.get(m).getTime()) / 2;
        });
    }

    // ================================================================== a player on a track

    private void registerPlayerOnTrack() {
        String g = "Player on a track";
        time("player_pb", Args.TRACK, true, g, "personal best", c -> time(pb(c)));
        date("player_pb_date", Args.TRACK, true, g, "date of the personal best", c -> date(pb(c)));
        reg("player_position", Args.TRACK, true, g, "leaderboard position", c -> {
            Integer p = board(c).position.get(c.uuid);
            return p == null ? NONE : p;
        });
        reg("player_medal", Args.TRACK, true, g, "medal/cup name for the personal best (medals add-on)", c -> {
            TimeTrialFinish f = pb(c);
            if (f == null || !TimingSystem.configuration.isMedalsAddOnEnabled()) return NONE;
            Medals m = c.track.getTrackMedals().getMedal(f.getTime());
            return m.getNumber() > 0 ? m.getName() : NONE;
        });
        reg("player_medal_tier", Args.TRACK, true, g, "medal as a number: 6 netherite ... 1 copper, 0 none", c -> {
            TimeTrialFinish f = pb(c);
            if (f == null || !TimingSystem.configuration.isMedalsAddOnEnabled()) return 0;
            return Math.max(0, c.track.getTrackMedals().getMedal(f.getTime()).getNumber());
        });
        gap("player_gap_record", Args.TRACK, true, g, "personal best minus the record", c -> {
            TimeTrialFinish f = pb(c);
            return f == null ? null : f.getTime() - board(c).pbs.getFirst().getTime();
        });
        gap("player_gap_next", Args.TRACK, true, g, "gap to the player one place ahead", c -> {
            Integer p = c.uuid == null ? null : board(c).position.get(c.uuid);
            if (p == null || p < 2) return null;
            var pbs = board(c).pbs;
            return pbs.get(p - 1).getTime() - pbs.get(p - 2).getTime();
        });
        reg("player_next_name", Args.TRACK, true, g, "the player one place ahead", c -> {
            Integer p = board(c).position.get(c.uuid);
            if (p == null || p < 2) return NONE;
            return Stats.nameOf(board(c).pbs.get(p - 2));
        });
        time("player_slowest", Args.TRACK, true, g, "slowest finish", c -> {
            List<TimeTrialFinish> l = mine(c);
            return l == null ? null : l.getLast().getTime();
        });
        time("player_average", Args.TRACK, true, g, "average finish", c -> {
            List<TimeTrialFinish> l = mine(c);
            return l == null ? null : Stats.sum(l) / l.size();
        });
        time("player_latest", Args.TRACK, true, g, "most recent finish", c -> {
            List<TimeTrialFinish> l = mine(c);
            if (l == null) return null;
            TimeTrialFinish best = null;
            for (TimeTrialFinish f : l) if (best == null || f.getDate() > best.getDate() || (f.getDate() == best.getDate() && f.getId() > best.getId())) best = f;
            return best.getTime();
        });
        date("player_latest_date", Args.TRACK, true, g, "date of the most recent finish", c -> {
            List<TimeTrialFinish> l = mine(c);
            return l == null ? null : l.stream().mapToLong(TimeTrialFinish::getDate).max().orElse(0);
        });
        date("player_first_date", Args.TRACK, true, g, "date of the first finish", c -> {
            List<TimeTrialFinish> l = mine(c);
            return l == null ? null : l.stream().mapToLong(TimeTrialFinish::getDate).min().orElse(0);
        });
        reg("player_finishes", Args.TRACK, true, g, "finishes", c -> {
            List<TimeTrialFinish> l = mine(c);
            return l == null ? 0 : l.size();
        });
        reg("player_attempts", Args.TRACK, true, g, "unfinished runs",
                c -> c.player == null ? 0 : c.track.getTimeTrials().getPlayerTotalAttempts(c.player));
        reg("player_runs", Args.TRACK, true, g, "finishes + unfinished runs", c -> {
            List<TimeTrialFinish> l = mine(c);
            return (l == null ? 0 : l.size()) + (c.player == null ? 0 : c.track.getTimeTrials().getPlayerTotalAttempts(c.player));
        });
        reg("player_finish_rate", Args.TRACK, true, g, "% of runs that finished", c -> {
            List<TimeTrialFinish> l = mine(c);
            int f = l == null ? 0 : l.size();
            return pct(f, f + (c.player == null ? 0 : c.track.getTimeTrials().getPlayerTotalAttempts(c.player)));
        });
        spent("player_time_spent", Args.TRACK, true, g, "time played on the track",
                c -> c.player == null ? null : c.track.getTimeTrials().getPlayerTotalTimeSpent(c.player));
        defs.put("player_split", new Def("player_split", Args.TRACK_N, true, c -> {
            TimeTrialFinish f = pb(c);
            Long t = f == null ? null : f.getCheckpointTime(c.n);
            return t == null ? NONE : ApiUtilities.formatAsTime(t);
        }, g, "personal best's time at checkpoint <n>"));
        defs.put("player_split_raw", new Def("player_split_raw", Args.TRACK_N, true, c -> {
            TimeTrialFinish f = pb(c);
            Long t = f == null ? null : f.getCheckpointTime(c.n);
            return t == null ? NONE : t;
        }, g, "(milliseconds)"));
        time("player_race_best_lap", Args.TRACK, true, g, "best lap in races (events/heats) on the track", c -> {
            Stats.RaceTotals r = stats.races(c.uuid);
            return r == null ? null : r.bestLapByTrack.get(c.track.getId());
        });
    }

    // ================================================================== a player, all tracks

    private void registerPlayer() {
        String g = "Player totals";
        reg("player_name", Args.NONE, true, g, "name", c -> c.player == null ? NONE : c.player.getName());
        reg("player_total_finishes", Args.NONE, true, g, "finishes on all tracks", c -> stats.totals(c.uuid).finishes);
        reg("player_total_attempts", Args.NONE, true, g, "unfinished runs on all tracks (refreshed from the DB)", c -> {
            Stats.DbTotals d = stats.dbTotals(c.uuid);
            return d == null ? NONE : d.attempts();
        });
        reg("player_total_runs", Args.NONE, true, g, "finishes + unfinished runs", c -> {
            Stats.DbTotals d = stats.dbTotals(c.uuid);
            return d == null ? NONE : d.attempts() + stats.totals(c.uuid).finishes;
        });
        spent("player_total_time_spent", Args.NONE, true, g, "time played on all tracks", c -> {
            Stats.DbTotals d = stats.dbTotals(c.uuid);
            return d == null ? null : d.attemptTime() + stats.totals(c.uuid).finishTime;
        });
        reg("player_tracks_finished", Args.NONE, true, g, "tracks with a time", c -> stats.totals(c.uuid).tracksFinished);
        reg("player_tracks_unfinished", Args.NONE, true, g, "open tracks without a time", c -> {
            int done = 0;
            for (Track t : TimingSystemAPI.getOpenTracks()) if (stats.board(t).byPlayer.containsKey(c.uuid)) done++;
            return TimingSystemAPI.getOpenTracks().size() - done;
        });
        reg("player_records", Args.NONE, true, g, "track records held (#1)", c -> stats.totals(c.uuid).records);
        reg("player_podiums", Args.NONE, true, g, "top-3 positions", c -> stats.totals(c.uuid).podiums);
        reg("player_top10", Args.NONE, true, g, "top-10 positions", c -> stats.totals(c.uuid).top10);
        reg("player_best_position", Args.NONE, true, g, "best position on any track", c -> {
            int b = stats.totals(c.uuid).bestPosition;
            return b == Integer.MAX_VALUE ? NONE : b;
        });
        reg("player_average_position", Args.NONE, true, g, "average leaderboard position", c -> {
            Stats.PlayerTotals t = stats.totals(c.uuid);
            return t.tracksFinished == 0 ? NONE : String.format(Locale.ROOT, "%.1f", (double) t.positionSum / t.tracksFinished);
        });
        for (String m : MEDAL_KEYS) {
            reg("player_medals_" + m, Args.NONE, true, g, "tracks with " + medalEnum(m).getName() + " (medals add-on)",
                    c -> stats.totals(c.uuid).medals.getOrDefault(medalEnum(m), 0));
        }
        reg("player_medals_total", Args.NONE, true, g, "tracks with any medal/cup",
                c -> stats.totals(c.uuid).medals.values().stream().mapToInt(Integer::intValue).sum());

        String s = "Player settings";
        reg("player_boat", Args.NONE, true, s, "boat wood type", c -> set(c) == null ? NONE : set(c).getBoat());
        reg("player_chest_boat", Args.NONE, true, s, "uses a chest boat", c -> set(c) == null ? NONE : set(c).isChestBoat());
        reg("player_color", Args.NONE, true, s, "chosen colour (hex)", c -> set(c) == null ? NONE : set(c).getHexColor());
        reg("player_short_name", Args.NONE, true, s, "short name", c -> set(c) == null ? NONE : set(c).getShortName());
        reg("player_sound", Args.NONE, true, s, "sounds on", c -> set(c) == null ? NONE : set(c).isSound());
        reg("player_verbose", Args.NONE, true, s, "verbose messages on", c -> set(c) == null ? NONE : set(c).isVerbose());
        reg("player_timetrial_enabled", Args.NONE, true, s, "time trials on", c -> set(c) == null ? NONE : set(c).isTimeTrial());
        reg("player_compact_scoreboard", Args.NONE, true, s, "compact scoreboard on", c -> set(c) == null ? NONE : set(c).isCompactScoreboard());
        reg("player_boatutils", Args.NONE, true, s, "has the BoatUtils mod (online players)",
                c -> c.player == null || c.player.getPlayer() == null ? NONE : c.player.hasBoatUtils());

        String t = "Player teams";
        reg("player_team", Args.NONE, true, t, "first team", c -> {
            List<Team> teams = c.player == null ? List.of() : TeamManager.getPlayerTeams(c.player);
            return teams.isEmpty() ? NONE : teams.getFirst().getDisplayName();
        });
        reg("player_teams", Args.NONE, true, t, "all teams, comma-separated", c -> {
            List<Team> teams = c.player == null ? List.of() : TeamManager.getPlayerTeams(c.player);
            return teams.isEmpty() ? NONE : teams.stream().map(Team::getDisplayName).collect(Collectors.joining(", "));
        });
        reg("player_teams_count", Args.NONE, true, t, "number of teams",
                c -> c.player == null ? 0 : TeamManager.getPlayerTeams(c.player).size());

        String r = "Player races";
        reg("player_race_events", Args.NONE, true, r, "events raced in", c -> race(c) == null ? 0 : race(c).events.size());
        reg("player_race_heats", Args.NONE, true, r, "finished heats driven", c -> race(c) == null ? 0 : race(c).heats);
        reg("player_race_finals", Args.NONE, true, r, "finished final-round heats", c -> race(c) == null ? 0 : race(c).finals);
        reg("player_race_wins", Args.NONE, true, r, "final heats won", c -> race(c) == null ? 0 : race(c).wins);
        reg("player_race_podiums", Args.NONE, true, r, "final heats in the top 3", c -> race(c) == null ? 0 : race(c).podiums);
        reg("player_race_poles", Args.NONE, true, r, "qualifying heats won", c -> race(c) == null ? 0 : race(c).poles);
        reg("player_race_fastest_laps", Args.NONE, true, r, "heats with the fastest lap", c -> race(c) == null ? 0 : race(c).fastestLaps);
        reg("player_race_laps", Args.NONE, true, r, "race laps completed", c -> race(c) == null ? 0 : race(c).laps);
        reg("player_race_dqs", Args.NONE, true, r, "disqualifications", c -> race(c) == null ? 0 : race(c).dqs);
        reg("player_race_win_rate", Args.NONE, true, r, "% of final heats won",
                c -> race(c) == null ? NONE : pct(race(c).wins, race(c).finals));
    }

    private static Settings set(Ctx c) {
        return c.player == null ? null : c.player.getSettings();
    }

    private Stats.RaceTotals race(Ctx c) {
        return stats.races(c.uuid);
    }

    // ================================================================== live time trial

    private void registerLive() {
        String g = "Live time trial";
        reg("live_in_run", Args.NONE, true, g, "in a time-trial run right now", c -> TimeTrialController.timeTrials.containsKey(c.uuid));
        reg("live_track", Args.NONE, true, g, "track of the current run", c -> {
            TimeTrial tt = TimeTrialController.timeTrials.get(c.uuid);
            return tt == null ? NONE : tt.getTrack().getDisplayName();
        });
        time("live_time", Args.NONE, true, g, "current run's time so far", c -> {
            TimeTrial tt = TimeTrialController.timeTrials.get(c.uuid);
            return tt == null ? null : tt.getTimeSinceStart(Instant.now());
        });
        reg("live_checkpoint", Args.NONE, true, g, "checkpoints passed in the current run", c -> {
            TimeTrial tt = TimeTrialController.timeTrials.get(c.uuid);
            return tt == null ? NONE : tt.getLatestCheckpoint();
        });
        reg("live_checkpoints", Args.NONE, true, g, "checkpoints on the current track", c -> {
            TimeTrial tt = TimeTrialController.timeTrials.get(c.uuid);
            return tt == null ? NONE : tt.getTrack().getNumberOfCheckpoints();
        });
        time("live_pb", Args.NONE, true, g, "personal best on the current track", c -> {
            TimeTrial tt = TimeTrialController.timeTrials.get(c.uuid);
            if (tt == null) return null;
            List<TimeTrialFinish> l = stats.board(tt.getTrack()).byPlayer.get(c.uuid);
            return l == null ? null : l.getFirst().getTime();
        });
        reg("live_session_track", Args.NONE, true, g, "track of the current /tt session (stays after a run)", c -> {
            TimeTrialSession s = TimeTrialController.timeTrialSessions.get(c.uuid);
            return s == null ? NONE : s.getTrack().getDisplayName();
        });
        reg("live_session_finishes", Args.NONE, true, g, "finishes this session", c -> {
            TimeTrialSession s = TimeTrialController.timeTrialSessions.get(c.uuid);
            return s == null ? 0 : s.getTimeTrialFinishes().size();
        });
        reg("live_session_attempts", Args.NONE, true, g, "unfinished runs this session", c -> {
            TimeTrialSession s = TimeTrialController.timeTrialSessions.get(c.uuid);
            return s == null ? 0 : s.getTimeTrialAttempts().size();
        });
        time("live_session_best", Args.NONE, true, g, "best finish this session", c -> {
            TimeTrialSession s = TimeTrialController.timeTrialSessions.get(c.uuid);
            if (s == null) return null;
            return s.getTimeTrialFinishes().stream().mapToLong(TimeTrialFinish::getTime).min().stream().boxed().findFirst().orElse(null);
        });
        reg("live_last_track", Args.NONE, true, g, "last track time-trialled", c -> {
            Track t = TimeTrialController.lastTimeTrialTrack.get(c.uuid);
            return t == null ? NONE : t.getDisplayName();
        });
    }

    // ================================================================== live race

    private Driver driver(Ctx c) {
        return TimingSystemAPI.getDriverFromRunningHeat(c.uuid).orElse(null);
    }

    private void registerRace() {
        String g = "Live race";
        reg("race_in_heat", Args.NONE, true, g, "driving in a running heat", c -> driver(c) != null);
        reg("race_event", Args.NONE, true, g, "event name", c -> {
            Driver d = driver(c);
            Event e = d == null ? null : d.getHeat().getEvent();
            return e == null ? NONE : e.getDisplayName();
        });
        reg("race_round", Args.NONE, true, g, "round name", c -> {
            Driver d = driver(c);
            return d == null ? NONE : d.getHeat().getRound().getDisplayName();
        });
        reg("race_heat", Args.NONE, true, g, "heat name", c -> {
            Driver d = driver(c);
            return d == null ? NONE : d.getHeat().getName();
        });
        reg("race_track", Args.NONE, true, g, "heat's track", c -> {
            Driver d = driver(c);
            Event e = d == null ? null : d.getHeat().getEvent();
            return e == null || e.getTrack() == null ? NONE : e.getTrack().getDisplayName();
        });
        reg("race_state", Args.NONE, true, g, "driver state (running, finished, ...)", c -> {
            Driver d = driver(c);
            return d == null ? NONE : d.getState().name().toLowerCase(Locale.ROOT);
        });
        reg("race_position", Args.NONE, true, g, "current position", c -> {
            Driver d = driver(c);
            return d == null || d.getPosition() == null ? NONE : d.getPosition();
        });
        reg("race_start_position", Args.NONE, true, g, "grid position", c -> {
            Driver d = driver(c);
            return d == null ? NONE : d.getStartPosition();
        });
        reg("race_drivers", Args.NONE, true, g, "drivers in the heat", c -> {
            Driver d = driver(c);
            return d == null ? NONE : d.getHeat().getDrivers().size();
        });
        reg("race_lap", Args.NONE, true, g, "current lap", c -> {
            Driver d = driver(c);
            return d == null ? NONE : d.getLaps().size();
        });
        reg("race_total_laps", Args.NONE, true, g, "laps in the heat", c -> {
            Driver d = driver(c);
            Heat h = d == null ? null : d.getHeat();
            return h == null || h.getTotalLaps() == null ? NONE : h.getTotalLaps();
        });
        reg("race_pits", Args.NONE, true, g, "pit stops made", c -> {
            Driver d = driver(c);
            return d == null ? NONE : d.getPits();
        });
        reg("race_total_pits", Args.NONE, true, g, "pit stops required", c -> {
            Driver d = driver(c);
            Heat h = d == null ? null : d.getHeat();
            return h == null || h.getTotalPits() == null ? NONE : h.getTotalPits();
        });
        time("race_best_lap", Args.NONE, true, g, "best lap this heat", c -> {
            Driver d = driver(c);
            if (d == null) return null;
            return d.getBestLap().map(Lap::getPreciseLapTime).filter(t -> t > 0).orElse(null);
        });
        time("race_last_lap", Args.NONE, true, g, "last completed lap", c -> {
            Driver d = driver(c);
            if (d == null) return null;
            List<Lap> laps = d.getLaps();
            for (int i = laps.size() - 1; i >= 0; i--) {
                long t = laps.get(i).getPreciseLapTime();
                if (t > 0) return t;
            }
            return null;
        });
        time("race_lap_time", Args.NONE, true, g, "current lap's time so far", c -> {
            Driver d = driver(c);
            Lap lap = d == null ? null : d.getCurrentLap();
            return lap == null || lap.getLapStart() == null ? null
                    : java.time.Duration.between(lap.getLapStart(), Instant.now()).toMillis();
        });
    }
}
