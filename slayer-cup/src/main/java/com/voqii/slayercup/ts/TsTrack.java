package com.voqii.slayercup.ts;

/** A copy of a TimingSystem track's identity. */
public record TsTrack(int id, String commandName, String displayName, boolean open, boolean timeTrial) {
}
