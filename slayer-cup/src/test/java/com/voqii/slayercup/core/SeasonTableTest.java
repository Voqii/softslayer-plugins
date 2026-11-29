package com.voqii.slayercup.core;

import com.voqii.slayercup.core.SeasonTable.SeasonRow;
import com.voqii.slayercup.core.SeasonTable.WeekResult;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.voqii.slayercup.core.T.*;
import static org.junit.jupiter.api.Assertions.*;

class SeasonTableTest {
    private static DriverStanding d(int pos, UUID u, int pts) {
        return new DriverStanding(pos, u, nameOf(u), pts, new int[10], 1, 0);
    }

    private static GuildStanding gs(int pos, String tag, int pts) {
        return new GuildStanding(pos, g(tag), pts, List.of(), new int[10], 0);
    }

    private static WeekResult wk(long id, List<DriverStanding> d, List<GuildStanding> g) {
        return new WeekResult(id, d, g);
    }

    @Test
    void sumsAndWins() {
        List<WeekResult> w = List.of(
                wk(1, List.of(d(1, A, 52), d(2, B, 45)), List.of(gs(1, "OJS", 110), gs(2, "NOVA", 74))),
                wk(2, List.of(d(1, B, 60), d(2, A, 40), d(3, C, 10)), List.of(gs(1, "NOVA", 90), gs(2, "OJS", 80))),
                wk(3, List.of(d(1, A, 30)), List.of(gs(1, "OJS", 30))));
        List<SeasonRow> drivers = SeasonTable.drivers(w);
        assertEquals(A.toString(), drivers.get(0).subject());
        assertEquals(122, drivers.get(0).points());
        assertEquals(2, drivers.get(0).wins());
        assertEquals(3, drivers.get(0).weeks());
        assertEquals(105, drivers.get(1).points());
        assertEquals(1, drivers.get(1).wins());
        assertEquals(3, drivers.get(2).position());
        List<SeasonRow> guilds = SeasonTable.guilds(w);
        assertEquals("OJS", guilds.get(0).subject());
        assertEquals(220, guilds.get(0).points());
        assertEquals(164, guilds.get(1).points());
    }

    @Test
    void tieBrokenByWins() {
        List<WeekResult> w = List.of(
                wk(1, List.of(d(1, A, 30), d(2, B, 40)), List.of()), // B more points but 2nd (weird tables are fine)
                wk(2, List.of(d(1, B, 20), d(2, A, 30)), List.of()),
                wk(3, List.of(d(1, A, 10), d(2, B, 10)), List.of()));
        // A 70 / 2 wins, B 70 / 1 win
        List<SeasonRow> r = SeasonTable.drivers(w);
        assertEquals(A.toString(), r.get(0).subject());
    }

    @Test
    void thenCountbackThenLatestWeek() {
        // equal points and wins; A has a P2, B only P3s -> A ahead on countback
        List<WeekResult> cb = List.of(
                wk(1, List.of(d(1, C, 99), d(2, A, 10), d(3, B, 10)), List.of()),
                wk(2, List.of(d(1, C, 99), d(3, A, 10), d(3, B, 10)), List.of()));
        List<SeasonRow> r = SeasonTable.drivers(cb);
        assertEquals(A.toString(), r.get(1).subject());

        // identical countback: the better position in the most recent week wins
        List<WeekResult> latest = new ArrayList<>(List.of(
                wk(1, List.of(d(1, C, 99), d(2, A, 10), d(3, B, 10)), List.of()),
                wk(2, List.of(d(1, C, 99), d(2, B, 10), d(3, A, 10)), List.of())));
        r = SeasonTable.drivers(latest);
        assertEquals(B.toString(), r.get(1).subject());
    }
}
