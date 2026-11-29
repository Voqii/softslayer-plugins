package com.voqii.slayercup.core;

import java.util.UUID;

/** One counted entry of a guild on one track. */
public record GuildContribution(UUID uuid, String name, int trackId, int position, int points) {
}
