package com.voqii.slayercup.ts;

import me.makkuusen.timing.system.api.TimingSystemAPI;
import me.makkuusen.timing.system.timetrial.TimeTrialFinish;
import me.makkuusen.timing.system.tplayer.TPlayer;
import me.makkuusen.timing.system.track.Track;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The only class that calls TimingSystem APIs (besides the event listener). Main thread only: TimingSystem's
 * finish map is a plain HashMap.
 */
public final class TsBridge {
    private TsBridge() {
    }

    private static TsTrack copy(Track t) {
        return new TsTrack(t.getId(), t.getCommandName(), t.getDisplayName(), t.isOpen(), t.isTimeTrial());
    }

    public static Optional<TsTrack> resolveTrack(String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        return TimingSystemAPI.getTrack(name.trim()).map(TsBridge::copy);
    }

    public static Optional<TsTrack> trackById(int id) {
        return TimingSystemAPI.getTrackById(id).map(TsBridge::copy);
    }

    public static List<TsTrack> tracks() {
        List<TsTrack> out = new ArrayList<>();
        for (Track t : new ArrayList<>(TimingSystemAPI.getTracks())) {
            out.add(copy(t));
        }
        return out;
    }

    public static List<String> trackNames() {
        List<String> out = new ArrayList<>();
        for (Track t : new ArrayList<>(TimingSystemAPI.getTracks())) {
            out.add(t.getCommandName().toLowerCase(Locale.ROOT));
        }
        return out;
    }

    /** Result of a window scan: each player's best (time, then date) plus every finish id seen on the track. */
    public record Scan(List<TsFinish> bestPerPlayer, java.util.Set<Integer> allIds, int scanned) {
    }

    /**
     * Each player's best finish with {@code fromSec <= date < toSec} and {@code time >= floorMs}. Finishes rejected by
     * {@code skip} (excluded players, finish ids the Cup rejected) are ignored. Throws ConcurrentModificationException
     * while TimingSystem is still loading; the caller retries.
     */
    public static Scan finishesInWindow(int trackId, long fromSec, long toSec, long floorMs, Predicate<TsFinish> skip) {
        Optional<Track> t = TimingSystemAPI.getTrackById(trackId);
        if (t.isEmpty()) {
            return new Scan(List.of(), java.util.Set.of(), 0);
        }
        Map<TPlayer, List<TimeTrialFinish>> m = t.get().getTimeTrials().getTimeTrialFinishes();
        Map<UUID, TsFinish> best = new HashMap<>();
        java.util.Set<Integer> ids = new java.util.HashSet<>();
        int scanned = 0;
        for (Map.Entry<TPlayer, List<TimeTrialFinish>> e : new ArrayList<>(m.entrySet())) {
            TPlayer tp = e.getKey();
            if (tp == null || tp.getUniqueId() == null || e.getValue() == null) {
                continue;
            }
            UUID uuid = tp.getUniqueId();
            String name = tp.getName();
            for (TimeTrialFinish f : new ArrayList<>(e.getValue())) {
                scanned++;
                ids.add(f.getId());
                long date = f.getDate();
                if (date < fromSec || date >= toSec || f.getTime() < floorMs) {
                    continue;
                }
                TsFinish c = new TsFinish(f.getId(), trackId, uuid, name == null ? uuid.toString().substring(0, 8) : name,
                        f.getTime(), date);
                if (skip.test(c)) {
                    continue;
                }
                TsFinish cur = best.get(uuid);
                if (cur == null || c.timeMs() < cur.timeMs() || (c.timeMs() == cur.timeMs() && c.dateSec() < cur.dateSec())) {
                    best.put(uuid, c);
                }
            }
        }
        return new Scan(new ArrayList<>(best.values()), ids, scanned);
    }
}
