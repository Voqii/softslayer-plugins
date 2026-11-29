package com.voqii.slayercup.core;

import com.voqii.slayercup.core.TrackRotation.PoolTrack;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class TrackRotationTest {
    private static List<PoolTrack> pool(int n, int... easy) {
        Set<Integer> e = IntStream.of(easy).boxed().collect(Collectors.toSet());
        return IntStream.rangeClosed(1, n).mapToObj(i -> new PoolTrack(i, String.valueOf((char) ('a' + i - 1)), e.contains(i))).toList();
    }

    @Test
    void deterministic() {
        List<PoolTrack> p = pool(5, 2, 5);
        List<PoolTrack> first = TrackRotation.pick(p, 3, 1977, 7, 0, Set.of(), true, true);
        for (int i = 0; i < 100; i++) {
            assertEquals(first, TrackRotation.pick(p, 3, 1977, 7, 0, Set.of(), true, true));
        }
    }

    @Test
    void distinctWithAnEasyTrack() {
        List<PoolTrack> p = pool(5, 2, 5);
        for (int idx = 0; idx <= 200; idx++) {
            List<PoolTrack> r = TrackRotation.pick(p, 3, 1977, idx, 0, Set.of(), true, true);
            assertEquals(3, r.size());
            assertEquals(3, new HashSet<>(r).size());
            assertTrue(r.stream().anyMatch(PoolTrack::easy), "index " + idx);
        }
    }

    @Test
    void avoidRepeat() {
        List<PoolTrack> p = pool(6);
        Set<Integer> prev = Set.of();
        for (int idx = 0; idx <= 200; idx++) {
            List<PoolTrack> r = TrackRotation.pick(p, 3, 1977, idx, 0, prev, true, false);
            Set<Integer> ids = r.stream().map(PoolTrack::trackId).collect(Collectors.toSet());
            for (int id : ids) assertFalse(prev.contains(id), "index " + idx);
            prev = ids;
        }
    }

    @Test
    void smallAndEmptyPools() {
        assertEquals(2, TrackRotation.pick(pool(2), 3, 1977, 0, 0, Set.of(), true, true).size());
        assertTrue(TrackRotation.pick(List.of(), 3, 1977, 0, 0, Set.of(), true, true).isEmpty());
    }

    @Test
    void attemptChangesTheList() {
        List<PoolTrack> p = pool(5, 2, 5);
        int differ = 0;
        for (int idx = 0; idx < 100; idx++) {
            if (!TrackRotation.pick(p, 3, 1977, idx, 0, Set.of(), true, true)
                    .equals(TrackRotation.pick(p, 3, 1977, idx, 1, Set.of(), true, true))) {
                differ++;
            }
        }
        assertTrue(differ >= 80, "only " + differ + " of 100 differ");
    }

    @Test
    void inputOrderDoesNotMatter() {
        List<PoolTrack> p = pool(5, 2, 5);
        List<PoolTrack> rev = new java.util.ArrayList<>(p);
        java.util.Collections.reverse(rev);
        assertEquals(TrackRotation.pick(p, 3, 1977, 3, 0, Set.of(), true, true),
                TrackRotation.pick(rev, 3, 1977, 3, 0, Set.of(), true, true));
    }

    /** Pinned after the first implementation: any change to the algorithm breaks reproducibility and fails this. */
    @Test
    void goldenVector() {
        List<PoolTrack> p = pool(5, 2, 5); // a, b(easy), c, d, e(easy)
        String[] expected = GOLDEN;
        for (int idx = 0; idx <= 4; idx++) {
            String got = TrackRotation.pick(p, 3, 1977, idx, 0, Set.of(), true, true).stream()
                    .map(PoolTrack::commandName).collect(Collectors.joining(","));
            System.out.println("GOLDEN " + idx + " " + got);
            assertEquals(expected[idx], got, "index " + idx);
        }
    }

    private static final String[] GOLDEN = {"a,d,b", "a,c,b", "c,d,b", "b,a,e", "a,e,d"};
}
