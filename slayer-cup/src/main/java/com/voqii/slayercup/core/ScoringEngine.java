package com.voqii.slayercup.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Pure scoring: bests in, standings out. */
public final class ScoringEngine {
    public static final int COUNTBACK_POSITIONS = 10;

    private final ScoringRules rules;

    public ScoringEngine(ScoringRules rules) {
        this.rules = rules;
    }

    public ScoringRules rules() {
        return rules;
    }

    /** Applies one run to bests. Does NOT check week/featured/exclusion (caller does); checks floor + void + improvement. */
    public OfferResult offer(WeekBests bests, RunRecord run) {
        if (run.timeMs() < rules.floorFor(run.trackId())) {
            return OfferResult.BELOW_FLOOR;
        }
        if (bests.isVoided(run.uuid(), run.trackId())) {
            return OfferResult.VOIDED;
        }
        Best candidate = Best.of(run);
        Optional<Best> existing = bests.get(run.trackId(), run.uuid());
        // A hidden row (TS-deleted finish) no longer counts, so any new run replaces it.
        if (existing.isEmpty() || existing.get().voided() || candidate.beats(existing.get())) {
            bests.put(candidate);
            return OfferResult.IMPROVED;
        }
        return OfferResult.NOT_BETTER;
    }

    public TrackBoard rankTrack(FeaturedTrack track, Collection<Best> bests) {
        List<Best> sorted = new ArrayList<>(bests.size());
        for (Best b : bests) {
            if (!b.voided()) {
                sorted.add(b);
            }
        }
        sorted.sort(Tiebreaks.TRACK_ORDER);
        List<TrackEntry> entries = new ArrayList<>(sorted.size());
        long leader = sorted.isEmpty() ? 0 : sorted.get(0).timeMs();
        long above = leader;
        for (int i = 0; i < sorted.size(); i++) {
            Best b = sorted.get(i);
            int pos = i + 1;
            entries.add(new TrackEntry(pos, b.uuid(), b.name(), b.timeMs(), b.setAt(), b.guild(),
                    rules.points().pointsFor(pos), b.timeMs() - leader, b.timeMs() - above));
            above = b.timeMs();
        }
        return new TrackBoard(track.trackId(), track.displayName(), entries);
    }

    public Standings compute(long weekId, List<FeaturedTrack> tracks, WeekBests bests) {
        List<TrackBoard> boards = new ArrayList<>(tracks.size());
        for (FeaturedTrack t : tracks) {
            boards.add(rankTrack(t, bests.track(t.trackId())));
        }
        return assemble(weekId, boards);
    }

    /** Builds driver and guild tables from already-ranked boards (lets callers re-rank only the changed track). */
    public Standings assemble(long weekId, List<TrackBoard> boards) {
        // ---- drivers
        Map<UUID, int[]> cb = new LinkedHashMap<>();
        Map<UUID, int[]> pts = new HashMap<>();        // [points, tracks]
        Map<UUID, long[]> last = new HashMap<>();      // [lastImprovedAt, setAt of name source]
        Map<UUID, String> names = new HashMap<>();
        for (TrackBoard board : boards) {
            for (TrackEntry e : board.entries()) {
                int[] c = cb.computeIfAbsent(e.uuid(), k -> new int[COUNTBACK_POSITIONS]);
                if (e.position() <= COUNTBACK_POSITIONS) {
                    c[e.position() - 1]++;
                }
                int[] p = pts.computeIfAbsent(e.uuid(), k -> new int[2]);
                p[0] += e.points();
                p[1]++;
                long[] l = last.computeIfAbsent(e.uuid(), k -> new long[]{Long.MIN_VALUE, Long.MIN_VALUE});
                if (e.setAt() > l[0]) {
                    l[0] = e.setAt();
                }
                if (e.setAt() >= l[1]) {
                    l[1] = e.setAt();
                    names.put(e.uuid(), e.name());
                }
            }
        }
        List<DriverStanding> drivers = new ArrayList<>(cb.size());
        for (Map.Entry<UUID, int[]> en : cb.entrySet()) {
            UUID u = en.getKey();
            int[] p = pts.get(u);
            drivers.add(new DriverStanding(0, u, names.get(u), p[0], en.getValue(), p[1], last.get(u)[0]));
        }
        drivers.sort(Tiebreaks.DRIVERS);
        List<DriverStanding> rankedDrivers = new ArrayList<>(drivers.size());
        Map<UUID, DriverStanding> driverIndex = new HashMap<>();
        for (int i = 0; i < drivers.size(); i++) {
            DriverStanding d = drivers.get(i);
            DriverStanding r = new DriverStanding(i + 1, d.uuid(), d.name(), d.points(), d.countback(),
                    d.tracksFinished(), d.lastImprovedAt());
            rankedDrivers.add(r);
            driverIndex.put(r.uuid(), r);
        }

        // ---- guilds: each guild's best guildTopDrivers entries per track whose best is credited to it
        Map<String, List<GuildContribution>> counted = new LinkedHashMap<>();
        Map<String, GuildRef> refs = new HashMap<>();
        Map<String, long[]> refAt = new HashMap<>();
        Map<String, Long> guildLast = new HashMap<>();
        for (TrackBoard board : boards) {
            Map<String, Integer> perTrack = new HashMap<>();
            for (TrackEntry e : board.entries()) {
                if (e.guild() == null) {
                    continue;
                }
                String tag = e.guild().tag();
                // Keep the most recently set display text for a guild (follows colour changes).
                long[] at = refAt.computeIfAbsent(tag, k -> new long[]{Long.MIN_VALUE});
                if (e.setAt() >= at[0]) {
                    at[0] = e.setAt();
                    refs.put(tag, e.guild());
                }
                int n = perTrack.merge(tag, 1, Integer::sum);
                if (n > rules.guildTopDrivers()) {
                    continue;
                }
                counted.computeIfAbsent(tag, k -> new ArrayList<>())
                        .add(new GuildContribution(e.uuid(), e.name(), board.trackId(), e.position(), e.points()));
                guildLast.merge(tag, e.setAt(), Math::max);
            }
        }
        List<GuildStanding> guilds = new ArrayList<>(counted.size());
        for (Map.Entry<String, List<GuildContribution>> en : counted.entrySet()) {
            int sum = 0;
            int[] c = new int[COUNTBACK_POSITIONS];
            for (GuildContribution gc : en.getValue()) {
                sum += gc.points();
                if (gc.position() <= COUNTBACK_POSITIONS) {
                    c[gc.position() - 1]++;
                }
            }
            guilds.add(new GuildStanding(0, refs.get(en.getKey()), sum, en.getValue(), c, guildLast.get(en.getKey())));
        }
        guilds.sort(Tiebreaks.GUILDS);
        List<GuildStanding> rankedGuilds = new ArrayList<>(guilds.size());
        Map<String, GuildStanding> guildIndex = new HashMap<>();
        for (int i = 0; i < guilds.size(); i++) {
            GuildStanding g = guilds.get(i);
            GuildStanding r = new GuildStanding(i + 1, g.guild(), g.points(), g.counted(), g.countback(), g.lastImprovedAt());
            rankedGuilds.add(r);
            guildIndex.put(r.guild().tag(), r);
        }
        return new Standings(weekId, boards, rankedDrivers, rankedGuilds, driverIndex, guildIndex);
    }
}
