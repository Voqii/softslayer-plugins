package com.voqii.slayercup.core;

public record GuildLeadChanged(GuildRef newLeader, GuildRef oldLeader, int points) implements CupEvent {
}
