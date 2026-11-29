package com.voqii.slayercup.core;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Merges each player's best TimingSystem finish of the window into the cup's bests. Inserts when absent, replaces
 * only when strictly faster, never touches a voided player's row and never deletes anything (a TimingSystem deletion
 * doesn't erase a Cup result).
 */
public final class BackfillMerger {
    private BackfillMerger() {
    }

    public static MergeReport merge(WeekBests bests, Collection<RunRecord> tsBestPerPlayer, ScoringRules rules,
                                    List<Best> changedOut) {
        long t0 = System.nanoTime();
        int scanned = 0, inserted = 0, improved = 0, unchanged = 0, skipped = 0;
        for (RunRecord r : tsBestPerPlayer) {
            scanned++;
            if (r.timeMs() < rules.floorFor(r.trackId()) || bests.isDeleted(r.tsFinishId())) {
                unchanged++;
                continue;
            }
            if (bests.isVoided(r.uuid(), r.trackId())) {
                skipped++;
                continue;
            }
            Optional<Best> existing = bests.get(r.trackId(), r.uuid());
            Best candidate = Best.of(r);
            if (existing.isEmpty()) {
                bests.put(candidate);
                changedOut.add(candidate);
                inserted++;
            } else if (existing.get().voided()) {
                // Hidden because its TimingSystem finish was deleted: the next best TS finish takes its place.
                bests.put(candidate);
                changedOut.add(candidate);
                improved++;
            } else if (r.timeMs() < existing.get().timeMs()) {
                bests.put(candidate);
                changedOut.add(candidate);
                improved++;
            } else {
                unchanged++;
            }
        }
        return new MergeReport(scanned, inserted, improved, unchanged, skipped, (System.nanoTime() - t0) / 1_000_000);
    }
}
