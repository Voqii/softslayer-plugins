package com.voqii.slayercup.time;

import java.time.Instant;

/** System clock plus a debug offset (seconds), persisted in {@code cup_meta.clock_offset_s}. */
public final class OffsetClock implements CupClock {
    private volatile long offsetSeconds;

    public OffsetClock(long offsetSeconds) {
        this.offsetSeconds = offsetSeconds;
    }

    @Override
    public Instant now() {
        return Instant.now().plusSeconds(offsetSeconds);
    }

    public long offsetSeconds() {
        return offsetSeconds;
    }

    public void setOffsetSeconds(long s) {
        this.offsetSeconds = s;
    }
}
