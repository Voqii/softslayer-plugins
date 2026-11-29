package com.voqii.slayercup.core;

import java.util.UUID;

/** {@code deltaMs} = victim's time minus the passer's new time. */
public record DriverPassed(UUID victim, UUID by, int trackId, int newPos, long deltaMs) implements CupEvent {
}
