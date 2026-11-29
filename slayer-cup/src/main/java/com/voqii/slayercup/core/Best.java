package com.voqii.slayercup.core;

import java.util.UUID;

/** A driver's best of the week on one track. A best keeps the guild it was set under. */
public record Best(int trackId, UUID uuid, String name, long timeMs, long setAt, Long tsDate,
                   GuildRef guild, Integer tsFinishId, Source source, boolean voided) {

    public static Best of(RunRecord r) {
        return new Best(r.trackId(), r.uuid(), r.name(), r.timeMs(), r.setAt(), r.tsDate(), r.guild(),
                r.tsFinishId(), r.source(), false);
    }

    /** Strict ranking order: lower time, then earlier setAt, then uuid string. */
    public boolean beats(Best other) {
        return Tiebreaks.TRACK_ORDER.compare(this, other) < 0;
    }

    public Best withVoided(boolean v) {
        return v == voided ? this : new Best(trackId, uuid, name, timeMs, setAt, tsDate, guild, tsFinishId, source, v);
    }

    public Best withGuild(GuildRef g) {
        return new Best(trackId, uuid, name, timeMs, setAt, tsDate, g, tsFinishId, source, voided);
    }
}
