package com.voqii.slayercup.core;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;

/** Calendar maths for cup weeks (§2.1). Pure; every instant is computed from local dates in {@code zone}. */
public final class WeekCalendar {
    private final ZoneId zone;
    private final DayOfWeek resetDay;
    private final LocalTime resetTime;
    private final DayOfWeek freezeDay;
    private final LocalTime freezeTime;
    private final LocalDate anchorStart;
    private final int seasonLength;

    public WeekCalendar(ZoneId zone, DayOfWeek resetDay, LocalTime resetTime, DayOfWeek freezeDay,
                        LocalTime freezeTime, LocalDate anchorStart, int seasonLength) {
        this.zone = zone;
        this.resetDay = resetDay;
        this.resetTime = resetTime;
        this.freezeDay = freezeDay;
        this.freezeTime = freezeTime;
        this.anchorStart = anchorStart;
        this.seasonLength = Math.max(1, seasonLength);
    }

    public ZoneId zone() {
        return zone;
    }

    /** The local start date of the window containing {@code now} (used to pick the anchor on first open). */
    public LocalDate startDateContaining(Instant now) {
        LocalDate d = now.atZone(zone).toLocalDate().with(TemporalAdjusters.previousOrSame(resetDay));
        while (startOf(d).isAfter(now)) {
            d = d.minusWeeks(1);
        }
        while (!startOf(d.plusWeeks(1)).isAfter(now)) {
            d = d.plusWeeks(1);
        }
        return d;
    }

    private Instant startOf(LocalDate d) {
        return ZonedDateTime.of(d, resetTime, zone).toInstant(); // a DST-gap time moves forward
    }

    public WeekWindow windowContaining(Instant now) {
        LocalDate d = startDateContaining(now);
        Instant start = startOf(d);
        // The next reset is built from its own local date, so consecutive windows always tile with no gap or
        // overlap, even when the reset time falls in a DST gap.
        Instant end = startOf(d.plusWeeks(1));
        long index = anchorStart == null ? 0 : ChronoUnit.WEEKS.between(anchorStart, d);
        return new WeekWindow(index, 0, start, freezeFor(start, d, end), end, d.toString());
    }

    private Instant freezeFor(Instant start, LocalDate startDate, Instant end) {
        LocalDate fd = startDate.with(TemporalAdjusters.nextOrSame(freezeDay));
        Instant f = ZonedDateTime.of(fd, freezeTime, zone).toInstant();
        if (!f.isAfter(start)) {
            f = ZonedDateTime.of(fd.plusWeeks(1), freezeTime, zone).toInstant();
        }
        return f.isBefore(end) ? f : null;
    }

    /** §2.2: a forced cup starts now, and keeps the calendar week's end and freeze (even a freeze already past). */
    public WeekWindow forcedFrom(Instant now, WeekWindow current, int attempt) {
        return new WeekWindow(current.calendarIndex(), attempt + 1, now, current.freezeAt(), current.end(), current.label());
    }

    public int season(long calendarIndex) {
        return (int) Math.floorDiv(calendarIndex, (long) seasonLength) + 1;
    }

    public int weekInSeason(long calendarIndex) {
        return (int) Math.floorMod(calendarIndex, (long) seasonLength) + 1;
    }

    public int seasonLength() {
        return seasonLength;
    }
}
