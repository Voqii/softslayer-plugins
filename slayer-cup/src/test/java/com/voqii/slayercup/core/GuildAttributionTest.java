package com.voqii.slayercup.core;

import com.voqii.slayercup.core.GuildAttribution.GuildInfoLike;
import com.voqii.slayercup.core.GuildAttribution.Inputs;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GuildAttributionTest {
    private static final long NOW = 2_000_000_000L; // epoch seconds
    private static final long H = 3_600_000L;

    private static GuildInfoLike gi(String tag, boolean verified, long joinedHoursAgo) {
        return new GuildInfoLike(tag, "&a" + tag, verified, NOW * 1000 - joinedHoursAgo * H);
    }

    private static Inputs in(GuildInfoLike current, GuildInfoLike snap, boolean taken, Long freezeAt,
                             boolean requireVerified, Long playtime) {
        return new Inputs(true, current, snap, taken, NOW, freezeAt, 24, requireVerified, playtime, 1);
    }

    @Test
    void currentGuildWhenNotFrozen() {
        GuildRef g = GuildAttribution.resolve(in(gi("OJS", true, 48), null, false, null, false, 200_000L));
        assertEquals(new GuildRef("OJS", "&aOJS"), g);
    }

    @Test
    void tooNewMember() {
        assertNull(GuildAttribution.resolve(in(gi("OJS", true, 2), null, false, null, false, 200_000L)));
    }

    @Test
    void requireVerified() {
        assertNull(GuildAttribution.resolve(in(gi("OJS", false, 48), null, false, null, true, 200_000L)));
        assertNotNull(GuildAttribution.resolve(in(gi("OJS", false, 48), null, false, null, false, 200_000L)));
    }

    @Test
    void playtimeTooLow() {
        assertNull(GuildAttribution.resolve(in(gi("OJS", true, 48), null, false, null, false, 36_000L))); // 30 min
    }

    @Test
    void playtimeUnknownIsSkipped() {
        assertNotNull(GuildAttribution.resolve(in(gi("OJS", true, 48), null, false, null, false, null)));
    }

    @Test
    void frozenUsesSnapshot() {
        GuildRef g = GuildAttribution.resolve(in(gi("Y", true, 48), gi("X", true, 100), true, NOW - 60, false, null));
        assertEquals("X", g.tag());
    }

    @Test
    void frozenAndNotInSnapshot() {
        assertNull(GuildAttribution.resolve(in(gi("Y", true, 48), null, true, NOW - 60, false, null)));
    }

    @Test
    void beforeFreezeUsesCurrentEvenWithSnapshot() {
        GuildRef g = GuildAttribution.resolve(in(gi("Y", true, 48), gi("X", true, 100), true, NOW + 60, false, null));
        assertEquals("Y", g.tag());
    }

    @Test
    void disabled() {
        assertNull(GuildAttribution.resolve(new Inputs(false, gi("OJS", true, 48), null, false, NOW, null, 24,
                false, null, 1)));
    }

    @Test
    void joinDateAfterRunMeansNotInGuildThen() {
        // backfill: the run is from 10 h ago but the player joined 2 h ago
        GuildInfoLike cur = gi("OJS", true, 2);
        assertNull(GuildAttribution.resolve(new Inputs(true, cur, null, false, NOW - 36_000, null, 0, false, null, 0)));
    }
}
