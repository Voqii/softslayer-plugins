package com.voqii.slayercup.store;

/** One {@code cup_week_track} row. {@code source}: rotation | manual | override | staff-set. */
public record TrackRow(int slot, int trackId, String commandName, String displayName, boolean easy, String source) {
}
