package com.voqii.slayercup.core;

import java.util.UUID;

/** {@code countback[i]} = number of P(i+1) finishes, i in 0..9. */
public record DriverStanding(int position, UUID uuid, String name, int points, int[] countback,
                             int tracksFinished, long lastImprovedAt) {
}
