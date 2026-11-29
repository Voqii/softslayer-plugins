package com.voqii.slayercup.core;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static com.voqii.slayercup.core.T.*;
import static org.junit.jupiter.api.Assertions.*;

class ConstructorsTest {
    private static final GuildRef OJS = g("OJS"), NOVA = g("NOVA");
    private static final UUID F = u("F");

    @Test
    void topThreePerTrack() {
        WeekBests b = new WeekBests();
        b.put(best(1, A, 60000, 1, OJS));   // P1 26
        b.put(best(1, B, 61000, 1, OJS));   // P2 19
        b.put(best(1, C, 62000, 1, NOVA));  // P3 16
        b.put(best(1, D, 63000, 1, OJS));   // P4 13
        b.put(best(1, E, 64000, 1, OJS));   // P5 11 (not counted)
        Standings s = new ScoringEngine(rules()).compute(1, tracks(1), b);
        assertEquals(58, s.guildIndex().get("OJS").points());
        assertEquals(3, s.guildIndex().get("OJS").counted().size());
        assertEquals(16, s.guildIndex().get("NOVA").points());
        assertEquals("OJS", s.guilds().get(0).guild().tag());
    }

    @Test
    void unguildedTakesAPositionButCountsForNobody() {
        WeekBests b = new WeekBests();
        b.put(best(1, A, 60000, 1, OJS));   // P1 26
        b.put(best(1, F, 61000, 1, null));  // P2 19, unguilded
        b.put(best(1, B, 62000, 1, OJS));   // P3 16
        b.put(best(1, D, 63000, 1, OJS));   // P4 13
        Standings s = new ScoringEngine(rules()).compute(1, tracks(1), b);
        assertEquals(55, s.guildIndex().get("OJS").points());
        assertEquals(1, s.guilds().size());
        assertEquals(19, s.driverIndex().get(F).points());
    }

    @Test
    void sumOverTwoTracks() {
        WeekBests b = new WeekBests();
        b.put(best(1, A, 60000, 1, OJS));   // 26
        b.put(best(2, B, 60000, 1, OJS));   // 26
        b.put(best(2, C, 61000, 1, NOVA));  // 19
        Standings s = new ScoringEngine(rules()).compute(1, tracks(1, 2), b);
        assertEquals(52, s.guildIndex().get("OJS").points());
        assertEquals(19, s.guildIndex().get("NOVA").points());
    }

    @Test
    void topDriversOne() {
        WeekBests b = new WeekBests();
        b.put(best(1, A, 60000, 1, OJS));
        b.put(best(1, B, 61000, 1, OJS));
        b.put(best(2, B, 60000, 1, OJS));
        b.put(best(2, A, 61000, 1, OJS));
        Standings s = new ScoringEngine(rules(1)).compute(1, tracks(1, 2), b);
        assertEquals(52, s.guildIndex().get("OJS").points());
    }

    @Test
    void bestKeepsTheGuildItWasSetUnder() {
        WeekBests b = new WeekBests();
        b.put(best(1, A, 60000, 1, OJS));  // set while in OJS
        b.put(best(2, A, 60000, 5, NOVA)); // later joined NOVA, set this one there
        Standings s = new ScoringEngine(rules()).compute(1, tracks(1, 2), b);
        assertEquals(26, s.guildIndex().get("OJS").points());
        assertEquals(26, s.guildIndex().get("NOVA").points());
        assertEquals(52, s.driverIndex().get(A).points());
    }
}
