package com.voqii.slayercup.core;

import java.util.Comparator;
import java.util.Locale;

/** The strict total orders of §2.7. No two subjects ever share a rank. */
public final class Tiebreaks {
    private Tiebreaks() {
    }

    /** Track ranking: time asc, setAt asc, uuid string asc (matches TimingSystem's own comparator). */
    public static final Comparator<Best> TRACK_ORDER = Comparator
            .comparingLong(Best::timeMs)
            .thenComparingLong(Best::setAt)
            .thenComparing(b -> b.uuid().toString());

    /** Lexicographic, more wins: a negative result means {@code a} is better. */
    public static int countback(int[] a, int[] b) {
        int n = Math.max(a.length, b.length);
        for (int i = 0; i < n; i++) {
            int x = i < a.length ? a[i] : 0;
            int y = i < b.length ? b[i] : 0;
            if (x != y) {
                return Integer.compare(y, x);
            }
        }
        return 0;
    }

    public static final Comparator<DriverStanding> DRIVERS = (a, b) -> {
        int c = Integer.compare(b.points(), a.points());
        if (c != 0) return c;
        c = countback(a.countback(), b.countback());
        if (c != 0) return c;
        c = Integer.compare(b.tracksFinished(), a.tracksFinished());
        if (c != 0) return c;
        c = Long.compare(a.lastImprovedAt(), b.lastImprovedAt());
        if (c != 0) return c;
        c = a.name().toLowerCase(Locale.ROOT).compareTo(b.name().toLowerCase(Locale.ROOT));
        if (c != 0) return c;
        return a.uuid().toString().compareTo(b.uuid().toString());
    };

    public static final Comparator<GuildStanding> GUILDS = (a, b) -> {
        int c = Integer.compare(b.points(), a.points());
        if (c != 0) return c;
        c = countback(a.countback(), b.countback());
        if (c != 0) return c;
        c = Integer.compare(b.counted().size(), a.counted().size());
        if (c != 0) return c;
        c = Long.compare(a.lastImprovedAt(), b.lastImprovedAt());
        if (c != 0) return c;
        return a.guild().tag().compareTo(b.guild().tag());
    };
}
