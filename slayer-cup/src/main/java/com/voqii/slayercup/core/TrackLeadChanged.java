package com.voqii.slayercup.core;

import java.util.UUID;

/** {@code oldLeader}/{@code marginMs} are null when the track had no entries before. */
public record TrackLeadChanged(int trackId, UUID newLeader, UUID oldLeader, long timeMs, Long marginMs) implements CupEvent {
}
