package com.voqii.slayercup.core;

/** Something a run changed, produced by {@link StandingsDiff}. */
public sealed interface CupEvent permits Improvement, TrackLeadChanged, DriverPassed, GuildLeadChanged, DriversLeadChanged {
}
