package com.voqii.slayercup.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PointsTableTest {
    private final PointsTable def = new PointsTable(new int[]{25, 18, 15, 12, 10, 8, 6, 4, 2, 1}, 1);

    @Test
    void defaultTableTopTen() {
        int[] expected = {26, 19, 16, 13, 11, 9, 7, 5, 3, 2};
        for (int pos = 1; pos <= 10; pos++) {
            assertEquals(expected[pos - 1], def.pointsFor(pos), "P" + pos);
        }
    }

    @Test
    void beyondTableIsFinisherPoint() {
        assertEquals(1, def.pointsFor(11));
        assertEquals(1, def.pointsFor(500));
    }

    @Test
    void positionZeroRejected() {
        assertThrows(IllegalArgumentException.class, () -> def.pointsFor(0));
    }

    @Test
    void shortTable() {
        PointsTable t = new PointsTable(new int[]{10, 5}, 1);
        assertEquals(11, t.pointsFor(1));
        assertEquals(1, t.pointsFor(3));
    }

    @Test
    void negativeEntryRejected() {
        assertThrows(IllegalArgumentException.class, () -> new PointsTable(new int[]{10, -1}, 1));
    }

    @Test
    void emptyTableAllowed() {
        assertEquals(1, new PointsTable(new int[0], 1).pointsFor(1));
    }
}
