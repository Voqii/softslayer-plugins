package com.voqii.slayercup.time;

import java.time.Instant;

/** The Cup's notion of now. Live runs, freezes, closes and reminders all read this clock. */
public interface CupClock {
    Instant now();
}
