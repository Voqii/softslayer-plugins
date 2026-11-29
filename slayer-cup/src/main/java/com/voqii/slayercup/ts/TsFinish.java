package com.voqii.slayercup.ts;

import java.util.UUID;

/** A copy of one TimingSystem finish (no live TS objects leave {@link TsBridge}). {@code dateSec} is epoch seconds. */
public record TsFinish(int id, int trackId, UUID uuid, String name, long timeMs, long dateSec) {
}
