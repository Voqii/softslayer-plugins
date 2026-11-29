package com.voqii.slayercup.core;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Test fixtures. */
final class T {
    private T() {
    }

    static UUID u(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
    }

    static final UUID A = u("A"), B = u("B"), C = u("C"), D = u("D"), E = u("E");

    static ScoringRules rules() {
        return rules(3);
    }

    static ScoringRules rules(int top) {
        return new ScoringRules(new PointsTable(new int[]{25, 18, 15, 12, 10, 8, 6, 4, 2, 1}, 1), top, 5000, Map.of());
    }

    static FeaturedTrack ft(int id) {
        return new FeaturedTrack(id, id, "t" + id, "Track " + id, false);
    }

    static List<FeaturedTrack> tracks(int... ids) {
        return java.util.Arrays.stream(ids).mapToObj(T::ft).toList();
    }

    static GuildRef g(String tag) {
        return new GuildRef(tag, tag);
    }

    static RunRecord run(int track, UUID u, long ms, long at) {
        return run(track, u, ms, at, null);
    }

    static RunRecord run(int track, UUID u, long ms, long at, GuildRef g) {
        return new RunRecord(track, u, nameOf(u), ms, at, at, g, null, Source.LIVE);
    }

    static String nameOf(UUID u) {
        for (String n : new String[]{"A", "B", "C", "D", "E", "F", "G", "H"}) {
            if (u(n).equals(u)) return n;
        }
        return u.toString().substring(0, 8);
    }

    static Best best(int track, UUID u, long ms, long at, GuildRef g) {
        return Best.of(run(track, u, ms, at, g));
    }
}
