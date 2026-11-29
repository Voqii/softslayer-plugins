package com.voqii.slayercup.core;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Immutable standings of one cup. Safe to read from any thread. */
public record Standings(long weekId, List<TrackBoard> tracks, List<DriverStanding> drivers,
                        List<GuildStanding> guilds, Map<UUID, DriverStanding> driverIndex,
                        Map<String, GuildStanding> guildIndex) {
    public Standings {
        tracks = List.copyOf(tracks);
        drivers = List.copyOf(drivers);
        guilds = List.copyOf(guilds);
        driverIndex = Map.copyOf(driverIndex);
        guildIndex = Map.copyOf(guildIndex);
    }

    public static Standings empty(long weekId) {
        return new Standings(weekId, List.of(), List.of(), List.of(), Map.of(), Map.of());
    }

    public TrackBoard board(int trackId) {
        for (TrackBoard b : tracks) {
            if (b.trackId() == trackId) {
                return b;
            }
        }
        return null;
    }
}
