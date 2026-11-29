package com.voqii.slayercup.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.SplittableRandom;

/** Seeded, reproducible featured-track rotation (§2.3). Same inputs give the same output on every JVM. */
public final class TrackRotation {
    private TrackRotation() {
    }

    public record PoolTrack(int trackId, String commandName, boolean easy) {
    }

    static long mix(long seed, long calendarIndex, int attempt) {
        return seed * 0x9E3779B97F4A7C15L ^ calendarIndex * 0xC2B2AE3D27D4EB4FL ^ (attempt + 1L) * 0x165667B19E3779F9L;
    }

    public static List<PoolTrack> pick(List<PoolTrack> resolved, int count, long seed, long calendarIndex,
                                       int attempt, Set<Integer> previousTrackIds, boolean avoidRepeat,
                                       boolean requireEasy) {
        List<PoolTrack> order = new ArrayList<>(resolved);
        order.sort(Comparator.comparing(p -> p.commandName().toLowerCase(Locale.ROOT)));
        int n = order.size();
        if (n == 0 || count <= 0) {
            return List.of();
        }
        SplittableRandom rng = new SplittableRandom(mix(seed, calendarIndex, attempt));
        for (int i = n - 1; i >= 1; i--) {
            int j = rng.nextInt(i + 1);
            PoolTrack t = order.get(i);
            order.set(i, order.get(j));
            order.set(j, t);
        }
        if (avoidRepeat && previousTrackIds != null && !previousTrackIds.isEmpty() && n >= 2 * count) {
            List<PoolTrack> fresh = new ArrayList<>(n);
            List<PoolTrack> repeat = new ArrayList<>();
            for (PoolTrack p : order) {
                (previousTrackIds.contains(p.trackId()) ? repeat : fresh).add(p);
            }
            fresh.addAll(repeat);
            order = fresh;
        }
        List<PoolTrack> picked = new ArrayList<>(order.subList(0, Math.min(count, n)));
        if (requireEasy && picked.stream().noneMatch(PoolTrack::easy)) {
            for (PoolTrack p : order) {
                if (p.easy() && !picked.contains(p)) {
                    picked.set(picked.size() - 1, p);
                    break;
                }
            }
        }
        return List.copyOf(picked);
    }
}
