package com.voqii.slayercup.core;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Ranked entries of one featured track. {@code entries} is in position order. */
public record TrackBoard(int trackId, String trackName, List<TrackEntry> entries) {
    public TrackBoard {
        entries = List.copyOf(entries);
    }

    public Optional<TrackEntry> leader() {
        return entries.isEmpty() ? Optional.empty() : Optional.of(entries.get(0));
    }

    public Optional<TrackEntry> find(UUID uuid) {
        for (TrackEntry e : entries) {
            if (e.uuid().equals(uuid)) {
                return Optional.of(e);
            }
        }
        return Optional.empty();
    }
}
