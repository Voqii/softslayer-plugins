package com.voqii.slayercup.core;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static com.voqii.slayercup.core.T.*;
import static org.junit.jupiter.api.Assertions.*;

class ScoringEngineOfferTest {
    private final ScoringEngine engine = new ScoringEngine(rules());

    @Test
    void firstRunImproves() {
        WeekBests b = new WeekBests();
        assertEquals(OfferResult.IMPROVED, engine.offer(b, run(1, A, 60000, 100)));
        assertEquals(60000, b.get(1, A).orElseThrow().timeMs());
    }

    @Test
    void slowerIsNotBetter() {
        WeekBests b = new WeekBests();
        engine.offer(b, run(1, A, 60000, 100));
        assertEquals(OfferResult.NOT_BETTER, engine.offer(b, run(1, A, 61000, 200)));
        assertEquals(60000, b.get(1, A).orElseThrow().timeMs());
    }

    @Test
    void equalLaterKeepsEarlier() {
        WeekBests b = new WeekBests();
        engine.offer(b, run(1, A, 60000, 100));
        assertEquals(OfferResult.NOT_BETTER, engine.offer(b, run(1, A, 60000, 200)));
        assertEquals(100, b.get(1, A).orElseThrow().setAt());
    }

    @Test
    void fasterReplaces() {
        WeekBests b = new WeekBests();
        engine.offer(b, run(1, A, 60000, 100));
        assertEquals(OfferResult.IMPROVED, engine.offer(b, run(1, A, 59000, 200)));
        Best best = b.get(1, A).orElseThrow();
        assertEquals(59000, best.timeMs());
        assertEquals(200, best.setAt());
    }

    @Test
    void belowGlobalFloor() {
        WeekBests b = new WeekBests();
        assertEquals(OfferResult.BELOW_FLOOR, engine.offer(b, run(1, A, 4999, 100)));
        assertTrue(b.get(1, A).isEmpty());
        assertEquals(OfferResult.IMPROVED, engine.offer(b, run(1, A, 5000, 101)));
    }

    @Test
    void perTrackFloorOverrides() {
        ScoringEngine e = new ScoringEngine(new ScoringRules(rules().points(), 3, 5000, Map.of(2, 20000L)));
        WeekBests b = new WeekBests();
        assertEquals(OfferResult.BELOW_FLOOR, e.offer(b, run(2, A, 19999, 100)));
        assertEquals(OfferResult.IMPROVED, e.offer(b, run(1, A, 19999, 100)));
        assertEquals(OfferResult.IMPROVED, e.offer(b, run(2, A, 20000, 101)));
    }

    @Test
    void voidedPlayerRejectedBestUnchanged() {
        WeekBests b = new WeekBests();
        engine.offer(b, run(1, A, 60000, 100));
        b.setVoided(A, 1, true);
        assertEquals(OfferResult.VOIDED, engine.offer(b, run(1, A, 50000, 200)));
        assertEquals(60000, b.get(1, A).orElseThrow().timeMs());
        b.setVoided(A, 1, false);
        b.setVoided(A, 0, true);
        assertEquals(OfferResult.VOIDED, engine.offer(b, run(1, A, 50000, 300)), "all-tracks void");
    }
}
