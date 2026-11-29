package com.voqii.slayercup.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.voqii.slayercup.core.T.*;
import static org.junit.jupiter.api.Assertions.*;

class DriversTableTest {
    private final ScoringEngine engine = new ScoringEngine(rules());

    @Test
    void totalsOverThreeTracks() {
        WeekBests b = new WeekBests();
        b.put(best(1, A, 60000, 1, null)); // P1 26
        b.put(best(2, A, 61000, 2, null)); // P2 19
        b.put(best(2, B, 60000, 3, null)); // P1 26
        b.put(best(3, A, 50000, 4, null)); // P1 26
        Standings s = engine.compute(1, tracks(1, 2, 3), b);
        assertEquals(71, s.driverIndex().get(A).points());
        assertEquals(26, s.driverIndex().get(B).points());
        assertEquals(3, s.driverIndex().get(A).tracksFinished());
        assertEquals(A, s.drivers().get(0).uuid());
        assertEquals(1, s.driverIndex().get(A).position());
    }

    @Test
    void countbackBreaksPointsTie() {
        WeekBests b = new WeekBests();
        b.put(best(1, A, 60000, 10, null));                 // A: one P1 = 26
        for (int t = 2; t <= 3; t++) {                       // B: two P4s = 13 + 13 = 26
            b.put(best(t, C, 50000, 1, null));
            b.put(best(t, D, 51000, 2, null));
            b.put(best(t, E, 52000, 3, null));
            b.put(best(t, B, 53000, 1, null));               // B set earlier than A
        }
        Standings s = engine.compute(1, tracks(1, 2, 3), b);
        DriverStanding a = s.driverIndex().get(A), bb = s.driverIndex().get(B);
        assertEquals(26, a.points());
        assertEquals(26, bb.points());
        assertTrue(a.position() < bb.position(), "A's P1 beats B's two P4s on countback");
    }

    private static DriverStanding ds(UUID u, String name, int pts, int p1, int tracks, long last) {
        int[] cb = new int[10];
        cb[0] = p1;
        return new DriverStanding(0, u, name, pts, cb, tracks, last);
    }

    @Test
    void thenTracksFinishedThenLastImprovedThenName() {
        List<DriverStanding> l = new ArrayList<>(List.of(
                ds(A, "zed", 26, 1, 1, 100),
                ds(B, "amy", 26, 1, 2, 300),   // more tracks finished
                ds(C, "Bob", 26, 1, 1, 50),    // earlier lastImprovedAt than A
                ds(D, "abe", 26, 1, 1, 100))); // same as A except name
        l.sort(Tiebreaks.DRIVERS);
        assertEquals(List.of(B, C, D, A), l.stream().map(DriverStanding::uuid).toList());
    }

    @Test
    void nameIsCaseInsensitive() {
        List<DriverStanding> l = new ArrayList<>(List.of(ds(A, "bob", 5, 0, 1, 1), ds(B, "Amy", 5, 0, 1, 1)));
        l.sort(Tiebreaks.DRIVERS);
        assertEquals(B, l.get(0).uuid());
    }
}
