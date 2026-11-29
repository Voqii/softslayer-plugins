package com.voqii.slayercup.core;

import java.util.UUID;

public record DriversLeadChanged(UUID newLeader, UUID oldLeader, int points) implements CupEvent {
}
