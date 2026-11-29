package com.voqii.slayercup.core;

import java.util.Map;

/** The week's frozen scoring rules. {@code trackMinTimeMs} is keyed by TimingSystem track id. */
public record ScoringRules(PointsTable points, int guildTopDrivers, long minTimeMs, Map<Integer, Long> trackMinTimeMs) {
    public ScoringRules {
        trackMinTimeMs = trackMinTimeMs == null ? Map.of() : Map.copyOf(trackMinTimeMs);
        if (guildTopDrivers < 1) {
            throw new IllegalArgumentException("guildTopDrivers must be >= 1");
        }
    }

    public long floorFor(int trackId) {
        return Math.max(minTimeMs, trackMinTimeMs.getOrDefault(trackId, 0L));
    }
}
