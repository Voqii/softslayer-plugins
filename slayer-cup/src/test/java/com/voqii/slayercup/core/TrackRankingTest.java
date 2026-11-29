package com.voqii.slayercup.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static com.voqii.slayercup.core.T.*;
import static org.junit.jupiter.api.Assertions.*;

class TrackRankingTest {
    private final ScoringEngine engine = new ScoringEngine(rules());

    @Test
    void orderPointsAndGaps() {
        TrackBoard board = engine.rankTrack(ft(1), List.of(
                best(1, A, 60000, 100, null), best(1, B, 59000, 200, null), best(1, C, 59000, 150, null)));
        List<TrackEntry> e = board.entries();
        assertEquals(List.of(C, B, A), e.stream().map(TrackEntry::uuid).toList());
        assertEquals(List.of(26, 19, 16), e.stream().map(TrackEntry::points).toList());
        assertEquals(List.of(1, 2, 3), e.stream().map(TrackEntry::position).toList());
        assertEquals(0, e.get(1).gapToLeaderMs());
        assertEquals(1000, e.get(2).gapToLeaderMs());
        assertEquals(1000, e.get(2).gapToAboveMs());
        assertEquals(C, board.leader().orElseThrow().uuid());
        assertEquals(2, board.find(B).orElseThrow().position());
    }

    @Test
    void voidedLeftOutPositionsCloseUp() {
        WeekBests wb = new WeekBests();
        wb.put(best(1, A, 60000, 100, null));
        wb.put(best(1, B, 59000, 200, null));
        wb.put(best(1, C, 59000, 150, null));
        wb.setVoided(C, 1, true);
        TrackBoard board = engine.rankTrack(ft(1), wb.track(1));
        assertEquals(List.of(B, A), board.entries().stream().map(TrackEntry::uuid).toList());
        assertEquals(1, board.find(B).orElseThrow().position());
        assertEquals(26, board.find(B).orElseThrow().points());
        assertTrue(board.find(C).isEmpty());
    }

    @Test
    void uuidBackstopIsDeterministic() {
        TrackBoard b1 = engine.rankTrack(ft(1), List.of(best(1, A, 60000, 100, null), best(1, B, 60000, 100, null)));
        TrackBoard b2 = engine.rankTrack(ft(1), List.of(best(1, B, 60000, 100, null), best(1, A, 60000, 100, null)));
        assertEquals(b1.entries().get(0).uuid(), b2.entries().get(0).uuid());
        java.util.UUID first = A.toString().compareTo(B.toString()) < 0 ? A : B;
        assertEquals(first, b1.entries().get(0).uuid());
    }

}
