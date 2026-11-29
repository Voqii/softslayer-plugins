package com.voqii.slayercup.store;

import com.google.gson.JsonParser;
import com.voqii.slayercup.core.Best;
import com.voqii.slayercup.core.GuildRef;
import com.voqii.slayercup.core.Source;
import com.voqii.slayercup.week.WeekCloser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class CupStoreTest {
    @TempDir
    Path dir;
    CupStore store;

    static final UUID A = UUID.nameUUIDFromBytes("A".getBytes(StandardCharsets.UTF_8));
    static final UUID B = UUID.nameUUIDFromBytes("B".getBytes(StandardCharsets.UTF_8));
    static final UUID C = UUID.nameUUIDFromBytes("C".getBytes(StandardCharsets.UTF_8));
    static final String RULES = new RulesJson(new int[]{25, 18, 15, 12, 10, 8, 6, 4, 2, 1}, 1, 3, 5000, Map.of()).encode();

    @BeforeEach
    void open() throws Exception {
        Logger quiet = Logger.getLogger("CupStoreTest");
        quiet.setUseParentHandlers(false);
        store = new CupStore(new File(dir.toFile(), "cup.db"), quiet);
        store.open();
    }

    @AfterEach
    void close() {
        store.close(5);
    }

    static WeekRow week(long index, int attempt, int season) {
        return new WeekRow(0, index, attempt, "2026-11-0" + (2 + index), season, (int) index + 1, "UTC",
                1000 + index * 604800, null, 1000 + (index + 1) * 604800, RULES, "OPEN", null, null, null);
    }

    static long count(Connection c, String sql) throws SQLException {
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    @Test
    void schemaIsIdempotent() throws Exception {
        store.submit(Schema::create).get();
        store.submit(Schema::create).get();
        assertEquals("1", store.call(Rows::meta).get().get("schema_version"));
    }

    @Test
    void writesVisibleAfterFlush() throws Exception {
        store.submit(c -> Rows.setMeta(c, "clock_offset_s", "3600"));
        store.flush();
        assertEquals("3600", store.call(Rows::meta).get().get("clock_offset_s"));
        assertEquals(0, store.queueDepth());
    }

    @Test
    void secondOpenWeekViolatesIndex() throws Exception {
        store.call(c -> Rows.insertWeek(c, week(0, 0, 1))).get();
        ExecutionException ex = assertThrows(ExecutionException.class,
                () -> store.call(c -> Rows.insertWeek(c, week(1, 0, 1))).get());
        assertTrue(ex.getCause().getMessage().toUpperCase().contains("UNIQUE"), ex.getCause().getMessage());
    }

    private long seedWeek() throws Exception {
        return store.call(c -> {
            long id = Rows.insertWeek(c, week(0, 0, 1));
            Rows.replaceTracks(c, id, List.of(new TrackRow(1, 11, "alpha", "Alpha", false, "manual"),
                    new TrackRow(2, 12, "bravo", "Bravo", true, "manual")));
            GuildRef ojs = new GuildRef("OJS", "OJS");
            Rows.upsertBests(c, id, List.of(
                    new Best(11, A, "Ace", 60000, 2000, 2000L, ojs, 1, Source.LIVE, false),
                    new Best(11, B, "Bo", 61000, 2001, 2001L, ojs, 2, Source.LIVE, false),
                    new Best(11, C, "Cal", 59000, 2002, 2002L, null, 3, Source.LIVE, false),
                    new Best(12, B, "Bo", 45000, 2003, 2003L, ojs, 4, Source.LIVE, false)));
            Rows.upsertPlayer(c, new Rows.PlayerRow(A, "Ace", true, null));
            return id;
        }).get();
    }

    private static WeekCloser.RewardSpec spec() {
        return new WeekCloser.RewardSpec(
                Map.of(1, List.of("say CUPREWARD {kind} {position} {player}"), 2, List.of("say CUPREWARD {kind} {position} {player}")),
                Map.of(1, List.of("say CUPREWARD {kind} {position} {player}")), "drivers");
    }

    private static WeekCloser.NextWeek next() {
        return new WeekCloser.NextWeek(week(1, 0, 1), List.of(new TrackRow(1, 13, "charlie", "Charlie", false, "rotation")));
    }

    @Test
    void closeStepsAreIdempotent() throws Exception {
        long id = seedWeek();
        store.call(c -> {
            WeekCloser.stepBeginClose(c, id, "forced", 9999);
            WeekRow w = Rows.week(c, id);
            for (int i = 0; i < 2; i++) {
                var s = WeekCloser.stepWriteResults(c, id);
                WeekCloser.stepSeasonPoints(c, 1);
                WeekCloser.stepRewards(c, w, s, spec(), Map.of(), 9999);
                WeekCloser.stepCloseAndOpen(c, id, next());
                if (i == 0) {
                    assertEquals(3 + 1 + 4, count(c, "SELECT COUNT(*) FROM cup_result WHERE week_id=" + id)); // 3 drivers, 1 guild, 4 track rows
                }
            }
            assertEquals(3 + 1 + 4, count(c, "SELECT COUNT(*) FROM cup_result WHERE week_id=" + id));
            assertEquals(1, count(c, "SELECT COUNT(*) FROM cup_week WHERE status='OPEN'"));
            assertEquals("CLOSED", Rows.week(c, id).status());
            assertEquals("forced", Rows.week(c, id).closeReason());
            assertEquals(0, count(c, "SELECT COUNT(*) FROM (SELECT scope, kind, uuid, command, COUNT(*) n FROM cup_reward_log GROUP BY 1,2,3,4) WHERE n > 1"));
            // drivers P1 Bo (19+26=45), P2 Cal 26; constructors P1 OJS -> its counted drivers Ace and Bo
            List<Rows.RewardRow> rows = Rows.rewards(c, "ORDER BY kind, position, command");
            assertEquals(4, rows.size(), rows.toString());
            assertTrue(rows.stream().anyMatch(r -> r.command().equals("say CUPREWARD weekly-drivers 1 Bo")));
            assertTrue(rows.stream().anyMatch(r -> r.command().equals("say CUPREWARD weekly-drivers 2 Cal")));
            assertEquals(2, rows.stream().filter(r -> r.kind().equals("weekly-constructors")).count());
            return null;
        }).get();
    }

    @Test
    void resumeFromClosing() throws Exception {
        long id = seedWeek();
        WeekCloser.Outcome partial = store.call(c -> WeekCloser.run(c,
                new WeekCloser.CloseJob(id, "scheduled", 9999, next(), true, spec(), WeekCloser.RewardSpec.none(), Map.of(), true))).get();
        assertTrue(partial.partial());
        assertEquals("CLOSING", partial.closed().status());
        WeekCloser.Outcome done = store.call(c -> WeekCloser.run(c,
                new WeekCloser.CloseJob(id, null, 10000, next(), true, spec(), WeekCloser.RewardSpec.none(), Map.of(), false))).get();
        assertEquals("CLOSED", done.closed().status());
        assertEquals("scheduled", done.closed().closeReason());
        assertNotNull(done.opened());
        assertEquals(1, done.opened().calendarIndex());
        assertEquals("charlie", done.openedTracks().get(0).commandName());
        assertEquals(4, done.pending().size());
        assertEquals(1, (long) store.call(c -> count(c, "SELECT COUNT(*) FROM cup_week WHERE status='OPEN'")).get());
        assertEquals(1, (long) store.call(c -> count(c, "SELECT COUNT(*) FROM cup_week WHERE status IN ('OPEN','CLOSING')")).get());
    }

    @Test
    void seasonChangeClosesSeasonOnce() throws Exception {
        long id = seedWeek();
        WeekCloser.NextWeek nextSeason = new WeekCloser.NextWeek(week(4, 0, 2), List.of());
        WeekCloser.Outcome o = store.call(c -> WeekCloser.run(c,
                new WeekCloser.CloseJob(id, "scheduled", 9999, nextSeason, true, spec(), spec(), Map.of(), false))).get();
        assertNotNull(o.seasonClosed());
        assertEquals(1, o.seasonClosed().season());
        assertEquals("CLOSED", store.call(c -> Rows.seasonStatus(c, 1)).get());
        assertNull(store.call(c -> WeekCloser.closeSeason(c, 1, true, spec(), 10000)).get(), "second close is a no-op");
        long seasonRows = store.call(c -> count(c, "SELECT COUNT(*) FROM cup_reward_log WHERE scope='season:1'")).get();
        assertEquals(4, seasonRows);
    }

    @Test
    void noticeUpsertMergesPassers() throws Exception {
        store.call(c -> {
            for (String p : new String[]{"Ace", "Bo", "Ace", "Cal", "Dee"}) {
                Rows.upsertNotice(c, A, 1, 11, p, 210, 5, "Alpha", "alpha", 100);
            }
            List<Rows.NoticeRow> n = Rows.notices(c, A);
            assertEquals(1, n.size());
            var o = JsonParser.parseString(n.get(0).payload()).getAsJsonObject();
            var passers = o.getAsJsonArray("passers");
            assertEquals(3, passers.size());
            assertEquals("Dee", passers.get(0).getAsString());
            assertEquals("Cal", passers.get(1).getAsString());
            assertEquals("Ace", passers.get(2).getAsString());
            assertEquals(5, o.get("newPos").getAsInt());
            assertEquals(Set.of(A), Rows.pendingNoticeUuids(c));
            Rows.markNoticesDelivered(c, A);
            assertTrue(Rows.notices(c, A).isEmpty());
            return null;
        }).get();
    }

    private static final class Set {
        static <T> java.util.Set<T> of(T t) {
            return java.util.Set.of(t);
        }
    }
}
