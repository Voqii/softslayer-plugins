package com.voqii.slayercup.guild;

import com.voqii.slayercup.core.GuildAttribution;

/** A player's guild as the guild plugin reports it. {@code joinDateMs} 0 = unknown. */
public record GuildInfo(String tag, String display, boolean verified, long joinDateMs) {
    public GuildAttribution.GuildInfoLike like() {
        return new GuildAttribution.GuildInfoLike(tag, display, verified, joinDateMs);
    }
}
