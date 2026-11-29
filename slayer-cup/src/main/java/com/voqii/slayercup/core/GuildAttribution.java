package com.voqii.slayercup.core;

/** Which guild a run is credited to (§2.8). Pure. */
public final class GuildAttribution {
    private GuildAttribution() {
    }

    public record Inputs(boolean enabled, GuildInfoLike current, GuildInfoLike snapshotEntry, boolean snapshotTaken,
                         long runAtSec, Long freezeAtSec, int minMembershipHours, boolean requireVerified,
                         Long playtimeTicks /*null = unknown/skip*/, int minPlaytimeHours) {
    }

    public record GuildInfoLike(String tag, String display, boolean verified, long joinDateMs) {
    }

    public static GuildRef resolve(Inputs in) {
        if (!in.enabled()) {
            return null;
        }
        boolean frozen = in.freezeAtSec() != null && in.runAtSec() >= in.freezeAtSec() && in.snapshotTaken();
        GuildInfoLike g = frozen ? in.snapshotEntry() : in.current();
        if (g == null) {
            return null;
        }
        if (in.requireVerified() && !g.verified()) {
            return null;
        }
        long runAtMs = in.runAtSec() * 1000L;
        if (g.joinDateMs() > 0 && (runAtMs - g.joinDateMs()) < in.minMembershipHours() * 3_600_000L) {
            return null;
        }
        if (in.playtimeTicks() != null && in.playtimeTicks() < in.minPlaytimeHours() * 72_000L) {
            return null;
        }
        return new GuildRef(g.tag(), g.display());
    }
}
