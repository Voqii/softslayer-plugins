package com.voqii.slayercup.core;

import java.time.Instant;

/** A cup's absolute bounds, half-open {@code [start, end)}. {@code freezeAt} null = no freeze this week. */
public record WeekWindow(long calendarIndex, int attempt, Instant start, Instant freezeAt, Instant end, String label) {
    public boolean contains(Instant t) {
        return !t.isBefore(start) && t.isBefore(end);
    }
}
