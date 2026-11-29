package com.voqii.slayercup.guild;

import java.util.Map;
import java.util.UUID;

/** Guild membership source. Main thread only. */
public interface GuildProvider {
    boolean available();

    /** The player's current guild, or null. */
    GuildInfo current(UUID uuid);

    /** Every player currently in a guild. */
    Map<UUID, GuildInfo> allMembers();
}
