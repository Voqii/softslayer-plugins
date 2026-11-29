package com.voqii.slayercup.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static com.voqii.slayercup.core.T.*;
import static org.junit.jupiter.api.Assertions.*;

class StandingsDiffTest {
    private final ScoringEngine engine = new ScoringEngine(rules());
    private final StandingsDiff.Rules ten = new StandingsDiff.Rules(10);

    private WeekBests base() {
        WeekBests b = new WeekBests();
        b.put(best(1, A, 60000, 1, null));
        b.put(best(1, B, 61000, 2, null));
        b.put(best(1, C, 62000, 3, null));
        return b;
    }

    @Test
    void newLeaderPassesTwo() {
        WeekBests b = base();
        Standings before = engine.compute(1, tracks(1), b);
        assertEquals(OfferResult.IMPROVED, engine.offer(b, run(1, C, 59500, 10)));
        Standings after = engine.compute(1, tracks(1), b);
        List<CupEvent> ev = StandingsDiff.diff(before, after, C, 1, ten);
        assertEquals(new Improvement(C, 1, 3, 1, 10, 59500, 62000L), ev.get(0));
        assertEquals(new TrackLeadChanged(1, C, A, 59500, 500L), ev.get(1));
        assertEquals(new DriverPassed(A, C, 1, 2, 500), ev.get(2));
        assertEquals(new DriverPassed(B, C, 1, 3, 1500), ev.get(3));
        assertEquals(new DriversLeadChanged(C, A, 26), ev.get(4));
        assertEquals(5, ev.size());
    }

    @Test
    void passedMaxPositionLimits() {
        WeekBests b = base();
        Standings before = engine.compute(1, tracks(1), b);
        engine.offer(b, run(1, C, 59500, 10));
        List<CupEvent> ev = StandingsDiff.diff(before, engine.compute(1, tracks(1), b), C, 1, new StandingsDiff.Rules(1));
        List<CupEvent> passes = ev.stream().filter(e -> e instanceof DriverPassed).toList();
        assertEquals(List.of(new DriverPassed(A, C, 1, 2, 500)), passes);
    }

    @Test
    void improvingWithoutGainingPositionIsOnlyImprovement() {
        WeekBests b = base();
        Standings before = engine.compute(1, tracks(1), b);
        engine.offer(b, run(1, C, 61500, 10));
        List<CupEvent> ev = StandingsDiff.diff(before, engine.compute(1, tracks(1), b), C, 1, ten);
        assertEquals(List.of(new Improvement(C, 1, 3, 3, 0, 61500, 62000L)), ev);
    }

    @Test
    void firstEntryOnEmptyTrack() {
        WeekBests b = new WeekBests();
        Standings before = engine.compute(1, tracks(1), b);
        engine.offer(b, run(1, A, 60000, 1));
        List<CupEvent> ev = StandingsDiff.diff(before, engine.compute(1, tracks(1), b), A, 1, ten);
        assertEquals(new Improvement(A, 1, 0, 1, 26, 60000, null), ev.get(0));
        assertEquals(new TrackLeadChanged(1, A, null, 60000, null), ev.get(1));
        assertTrue(ev.stream().noneMatch(e -> e instanceof DriverPassed));
    }

    @Test
    void guildLeadFlip() {
        WeekBests b = new WeekBests();
        b.put(best(1, A, 60000, 1, g("OJS")));
        b.put(best(1, C, 61000, 2, g("NOVA")));
        Standings before = engine.compute(1, tracks(1), b);
        engine.offer(b, run(1, C, 59000, 10, g("NOVA")));
        List<CupEvent> ev = StandingsDiff.diff(before, engine.compute(1, tracks(1), b), C, 1, ten);
        assertTrue(ev.contains(new GuildLeadChanged(g("NOVA"), g("OJS"), 26)), ev.toString());
    }

    @Test
    void driversLeadFlipOnAnotherTrack() {
        WeekBests b = new WeekBests();
        b.put(best(1, A, 60000, 1, null));   // A 26
        b.put(best(2, B, 60000, 2, null));   // B 26
        b.put(best(2, A, 61000, 3, null));   // A +19 = 45
        Standings before = engine.compute(1, tracks(1, 2), b);
        assertEquals(A, before.drivers().get(0).uuid());
        engine.offer(b, run(1, B, 59000, 10)); // B: 26 + 26 = 52, A: 19 + 19 = 38
        List<CupEvent> ev = StandingsDiff.diff(before, engine.compute(1, tracks(1, 2), b), B, 1, ten);
        assertTrue(ev.contains(new DriversLeadChanged(B, A, 52)), ev.toString());
    }
}
