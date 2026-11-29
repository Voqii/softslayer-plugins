package com.voqii.slayercup.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Turns before/after standings of one improving run into the events the UI reacts to. */
public final class StandingsDiff {
    private StandingsDiff() {
    }

    public record Rules(int passedMaxPosition) {
    }

    /** Events caused by actor improving on trackId; order: Improvement, TrackLeadChanged?, DriverPassed*, GuildLeadChanged?, DriversLeadChanged? */
    public static List<CupEvent> diff(Standings before, Standings after, UUID actor, int trackId, Rules rules) {
        List<CupEvent> out = new ArrayList<>();
        TrackBoard b = before.board(trackId);
        TrackBoard a = after.board(trackId);
        if (a == null) {
            return out;
        }
        Optional<TrackEntry> actorBefore = b == null ? Optional.empty() : b.find(actor);
        Optional<TrackEntry> actorAfter = a.find(actor);
        if (actorAfter.isEmpty()) {
            return out;
        }
        int oldPos = actorBefore.map(TrackEntry::position).orElse(0);
        int newPos = actorAfter.get().position();
        int delta = actorAfter.get().points() - actorBefore.map(TrackEntry::points).orElse(0);
        long newTime = actorAfter.get().timeMs();
        out.add(new Improvement(actor, trackId, oldPos, newPos, delta, newTime,
                actorBefore.map(TrackEntry::timeMs).orElse(null)));

        Optional<TrackEntry> leadBefore = b == null ? Optional.empty() : b.leader();
        Optional<TrackEntry> leadAfter = a.leader();
        if (leadAfter.isPresent() && leadAfter.get().uuid().equals(actor)
                && (leadBefore.isEmpty() || !leadBefore.get().uuid().equals(actor))) {
            out.add(new TrackLeadChanged(trackId, actor, leadBefore.map(TrackEntry::uuid).orElse(null), newTime,
                    leadBefore.map(e -> e.timeMs() - newTime).orElse(null)));
        }

        if (b != null) {
            for (TrackEntry v : b.entries()) {
                if (v.uuid().equals(actor) || v.position() > rules.passedMaxPosition()) {
                    continue;
                }
                if (oldPos != 0 && oldPos < v.position()) {
                    continue; // actor was already ahead of V
                }
                Optional<TrackEntry> vAfter = a.find(v.uuid());
                if (vAfter.isPresent() && vAfter.get().position() > v.position()) {
                    out.add(new DriverPassed(v.uuid(), actor, trackId, vAfter.get().position(), v.timeMs() - newTime));
                }
            }
        }

        GuildStanding gb = before.guilds().isEmpty() ? null : before.guilds().get(0);
        GuildStanding ga = after.guilds().isEmpty() ? null : after.guilds().get(0);
        if (ga != null && (gb == null || !gb.guild().tag().equals(ga.guild().tag()))) {
            out.add(new GuildLeadChanged(ga.guild(), gb == null ? null : gb.guild(), ga.points()));
        }

        DriverStanding db = before.drivers().isEmpty() ? null : before.drivers().get(0);
        DriverStanding da = after.drivers().isEmpty() ? null : after.drivers().get(0);
        if (da != null && (db == null || !Objects.equals(db.uuid(), da.uuid()))) {
            out.add(new DriversLeadChanged(da.uuid(), db == null ? null : db.uuid(), da.points()));
        }
        return out;
    }
}
