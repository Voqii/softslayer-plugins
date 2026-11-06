package com.voqii.timingplaceholders;

import me.makkuusen.timing.system.TimingSystem;
import me.makkuusen.timing.system.api.TimingSystemAPI;
import me.makkuusen.timing.system.event.Event;
import me.makkuusen.timing.system.heat.Heat;
import me.makkuusen.timing.system.heat.HeatState;
import me.makkuusen.timing.system.heat.Lap;
import me.makkuusen.timing.system.idb.DB;
import me.makkuusen.timing.system.idb.DbRow;
import me.makkuusen.timing.system.participant.Driver;
import me.makkuusen.timing.system.round.Round;
import me.makkuusen.timing.system.round.RoundType;
import me.makkuusen.timing.system.timetrial.TimeTrialFinish;
import me.makkuusen.timing.system.tplayer.TPlayer;
import me.makkuusen.timing.system.track.Track;
import me.makkuusen.timing.system.track.medals.Medals;
import org.bukkit.Bukkit;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Computes and caches everything the placeholders need from TimingSystem's in-memory data.
 * TimingSystem already keeps every time-trial finish and every event/heat/lap in memory, so the
 * only thing that needs the database is a player's attempt count/time across all tracks.
 */
final class Stats {

    /** Fastest first, ties broken by who set it first (same order as TimingSystem's own top list). */
    static final Comparator<TimeTrialFinish> FASTEST =
            Comparator.comparingLong(TimeTrialFinish::getTime).thenComparingLong(TimeTrialFinish::getDate);

    private final TimingPlaceholders plugin;

