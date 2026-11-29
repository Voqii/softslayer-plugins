package com.voqii.slayercup.core;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;

class WeekCalendarTest {
    private static final ZoneId NY = ZoneId.of("America/New_York");

    private static WeekCalendar ny(LocalDate anchor) {
        return new WeekCalendar(NY, DayOfWeek.MONDAY, LocalTime.MIDNIGHT, DayOfWeek.SATURDAY, LocalTime.MIDNIGHT, anchor, 4);
    }

    @Test
    void basicWindow() {
        WeekWindow w = ny(LocalDate.parse("2026-11-02")).windowContaining(Instant.parse("2026-11-04T12:00:00Z"));
        assertEquals(Instant.parse("2026-11-02T05:00:00Z"), w.start());
        assertEquals(1793595600L, w.start().getEpochSecond());
        assertEquals(1794027600L, w.freezeAt().getEpochSecond());
        assertEquals(1794200400L, w.end().getEpochSecond());
        assertEquals("2026-11-02", w.label());
        assertEquals(0, w.calendarIndex());
        assertTrue(w.contains(Instant.parse("2026-11-02T05:00:00Z")));
        assertFalse(w.contains(w.end()));
    }

    @Test
    void exactlyAtEndIsNextWindow() {
        WeekCalendar cal = ny(LocalDate.parse("2026-11-02"));
        WeekWindow w = cal.windowContaining(Instant.ofEpochSecond(1794200400L));
        assertEquals(1794200400L, w.start().getEpochSecond());
        assertEquals(1, w.calendarIndex());
        WeekWindow before = cal.windowContaining(Instant.ofEpochSecond(1794200399L));
        assertEquals(0, before.calendarIndex());
    }

    @Test
    void dstFallBackWeekIs169Hours() {
        WeekWindow w = ny(null).windowContaining(Instant.parse("2026-10-28T12:00:00Z"));
        assertEquals(Instant.parse("2026-10-26T04:00:00Z"), w.start());
        assertEquals(Instant.parse("2026-11-02T05:00:00Z"), w.end());
        assertEquals(169, Duration.between(w.start(), w.end()).toHours());
    }

    @Test
    void dstSpringForwardWeekIs167Hours() {
        WeekWindow w = ny(null).windowContaining(Instant.parse("2026-03-04T12:00:00Z"));
        assertEquals(Instant.parse("2026-03-02T05:00:00Z"), w.start());
        assertEquals(Instant.parse("2026-03-09T04:00:00Z"), w.end());
        assertEquals(167, Duration.between(w.start(), w.end()).toHours());
    }

    @Test
    void resetInDstGapMovesForward() {
        WeekCalendar cal = new WeekCalendar(NY, DayOfWeek.SUNDAY, LocalTime.of(2, 30), DayOfWeek.SATURDAY,
                LocalTime.MIDNIGHT, null, 4);
        WeekWindow w = cal.windowContaining(Instant.parse("2026-03-10T12:00:00Z"));
        assertEquals(LocalTime.of(3, 30), w.start().atZone(NY).toLocalTime());
        assertEquals(LocalDate.parse("2026-03-08"), w.start().atZone(NY).toLocalDate());
        // the windows tile: the previous one ends where this one starts
        WeekWindow prev = cal.windowContaining(w.start().minusSeconds(1));
        assertEquals(w.start(), prev.end());
    }

    @Test
    void freezeOnResetDayMeansNoFreeze() {
        WeekCalendar cal = new WeekCalendar(NY, DayOfWeek.MONDAY, LocalTime.MIDNIGHT, DayOfWeek.MONDAY,
                LocalTime.MIDNIGHT, null, 4);
        assertNull(cal.windowContaining(Instant.parse("2026-11-04T12:00:00Z")).freezeAt());
    }

    @Test
    void calendarIndexAroundAnchor() {
        WeekCalendar cal = ny(LocalDate.parse("2026-11-02"));
        assertEquals(0, cal.windowContaining(Instant.parse("2026-11-04T12:00:00Z")).calendarIndex());
        assertEquals(1, cal.windowContaining(Instant.parse("2026-11-11T12:00:00Z")).calendarIndex());
        assertEquals(-1, cal.windowContaining(Instant.parse("2026-10-28T12:00:00Z")).calendarIndex());
    }

    @Test
    void seasons() {
        WeekCalendar cal = ny(LocalDate.parse("2026-11-02"));
        for (int i = 0; i <= 3; i++) {
            assertEquals(1, cal.season(i));
            assertEquals(i + 1, cal.weekInSeason(i));
        }
        assertEquals(2, cal.season(4));
        assertEquals(1, cal.weekInSeason(4));
        assertEquals(0, cal.season(-1));
        assertEquals(4, cal.weekInSeason(-1));
    }

    @Test
    void forcedFromInheritsEndAndFreeze() {
        WeekCalendar cal = ny(LocalDate.parse("2026-11-02"));
        WeekWindow cur = cal.windowContaining(Instant.parse("2026-11-04T12:00:00Z"));
        Instant now = Instant.parse("2026-11-08T12:00:00Z"); // after the freeze
        WeekWindow f = cal.forcedFrom(now, cur, 0);
        assertEquals(now, f.start());
        assertEquals(cur.end(), f.end());
        assertEquals(cur.freezeAt(), f.freezeAt());
        assertTrue(f.freezeAt().isBefore(now));
        assertEquals(1, f.attempt());
        assertEquals(cur.calendarIndex(), f.calendarIndex());
        assertEquals(2, cal.forcedFrom(now, f, f.attempt()).attempt());
    }
}
