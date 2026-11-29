package com.voqii.slayercup.core;

import java.util.List;

public record GuildStanding(int position, GuildRef guild, int points, List<GuildContribution> counted,
                            int[] countback, long lastImprovedAt) {
    public GuildStanding {
        counted = List.copyOf(counted);
    }
}
