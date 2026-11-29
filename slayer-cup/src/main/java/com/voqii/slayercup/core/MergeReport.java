package com.voqii.slayercup.core;

public record MergeReport(int scanned, int inserted, int improved, int unchanged, int skippedVoided, long elapsedMs) {
    public MergeReport withElapsed(long ms) {
        return new MergeReport(scanned, inserted, improved, unchanged, skippedVoided, ms);
    }

    public MergeReport plus(MergeReport o) {
        return new MergeReport(scanned + o.scanned, inserted + o.inserted, improved + o.improved,
                unchanged + o.unchanged, skippedVoided + o.skippedVoided, elapsedMs + o.elapsedMs);
    }

    public static MergeReport zero() {
        return new MergeReport(0, 0, 0, 0, 0, 0);
    }
}
