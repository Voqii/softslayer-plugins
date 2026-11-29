package com.voqii.slayercup.core;

import java.util.UUID;

/** {@code oldPos} 0 = was unranked. {@code oldTimeMs} null = first time on the track this cup. */
public record Improvement(UUID uuid, int trackId, int oldPos, int newPos, int pointsDelta, long timeMs, Long oldTimeMs)
        implements CupEvent {
}
