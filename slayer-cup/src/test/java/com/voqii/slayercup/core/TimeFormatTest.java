package com.voqii.slayercup.core;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TimeFormatTest {
    @Test
    void timeMatchesTimingSystem() {
        assertEquals("59.876", TimeFormat.time(59876));
        assertEquals("01:02.341", TimeFormat.time(62341));
        assertEquals("1:02:03.004", TimeFormat.time(3723004));
        assertEquals("00.005", TimeFormat.time(5));
    }

    @Test
    void delta() {
        assertEquals("0.210", TimeFormat.delta(210));
        assertEquals("75.012", TimeFormat.delta(75012));
    }

    @Test
    void duration() {
        assertEquals("3d 4h", TimeFormat.duration(Duration.ofDays(3).plusHours(4).plusMinutes(10)));
        assertEquals("2h 5m", TimeFormat.duration(Duration.ofHours(2).plusMinutes(5)));
        assertEquals("4m", TimeFormat.duration(Duration.ofMinutes(4)));
        assertEquals("<1m", TimeFormat.duration(Duration.ofSeconds(30)));
    }
}
