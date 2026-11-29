package com.voqii.slayercup.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Season standings = sums of weekly points, with the §2.7 season tie-breaks. Pure. */
public final class SeasonTable {
    private SeasonTable() {
    }

    /** One cup's final tables, in week order (oldest first). */
    public record WeekResult(long weekId, List<DriverStanding> drivers, List<GuildStanding> guilds) {
    }

    public record SeasonRow(int position, String subject, String name, int points, int wins, int weeks) {
    }

    private static final class Acc {
        String subject;
        String name;
        int points;
        int wins;
        int weeks;
        int[] countback = new int[ScoringEngine.COUNTBACK_POSITIONS];
        Map<Integer, Integer> posByWeek = new HashMap<>(); // week order index -> position

        void add(int weekIdx, int position, int pts, String nm) {
            points += pts;
            weeks++;
            if (position == 1) {
                wins++;
            }
            if (position >= 1 && position <= countback.length) {
                countback[position - 1]++;
            }
            posByWeek.put(weekIdx, position);
            name = nm;
        }
    }

    public static List<SeasonRow> drivers(List<WeekResult> weeks) {
        Map<String, Acc> acc = new LinkedHashMap<>();
        for (int w = 0; w < weeks.size(); w++) {
            for (DriverStanding d : weeks.get(w).drivers()) {
                Acc a = acc.computeIfAbsent(d.uuid().toString(), k -> new Acc());
                a.subject = d.uuid().toString();
                a.add(w, d.position(), d.points(), d.name());
            }
        }
        return rank(acc, weeks.size());
    }

    public static List<SeasonRow> guilds(List<WeekResult> weeks) {
        Map<String, Acc> acc = new LinkedHashMap<>();
        for (int w = 0; w < weeks.size(); w++) {
            for (GuildStanding g : weeks.get(w).guilds()) {
                Acc a = acc.computeIfAbsent(g.guild().tag(), k -> new Acc());
                a.subject = g.guild().tag();
                a.add(w, g.position(), g.points(), g.guild().display());
            }
        }
        return rank(acc, weeks.size());
    }

    private static List<SeasonRow> rank(Map<String, Acc> acc, int weekCount) {
        List<Acc> list = new ArrayList<>(acc.values());
        Comparator<Acc> cmp = (a, b) -> {
            int c = Integer.compare(b.points, a.points);
            if (c != 0) return c;
            c = Integer.compare(b.wins, a.wins);
            if (c != 0) return c;
            c = Tiebreaks.countback(a.countback, b.countback);
            if (c != 0) return c;
            // Better final position in the most recent week where they differ (absent = worst).
            for (int w = weekCount - 1; w >= 0; w--) {
                int pa = a.posByWeek.getOrDefault(w, Integer.MAX_VALUE);
                int pb = b.posByWeek.getOrDefault(w, Integer.MAX_VALUE);
                if (pa != pb) {
                    return Integer.compare(pa, pb);
                }
            }
            c = String.valueOf(a.name).toLowerCase(Locale.ROOT).compareTo(String.valueOf(b.name).toLowerCase(Locale.ROOT));
            if (c != 0) return c;
            return a.subject.compareTo(b.subject);
        };
        list.sort(cmp);
        List<SeasonRow> out = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            Acc a = list.get(i);
            out.add(new SeasonRow(i + 1, a.subject, a.name, a.points, a.wins, a.weeks));
        }
        return out;
    }
}
