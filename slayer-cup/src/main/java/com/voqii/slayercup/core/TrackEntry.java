package com.voqii.slayercup.core;

import java.util.UUID;

public record TrackEntry(int position, UUID uuid, String name, long timeMs, long setAt, GuildRef guild,
                         int points, long gapToLeaderMs, long gapToAboveMs) {
}
