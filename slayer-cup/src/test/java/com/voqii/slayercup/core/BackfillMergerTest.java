package com.voqii.slayercup.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.voqii.slayercup.core.T.*;
import static org.junit.jupiter.api.Assertions.*;

class BackfillMergerTest {
    private static RunRecord ts(int track, java.util.UUID u, long ms, long date, int finishId) {
        return new RunRecord(track, u, nameOf(u), ms, date, date, null, finishId, Source.BACKFILL);
    }

    @Test
    void emptyInsertsAll() {
        WeekBests b = new WeekBests();
        List<Best> changed = new ArrayList<>();
        MergeReport r = BackfillMerger.merge(b, List.of(ts(1, A, 60000, 10, 1), ts(1, B, 61000, 11, 2), ts(2, A, 50000, 12, 3)),
                rules(), changed);
        assertEquals(3, r.scanned());
        assertEquals(3, r.inserted());
        assertEquals(3, changed.size());
        assertEquals(3, b.size());
    }

    @Test
    void existingFasterLiveUnchanged() {
        WeekBests b = new WeekBests();
        b.put(best(1, A, 60000, 5, null));
        List<Best> changed = new ArrayList<>();
        MergeReport r = BackfillMerger.merge(b, List.of(ts(1, A, 61000, 10, 1)), rules(), changed);
        assertEquals(1, r.unchanged());
        assertTrue(changed.isEmpty());
        assertEquals(Source.LIVE, b.get(1, A).orElseThrow().source());
    }

    @Test
    void fasterTsImproves() {
        WeekBests b = new WeekBests();
        b.put(best(1, A, 60000, 5, null));
        List<Best> changed = new ArrayList<>();
        MergeReport r = BackfillMerger.merge(b, List.of(ts(1, A, 59000, 10, 1)), rules(), changed);
        assertEquals(1, r.improved());
        assertEquals(59000, b.get(1, A).orElseThrow().timeMs());
        assertEquals(Source.BACKFILL, b.get(1, A).orElseThrow().source());
    }

    @Test
    void voidedNeverReplaced() {
        WeekBests b = new WeekBests();
        b.put(best(1, A, 60000, 5, null));
        b.setVoided(A, 1, true);
        List<Best> changed = new ArrayList<>();
        MergeReport r = BackfillMerger.merge(b, List.of(ts(1, A, 50000, 10, 1)), rules(), changed);
        assertEquals(1, r.skippedVoided());
        assertEquals(60000, b.get(1, A).orElseThrow().timeMs());
        assertTrue(b.get(1, A).orElseThrow().voided());
    }

    @Test
    void tsDeletionDoesNotErase() {
        WeekBests b = new WeekBests();
        b.put(best(1, A, 60000, 5, null));
        b.put(best(1, B, 61000, 6, null));
        List<Best> changed = new ArrayList<>();
        // A's finish is gone from TS memory: only B is in the input
        MergeReport r = BackfillMerger.merge(b, List.of(ts(1, B, 61000, 6, 2)), rules(), changed);
        assertTrue(b.get(1, A).isPresent());
        assertEquals(2, b.size());
        assertEquals(new MergeReport(1, 0, 0, 1, 0, r.elapsedMs()), r);
    }

    @Test
    void reportCounts() {
        WeekBests b = new WeekBests();
        b.put(best(1, A, 60000, 5, null));
        b.put(best(1, B, 60000, 5, null));
        b.put(best(1, C, 60000, 5, null));
        b.setVoided(C, 0, true);
        List<Best> changed = new ArrayList<>();
        MergeReport r = BackfillMerger.merge(b, List.of(
                ts(1, A, 59000, 10, 1),  // improved
                ts(1, B, 60500, 10, 2),  // unchanged
                ts(1, C, 50000, 10, 3),  // voided
                ts(1, D, 70000, 10, 4),  // inserted
                ts(1, E, 4000, 10, 5)),  // below floor: unchanged
                rules(), changed);
        assertEquals(5, r.scanned());
        assertEquals(1, r.inserted());
        assertEquals(1, r.improved());
        assertEquals(2, r.unchanged());
        assertEquals(1, r.skippedVoided());
        assertEquals(2, changed.size());
    }
}
