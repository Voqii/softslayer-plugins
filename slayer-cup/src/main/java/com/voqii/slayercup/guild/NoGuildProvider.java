package com.voqii.slayercup.guild;

import java.util.Map;
import java.util.UUID;

/** Used without SimpleClans: everyone is unguilded and the Constructors' table is off. */
public final class NoGuildProvider implements GuildProvider {
    @Override
    public boolean available() {
        return false;
    }

    @Override
    public GuildInfo current(UUID uuid) {
        return null;
    }

    @Override
    public Map<UUID, GuildInfo> allMembers() {
        return Map.of();
    }
}