    Stats(TimingPlaceholders plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------ per-track leaderboard

    static final class Board {
        final List<TimeTrialFinish> pbs = new ArrayList<>();          // each player's best, fastest first
        final Map<UUID, Integer> position = new HashMap<>();           // 1-based
        final Map<UUID, List<TimeTrialFinish>> byPlayer = new HashMap<>();
        TimeTrialFinish slowest;   // slowest single finish ever
        TimeTrialFinish latest;    // most recent finish
        long sumAll;
        int countAll;
        final long builtAt = System.currentTimeMillis();
    }

    private final Map<Integer, Board> boards = new ConcurrentHashMap<>();

    Board board(Track track) {
        Board b = boards.get(track.getId());
        if (b != null && System.currentTimeMillis() - b.builtAt < plugin.cacheMs()) {
            return b;
        }
        b = buildBoard(track);
        boards.put(track.getId(), b);
        return b;
    }

    private static Board buildBoard(Track track) {
        Board b = new Board();
        Map<TPlayer, List<TimeTrialFinish>> all = new HashMap<>(track.getTimeTrials().getTimeTrialFinishes());
        for (Map.Entry<TPlayer, List<TimeTrialFinish>> e : all.entrySet()) {
            if (e.getKey() == null || e.getValue() == null || e.getValue().isEmpty()) continue;
            List<TimeTrialFinish> list = new ArrayList<>(e.getValue());
            list.sort(FASTEST);
            b.byPlayer.put(e.getKey().getUniqueId(), list);
            b.pbs.add(list.getFirst());
            for (TimeTrialFinish f : list) {
                b.sumAll += f.getTime();
                b.countAll++;
                if (b.slowest == null || f.getTime() > b.slowest.getTime()) b.slowest = f;
                if (b.latest == null || f.getDate() > b.latest.getDate()
                        || (f.getDate() == b.latest.getDate() && f.getId() > b.latest.getId())) b.latest = f;
            }
        }
        b.pbs.sort(FASTEST);
        for (int i = 0; i < b.pbs.size(); i++) {
            b.position.put(uuidOf(b.pbs.get(i)), i + 1);
        }
        return b;
    }

    static UUID uuidOf(TimeTrialFinish f) {
        TPlayer p = f.getPlayer();
        return p == null ? null : p.getUniqueId();
    }

    static String nameOf(TimeTrialFinish f) {
        TPlayer p = f == null ? null : f.getPlayer();
        return p == null ? null : p.getName();
    }

    // ------------------------------------------------------------------ per-player totals over all tracks

    static final class PlayerTotals {
        int finishes;
        long finishTime;
        int tracksFinished;
        int records;
        int podiums;
        int top10;
        long positionSum;
        int bestPosition = Integer.MAX_VALUE;
        final EnumMap<Medals, Integer> medals = new EnumMap<>(Medals.class);
        final long builtAt = System.currentTimeMillis();
    }

    private final Map<UUID, PlayerTotals> totals = new ConcurrentHashMap<>();

    PlayerTotals totals(UUID uuid) {
        PlayerTotals t = totals.get(uuid);
        if (t != null && System.currentTimeMillis() - t.builtAt < plugin.cacheMs()) {
            return t;
        }
        t = new PlayerTotals();
        boolean medalsOn = TimingSystem.configuration.isMedalsAddOnEnabled();
        for (Track track : countedTracks()) {
            Board b = board(track);
            List<TimeTrialFinish> mine = b.byPlayer.get(uuid);
            if (mine == null) continue;
            t.finishes += mine.size();
            for (TimeTrialFinish f : mine) t.finishTime += f.getTime();
            t.tracksFinished++;
            int pos = b.position.getOrDefault(uuid, -1);
            if (pos > 0) {
                if (pos == 1) t.records++;
                if (pos <= 3) t.podiums++;
                if (pos <= 10) t.top10++;
                t.positionSum += pos;
                t.bestPosition = Math.min(t.bestPosition, pos);
            }
            if (medalsOn) {
                Medals m = track.getTrackMedals().getMedal(mine.getFirst().getTime());
                if (m.getNumber() > 0) t.medals.merge(m, 1, Integer::sum);
            }
        }
        totals.put(uuid, t);
        return t;
    }

    /** Tracks that count towards player/server totals (closed test tracks are left out unless configured). */
    List<Track> countedTracks() {
        List<Track> out = new ArrayList<>();
        for (Track t : TimingSystemAPI.getTracks()) {
            if (plugin.includeClosed() || t.isOpen()) out.add(t);
        }
        return out;
    }

    // ------------------------------------------------------------------ attempts across all tracks (DB, async)

    record DbTotals(int attempts, long attemptTime, long fetchedAt) {}

    private final Map<UUID, DbTotals> dbTotals = new ConcurrentHashMap<>();
    private final Set<UUID> inFlight = ConcurrentHashMap.newKeySet();

    /** Last known totals; refreshes off-thread when stale. Null until the first query has returned. */
    DbTotals dbTotals(UUID uuid) {
        DbTotals t = dbTotals.get(uuid);
        if ((t == null || System.currentTimeMillis() - t.fetchedAt() > plugin.dbRefreshMs()) && inFlight.add(uuid)) {
            // Build the query here (track list read on the calling thread), run it off-thread.
            StringBuilder sql = new StringBuilder(
                    "SELECT COUNT(*) AS c, COALESCE(SUM(`time`), 0) AS s FROM `ts_attempts` WHERE `uuid` = ?");
            List<Object> args = new ArrayList<>();
            args.add(uuid.toString());
            if (!plugin.includeClosed()) {
                List<Track> counted = countedTracks();
                sql.append(" AND `trackId` IN (");
                if (counted.isEmpty()) {
                    sql.append("-1");
                }
                for (int i = 0; i < counted.size(); i++) {
                    sql.append(i == 0 ? "?" : ",?");
                    args.add(counted.get(i).getId());
                }
                sql.append(")");
            }
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                try {
                    DbRow row = DB.getFirstRow(sql.toString(), args.toArray());
                    int c = row == null ? 0 : toInt(row.get("c"));
                    long s = row == null ? 0 : toLong(row.get("s"));
                    dbTotals.put(uuid, new DbTotals(c, s, System.currentTimeMillis()));
                } catch (Exception e) {
                    plugin.getLogger().warning("Attempt totals query failed for " + uuid + ": " + e.getMessage());
                } finally {
                    inFlight.remove(uuid);
                }
            });
        }
        return t;
    }

    private static int toInt(Object o) {
        return o instanceof Number n ? n.intValue() : o == null ? 0 : Integer.parseInt(o.toString());
    }

    private static long toLong(Object o) {
        return o instanceof Number n ? n.longValue() : o == null ? 0 : (long) Double.parseDouble(o.toString());
    }

    // ------------------------------------------------------------------ races (events / heats)

    static final class RaceTotals {
        int heats;          // finished heats driven in
        int finals;         // of which final-round heats
        int wins;           // P1 in a final heat
        int podiums;        // top 3 in a final heat
        int poles;          // P1 in a qualification heat
        int fastestLaps;    // heats where they set the fastest lap
        int laps;           // completed laps
        int dqs;
        final Set<Integer> events = new HashSet<>();
        final Map<Integer, Long> bestLapByTrack = new HashMap<>();
        final long builtAt = System.currentTimeMillis();
    }

    private volatile Map<UUID, RaceTotals> races = null;
    private volatile long racesBuiltAt = 0;

    RaceTotals races(UUID uuid) {
        Map<UUID, RaceTotals> r = races;
        if (r == null || System.currentTimeMillis() - racesBuiltAt >= plugin.cacheMs()) {
            r = buildRaces();
            races = r;
            racesBuiltAt = System.currentTimeMillis();
        }
        return r.get(uuid);
    }

    private static Map<UUID, RaceTotals> buildRaces() {
        Map<UUID, RaceTotals> out = new HashMap<>();
        for (Event event : new ArrayList<>(TimingSystemAPI.getEvents())) {
            for (Round round : new ArrayList<>(TimingSystemAPI.getRounds(event))) {
                boolean isFinal = round.getType() == RoundType.FINAL;
                for (Heat heat : new ArrayList<>(round.getHeats())) {
                    boolean done = heat.getHeatState() == HeatState.FINISHED;
                    for (Driver d : new ArrayList<>(heat.getDrivers().values())) {
                        if (d.getTPlayer() == null) continue;
                        UUID u = d.getTPlayer().getUniqueId();
                        RaceTotals t = out.computeIfAbsent(u, k -> new RaceTotals());
                        t.events.add(event.getId());
                        for (Lap lap : new ArrayList<>(d.getLaps())) {
                            long lt = lap.getPreciseLapTime();
                            if (lt <= 0) continue;
                            t.laps++;
                            if (lap.getTrack() != null) {
                                t.bestLapByTrack.merge(lap.getTrack().getId(), lt, Math::min);
                            }
                        }
                        if (!done) continue;
                        t.heats++;
                        if (d.isDisqualified()) {
                            t.dqs++;
                            continue;
                        }
                        Integer pos = d.getPosition();
                        if (isFinal) {
                            t.finals++;
                            if (pos != null && pos == 1) t.wins++;
                            if (pos != null && pos >= 1 && pos <= 3) t.podiums++;
                        } else if (pos != null && pos == 1) {
                            t.poles++;
                        }
                        if (u.equals(heat.getFastestLapUUID())) t.fastestLaps++;
                    }
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ players by name

    private volatile Map<String, TPlayer> byName = Map.of();
    private volatile long byNameBuiltAt = 0;

    TPlayer playerByName(String name) {
        String key = name.toLowerCase(Locale.ROOT);
        if (System.currentTimeMillis() - byNameBuiltAt > 30_000 || !byName.containsKey(key)) {
            Map<String, TPlayer> m = new HashMap<>();
            for (TPlayer p : new ArrayList<>(TimingSystem.players.values())) {
                if (p != null && p.getName() != null) m.put(p.getName().toLowerCase(Locale.ROOT), p);
            }
            byName = m;
            byNameBuiltAt = System.currentTimeMillis();
        }
        TPlayer p = byName.get(key);
        if (p == null) {
            try {
                p = TimingSystem.players.get(UUID.fromString(name));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return p;
    }

    // ------------------------------------------------------------------ cache control

    void trackChanged(int trackId) {
        boards.remove(trackId);
        totals.clear();
    }

    void racesChanged() {
        races = null;
    }

    void clearAll() {
        boards.clear();
        totals.clear();
        races = null;
        dbTotals.clear();
    }

    static long sum(Collection<TimeTrialFinish> c) {
        long s = 0;
        for (TimeTrialFinish f : c) s += f.getTime();
        return s;
    }
}
