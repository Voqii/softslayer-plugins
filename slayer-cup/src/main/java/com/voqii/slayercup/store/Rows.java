package com.voqii.slayercup.store;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.voqii.slayercup.core.Best;
import com.voqii.slayercup.core.DriverStanding;
import com.voqii.slayercup.core.GuildRef;
import com.voqii.slayercup.core.GuildStanding;
import com.voqii.slayercup.core.ScoringEngine;
import com.voqii.slayercup.core.SeasonTable;
import com.voqii.slayercup.core.Source;
import com.voqii.slayercup.core.Standings;
import com.voqii.slayercup.core.TrackBoard;
import com.voqii.slayercup.core.TrackEntry;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Row mappers and queries. Every method runs on the DB thread with the store's connection. */
public final class Rows {
    private Rows() {
    }

    public record SnapshotRow(UUID uuid, String tag, String display, long joinDateMs, boolean verified) {
    }

    public record VoidRow(UUID uuid, int trackId, String by, String reason, long at) {
    }

    public record RunLogRow(long id, long weekId, int trackId, UUID uuid, String name, long timeMs, long at,
                            String guildTag, Integer tsFinishId, String source, String result) {
    }

    public record ResultRow(long weekId, String kind, int trackId, int position, String subject, String name,
                            int points, Long timeMs) {
    }

    public record RewardRow(String scope, String kind, int position, UUID uuid, String command, String status, long at) {
    }

    public record NoticeRow(UUID uuid, long weekId, int trackId, String payload, long createdAt, boolean delivered) {
    }

    public record PlayerRow(UUID uuid, String name, boolean notifyOn, Long lastSeenWeek) {
    }

    // ------------------------------------------------------------------ helpers

    private static void setLong(PreparedStatement ps, int i, Long v) throws SQLException {
        if (v == null) ps.setNull(i, Types.INTEGER);
        else ps.setLong(i, v);
    }

    private static void setInt(PreparedStatement ps, int i, Integer v) throws SQLException {
        if (v == null) ps.setNull(i, Types.INTEGER);
        else ps.setInt(i, v);
    }

    private static Long getLong(ResultSet rs, String col) throws SQLException {
        long v = rs.getLong(col);
        return rs.wasNull() ? null : v;
    }

    private static Integer getInt(ResultSet rs, String col) throws SQLException {
        int v = rs.getInt(col);
        return rs.wasNull() ? null : v;
    }

    // ------------------------------------------------------------------ meta

    public static Map<String, String> meta(Connection c) throws SQLException {
        Map<String, String> m = new HashMap<>();
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT key, value FROM cup_meta")) {
            while (rs.next()) m.put(rs.getString(1), rs.getString(2));
        }
        return m;
    }

    public static void setMeta(Connection c, String key, String value) throws SQLException {
        if (value == null) {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM cup_meta WHERE key=?")) {
                ps.setString(1, key);
                ps.executeUpdate();
            }
            return;
        }
        try (PreparedStatement ps = c.prepareStatement("INSERT OR REPLACE INTO cup_meta(key, value) VALUES (?, ?)")) {
            ps.setString(1, key);
            ps.setString(2, value);
            ps.executeUpdate();
        }
    }

    // ------------------------------------------------------------------ weeks

    private static WeekRow week(ResultSet rs) throws SQLException {
        return new WeekRow(rs.getLong("week_id"), rs.getLong("calendar_index"), rs.getInt("attempt"),
                rs.getString("label"), rs.getInt("season"), rs.getInt("week_in_season"), rs.getString("zone"),
                rs.getLong("starts_at"), getLong(rs, "freeze_at"), rs.getLong("ends_at"), rs.getString("rules_json"),
                rs.getString("status"), getLong(rs, "frozen_at"), getLong(rs, "closed_at"), rs.getString("close_reason"));
    }

    public static long insertWeek(Connection c, WeekRow w) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO cup_week (calendar_index, attempt, label, season, week_in_season, zone, starts_at,
                  freeze_at, ends_at, rules_json, status, frozen_at, closed_at, close_reason)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)""", Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, w.calendarIndex());
            ps.setInt(2, w.attempt());
            ps.setString(3, w.label());
            ps.setInt(4, w.season());
            ps.setInt(5, w.weekInSeason());
            ps.setString(6, w.zone());
            ps.setLong(7, w.startsAt());
            setLong(ps, 8, w.freezeAt());
            ps.setLong(9, w.endsAt());
            ps.setString(10, w.rulesJson());
            ps.setString(11, w.status());
            setLong(ps, 12, w.frozenAt());
            setLong(ps, 13, w.closedAt());
            ps.setString(14, w.closeReason());
            ps.executeUpdate();
            try (ResultSet k = ps.getGeneratedKeys()) {
                k.next();
                return k.getLong(1);
            }
        }
    }

    public static List<WeekRow> weeks(Connection c, String where, Object... args) throws SQLException {
        List<WeekRow> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT * FROM cup_week " + where)) {
            for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(week(rs));
            }
        }
        return out;
    }

    public static WeekRow week(Connection c, long weekId) throws SQLException {
        List<WeekRow> l = weeks(c, "WHERE week_id=?", weekId);
        return l.isEmpty() ? null : l.get(0);
    }

    public static void setWeekStatus(Connection c, long weekId, String status, Long closedAt, String reason) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE cup_week SET status=?, closed_at=COALESCE(?, closed_at), close_reason=COALESCE(?, close_reason) WHERE week_id=?")) {
            ps.setString(1, status);
            setLong(ps, 2, closedAt);
            ps.setString(3, reason);
            ps.setLong(4, weekId);
            ps.executeUpdate();
        }
    }

    // ------------------------------------------------------------------ tracks

    public static void replaceTracks(Connection c, long weekId, List<TrackRow> tracks) throws SQLException {
        try (PreparedStatement del = c.prepareStatement("DELETE FROM cup_week_track WHERE week_id=?")) {
            del.setLong(1, weekId);
            del.executeUpdate();
        }
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO cup_week_track (week_id, slot, track_id, command_name, display_name, easy, source) VALUES (?,?,?,?,?,?,?)")) {
            for (TrackRow t : tracks) {
                ps.setLong(1, weekId);
                ps.setInt(2, t.slot());
                ps.setInt(3, t.trackId());
                ps.setString(4, t.commandName());
                ps.setString(5, t.displayName());
                ps.setInt(6, t.easy() ? 1 : 0);
                ps.setString(7, t.source());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    public static List<TrackRow> tracks(Connection c, long weekId) throws SQLException {
        List<TrackRow> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT * FROM cup_week_track WHERE week_id=? ORDER BY slot")) {
            ps.setLong(1, weekId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new TrackRow(rs.getInt("slot"), rs.getInt("track_id"), rs.getString("command_name"),
                            rs.getString("display_name"), rs.getInt("easy") != 0, rs.getString("source")));
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ bests

    public static void upsertBest(Connection c, long weekId, Best b) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT OR REPLACE INTO cup_best (week_id, track_id, uuid, name, time_ms, set_at, ts_date, guild_tag,
                  guild_display, ts_finish_id, source, voided) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)""")) {
            bindBest(ps, weekId, b);
            ps.executeUpdate();
        }
    }

    public static void upsertBests(Connection c, long weekId, List<Best> bests) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT OR REPLACE INTO cup_best (week_id, track_id, uuid, name, time_ms, set_at, ts_date, guild_tag,
                  guild_display, ts_finish_id, source, voided) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)""")) {
            for (Best b : bests) {
                bindBest(ps, weekId, b);
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private static void bindBest(PreparedStatement ps, long weekId, Best b) throws SQLException {
        ps.setLong(1, weekId);
        ps.setInt(2, b.trackId());
        ps.setString(3, b.uuid().toString());
        ps.setString(4, b.name());
        ps.setLong(5, b.timeMs());
        ps.setLong(6, b.setAt());
        setLong(ps, 7, b.tsDate());
        ps.setString(8, b.guild() == null ? null : b.guild().tag());
        ps.setString(9, b.guild() == null ? null : b.guild().display());
        setInt(ps, 10, b.tsFinishId());
        ps.setString(11, b.source().name());
        ps.setInt(12, b.voided() ? 1 : 0);
    }

    public static List<Best> bests(Connection c, long weekId) throws SQLException {
        List<Best> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT * FROM cup_best WHERE week_id=?")) {
            ps.setLong(1, weekId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String tag = rs.getString("guild_tag");
                    out.add(new Best(rs.getInt("track_id"), UUID.fromString(rs.getString("uuid")), rs.getString("name"),
                            rs.getLong("time_ms"), rs.getLong("set_at"), getLong(rs, "ts_date"),
                            tag == null ? null : new GuildRef(tag, rs.getString("guild_display")),
                            getInt(rs, "ts_finish_id"), Source.valueOf(rs.getString("source")), rs.getInt("voided") != 0));
                }
            }
        }
        return out;
    }

    public static void setBestVoided(Connection c, long weekId, UUID uuid, int trackIdOrZero, boolean voided) throws SQLException {
        String sql = "UPDATE cup_best SET voided=? WHERE week_id=? AND uuid=?" + (trackIdOrZero == 0 ? "" : " AND track_id=?");
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, voided ? 1 : 0);
            ps.setLong(2, weekId);
            ps.setString(3, uuid.toString());
            if (trackIdOrZero != 0) ps.setInt(4, trackIdOrZero);
            ps.executeUpdate();
        }
    }

    // ------------------------------------------------------------------ run log

    public static void insertRunLog(Connection c, long weekId, int trackId, UUID uuid, String name, long timeMs, long at,
                                    String guildTag, Integer tsFinishId, String source, String result) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO cup_run_log (week_id, track_id, uuid, name, time_ms, at, guild_tag, ts_finish_id, source, result)
                VALUES (?,?,?,?,?,?,?,?,?,?)""")) {
            ps.setLong(1, weekId);
            ps.setInt(2, trackId);
            ps.setString(3, uuid.toString());
            ps.setString(4, name);
            ps.setLong(5, timeMs);
            ps.setLong(6, at);
            ps.setString(7, guildTag);
            setInt(ps, 8, tsFinishId);
            ps.setString(9, source);
            ps.setString(10, result);
            ps.executeUpdate();
        }
    }

    public static List<RunLogRow> audit(Connection c, UUID uuid, Integer trackId, int limit) throws SQLException {
        List<RunLogRow> out = new ArrayList<>();
        String sql = "SELECT * FROM cup_run_log WHERE uuid=?" + (trackId == null ? "" : " AND track_id=?") + " ORDER BY id DESC LIMIT ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            int i = 1;
            ps.setString(i++, uuid.toString());
            if (trackId != null) ps.setInt(i++, trackId);
            ps.setInt(i, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new RunLogRow(rs.getLong("id"), rs.getLong("week_id"), rs.getInt("track_id"),
                            UUID.fromString(rs.getString("uuid")), rs.getString("name"), rs.getLong("time_ms"),
                            rs.getLong("at"), rs.getString("guild_tag"), getInt(rs, "ts_finish_id"),
                            rs.getString("source"), rs.getString("result")));
                }
            }
        }
        return out;
    }

    /** TimingSystem finish ids this cup rejected (voided, below floor, excluded): backfill never re-adds them. */
    public static Set<Integer> rejectedFinishIds(Connection c, long weekId) throws SQLException {
        Set<Integer> out = new HashSet<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT ts_finish_id FROM cup_run_log WHERE week_id=? AND ts_finish_id IS NOT NULL AND result IN ('VOIDED','BELOW_FLOOR','EXCLUDED','CLOSED')")) {
            ps.setLong(1, weekId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(rs.getInt(1));
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ snapshot

    public static void insertSnapshot(Connection c, long weekId, List<SnapshotRow> rows, long frozenAt) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT OR REPLACE INTO cup_guild_snapshot (week_id, uuid, guild_tag, guild_display, join_date_ms, verified)
                VALUES (?,?,?,?,?,?)""")) {
            for (SnapshotRow r : rows) {
                ps.setLong(1, weekId);
                ps.setString(2, r.uuid().toString());
                ps.setString(3, r.tag());
                ps.setString(4, r.display());
                ps.setLong(5, r.joinDateMs());
                ps.setInt(6, r.verified() ? 1 : 0);
                ps.addBatch();
            }
            ps.executeBatch();
        }
        try (PreparedStatement ps = c.prepareStatement("UPDATE cup_week SET frozen_at=? WHERE week_id=?")) {
            ps.setLong(1, frozenAt);
            ps.setLong(2, weekId);
            ps.executeUpdate();
        }
    }

    public static List<SnapshotRow> snapshot(Connection c, long weekId) throws SQLException {
        List<SnapshotRow> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT * FROM cup_guild_snapshot WHERE week_id=?")) {
            ps.setLong(1, weekId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new SnapshotRow(UUID.fromString(rs.getString("uuid")), rs.getString("guild_tag"),
                            rs.getString("guild_display"), rs.getLong("join_date_ms"), rs.getInt("verified") != 0));
                }
            }
        }
        return out;
    }

    /** Tag rename for the open cup and the current season (archived weeks keep the old text). */
    public static void renameGuild(Connection c, long weekId, int season, String oldTag, String newTag, String newDisplay) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE cup_best SET guild_tag=?, guild_display=? WHERE week_id=? AND guild_tag=?")) {
            ps.setString(1, newTag);
            ps.setString(2, newDisplay);
            ps.setLong(3, weekId);
            ps.setString(4, oldTag);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = c.prepareStatement("UPDATE cup_guild_snapshot SET guild_tag=?, guild_display=? WHERE week_id=? AND guild_tag=?")) {
            ps.setString(1, newTag);
            ps.setString(2, newDisplay);
            ps.setLong(3, weekId);
            ps.setString(4, oldTag);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE OR REPLACE cup_season_points SET subject=?, name=? WHERE season=? AND kind='GUILD' AND subject=?")) {
            ps.setString(1, newTag);
            ps.setString(2, newDisplay);
            ps.setInt(3, season);
            ps.setString(4, oldTag);
            ps.executeUpdate();
        }
    }

    // ------------------------------------------------------------------ voids

    public static void insertVoid(Connection c, long weekId, UUID uuid, int trackIdOrZero, String by, String reason, long at) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT OR REPLACE INTO cup_void (week_id, uuid, track_id, by_name, reason, at) VALUES (?,?,?,?,?,?)")) {
            ps.setLong(1, weekId);
            ps.setString(2, uuid.toString());
            ps.setInt(3, trackIdOrZero);
            ps.setString(4, by);
            ps.setString(5, reason);
            ps.setLong(6, at);
            ps.executeUpdate();
        }
    }

    public static void deleteVoid(Connection c, long weekId, UUID uuid, int trackIdOrZero) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM cup_void WHERE week_id=? AND uuid=? AND track_id=?")) {
            ps.setLong(1, weekId);
            ps.setString(2, uuid.toString());
            ps.setInt(3, trackIdOrZero);
            ps.executeUpdate();
        }
    }

    public static List<VoidRow> voids(Connection c, long weekId) throws SQLException {
        List<VoidRow> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT * FROM cup_void WHERE week_id=?")) {
            ps.setLong(1, weekId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new VoidRow(UUID.fromString(rs.getString("uuid")), rs.getInt("track_id"),
                            rs.getString("by_name"), rs.getString("reason"), rs.getLong("at")));
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ results

    /** Step 2 of the close: replaces the week's archived results with {@code s}. */
    public static void replaceResults(Connection c, long weekId, Standings s) throws SQLException {
        try (PreparedStatement del = c.prepareStatement("DELETE FROM cup_result WHERE week_id=?")) {
            del.setLong(1, weekId);
            del.executeUpdate();
        }
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO cup_result (week_id, kind, track_id, position, subject, name, points, time_ms)
                VALUES (?,?,?,?,?,?,?,?)""")) {
            for (DriverStanding d : s.drivers()) {
                bindResult(ps, weekId, "DRIVER", 0, d.position(), d.uuid().toString(), d.name(), d.points(), null);
            }
            for (GuildStanding g : s.guilds()) {
                bindResult(ps, weekId, "GUILD", 0, g.position(), g.guild().tag(), g.guild().display(), g.points(), null);
            }
            for (TrackBoard b : s.tracks()) {
                for (TrackEntry e : b.entries()) {
                    bindResult(ps, weekId, "TRACK", b.trackId(), e.position(), e.uuid().toString(), e.name(), e.points(), e.timeMs());
                }
            }
            ps.executeBatch();
        }
    }

    private static void bindResult(PreparedStatement ps, long weekId, String kind, int trackId, int pos, String subject,
                                   String name, int points, Long time) throws SQLException {
        ps.setLong(1, weekId);
        ps.setString(2, kind);
        ps.setInt(3, trackId);
        ps.setInt(4, pos);
        ps.setString(5, subject);
        ps.setString(6, name == null ? subject : name);
        ps.setInt(7, points);
        setLong(ps, 8, time);
        ps.addBatch();
    }

    public static List<ResultRow> results(Connection c, long weekId) throws SQLException {
        List<ResultRow> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT * FROM cup_result WHERE week_id=? ORDER BY kind, track_id, position")) {
            ps.setLong(1, weekId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new ResultRow(rs.getLong("week_id"), rs.getString("kind"), rs.getInt("track_id"),
                            rs.getInt("position"), rs.getString("subject"), rs.getString("name"), rs.getInt("points"),
                            getLong(rs, "time_ms")));
                }
            }
        }
        return out;
    }

    /** Archived results as a season input (only positions, subjects, names and points are needed). */
    public static SeasonTable.WeekResult weekResult(long weekId, List<ResultRow> rows) {
        List<DriverStanding> d = new ArrayList<>();
        List<GuildStanding> g = new ArrayList<>();
        for (ResultRow r : rows) {
            if (r.kind().equals("DRIVER")) {
                d.add(new DriverStanding(r.position(), UUID.fromString(r.subject()), r.name(), r.points(),
                        new int[ScoringEngine.COUNTBACK_POSITIONS], 0, 0));
            } else if (r.kind().equals("GUILD")) {
                g.add(new GuildStanding(r.position(), new GuildRef(r.subject(), r.name()), r.points(), List.of(),
                        new int[ScoringEngine.COUNTBACK_POSITIONS], 0));
            }
        }
        return new SeasonTable.WeekResult(weekId, d, g);
    }

    /** Results of every CLOSED cup of {@code season}, oldest first. */
    public static List<SeasonTable.WeekResult> seasonResults(Connection c, int season) throws SQLException {
        List<SeasonTable.WeekResult> out = new ArrayList<>();
        for (WeekRow w : weeks(c, "WHERE season=? AND status='CLOSED' ORDER BY week_id", season)) {
            out.add(weekResult(w.weekId(), results(c, w.weekId())));
        }
        return out;
    }

    /** Step 3: rebuilds the derived {@code cup_season_points} cache of one season. */
    public static void rebuildSeasonPoints(Connection c, int season) throws SQLException {
        List<SeasonTable.WeekResult> weeks = new ArrayList<>();
        // CLOSED weeks plus a week that is mid-close (CLOSING with results written).
        for (WeekRow w : weeks(c, "WHERE season=? AND status IN ('CLOSED','CLOSING') ORDER BY week_id", season)) {
            weeks.add(weekResult(w.weekId(), results(c, w.weekId())));
        }
        try (PreparedStatement del = c.prepareStatement("DELETE FROM cup_season_points WHERE season=?")) {
            del.setInt(1, season);
            del.executeUpdate();
        }
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO cup_season_points (season, kind, subject, name, points, wins, weeks) VALUES (?,?,?,?,?,?,?)")) {
            for (SeasonTable.SeasonRow r : SeasonTable.drivers(weeks)) {
                bindSeason(ps, season, "DRIVER", r);
            }
            for (SeasonTable.SeasonRow r : SeasonTable.guilds(weeks)) {
                bindSeason(ps, season, "GUILD", r);
            }
            ps.executeBatch();
        }
        try (PreparedStatement ps = c.prepareStatement("INSERT OR IGNORE INTO cup_season (season, status) VALUES (?, 'OPEN')")) {
            ps.setInt(1, season);
            ps.executeUpdate();
        }
    }

    private static void bindSeason(PreparedStatement ps, int season, String kind, SeasonTable.SeasonRow r) throws SQLException {
        ps.setInt(1, season);
        ps.setString(2, kind);
        ps.setString(3, r.subject());
        ps.setString(4, r.name() == null ? r.subject() : r.name());
        ps.setInt(5, r.points());
        ps.setInt(6, r.wins());
        ps.setInt(7, r.weeks());
        ps.addBatch();
    }

    public static String seasonStatus(Connection c, int season) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT status FROM cup_season WHERE season=?")) {
            ps.setInt(1, season);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    public static void closeSeason(Connection c, int season, long at) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("INSERT OR REPLACE INTO cup_season (season, status, closed_at) VALUES (?, 'CLOSED', ?)")) {
            ps.setInt(1, season);
            ps.setLong(2, at);
            ps.executeUpdate();
        }
    }

    // ------------------------------------------------------------------ rewards

    /** INSERT OR IGNORE: the primary key (scope, kind, uuid, command) stops double grants. */
    public static int insertRewardIgnore(Connection c, RewardRow r) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT OR IGNORE INTO cup_reward_log (scope, kind, position, uuid, command, status, at) VALUES (?,?,?,?,?,?,?)")) {
            ps.setString(1, r.scope());
            ps.setString(2, r.kind());
            ps.setInt(3, r.position());
            ps.setString(4, r.uuid().toString());
            ps.setString(5, r.command());
            ps.setString(6, r.status());
            ps.setLong(7, r.at());
            return ps.executeUpdate();
        }
    }

    public static List<RewardRow> rewards(Connection c, String where, Object... args) throws SQLException {
        List<RewardRow> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT * FROM cup_reward_log " + where)) {
            for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new RewardRow(rs.getString("scope"), rs.getString("kind"), rs.getInt("position"),
                            UUID.fromString(rs.getString("uuid")), rs.getString("command"), rs.getString("status"),
                            rs.getLong("at")));
                }
            }
        }
        return out;
    }

    public static void setRewardStatus(Connection c, RewardRow r, String status, long at) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE cup_reward_log SET status=?, at=? WHERE scope=? AND kind=? AND uuid=? AND command=?")) {
            ps.setString(1, status);
            ps.setLong(2, at);
            ps.setString(3, r.scope());
            ps.setString(4, r.kind());
            ps.setString(5, r.uuid().toString());
            ps.setString(6, r.command());
            ps.executeUpdate();
        }
    }

    // ------------------------------------------------------------------ notices

    /** Upserts a queued passed notice; passers accumulate (most recent first, max 3). */
    public static void upsertNotice(Connection c, UUID uuid, long weekId, int trackId, String passer, long deltaMs,
                                    int newPos, String trackName, String trackCmd, long now) throws SQLException {
        JsonObject o = null;
        try (PreparedStatement ps = c.prepareStatement("SELECT payload, delivered FROM cup_notice WHERE uuid=? AND week_id=? AND track_id=?")) {
            ps.setString(1, uuid.toString());
            ps.setLong(2, weekId);
            ps.setInt(3, trackId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && rs.getInt(2) == 0) {
                    o = JsonParser.parseString(rs.getString(1)).getAsJsonObject();
                }
            }
        }
        List<String> passers = new ArrayList<>();
        passers.add(passer);
        if (o != null && o.has("passers")) {
            for (JsonElement e : o.getAsJsonArray("passers")) {
                String n = e.getAsString();
                if (!passers.contains(n) && passers.size() < 3) {
                    passers.add(n);
                }
            }
        }
        JsonObject p = new JsonObject();
        JsonArray arr = new JsonArray();
        passers.forEach(arr::add);
        p.add("passers", arr);
        p.addProperty("deltaMs", deltaMs);
        p.addProperty("newPos", newPos);
        p.addProperty("trackName", trackName);
        p.addProperty("trackCmd", trackCmd);
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT OR REPLACE INTO cup_notice (uuid, week_id, track_id, payload, created_at, delivered) VALUES (?,?,?,?,?,0)")) {
            ps.setString(1, uuid.toString());
            ps.setLong(2, weekId);
            ps.setInt(3, trackId);
            ps.setString(4, p.toString());
            ps.setLong(5, now);
            ps.executeUpdate();
        }
    }

    public static List<NoticeRow> notices(Connection c, UUID uuid) throws SQLException {
        List<NoticeRow> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT * FROM cup_notice WHERE uuid=? AND delivered=0 ORDER BY created_at DESC")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new NoticeRow(UUID.fromString(rs.getString("uuid")), rs.getLong("week_id"),
                            rs.getInt("track_id"), rs.getString("payload"), rs.getLong("created_at"), false));
                }
            }
        }
        return out;
    }

    public static void markNoticesDelivered(Connection c, UUID uuid) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE cup_notice SET delivered=1 WHERE uuid=? AND delivered=0")) {
            ps.setString(1, uuid.toString());
            ps.executeUpdate();
        }
    }

    public static Set<UUID> pendingNoticeUuids(Connection c) throws SQLException {
        Set<UUID> out = new HashSet<>();
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT DISTINCT uuid FROM cup_notice WHERE delivered=0")) {
            while (rs.next()) out.add(UUID.fromString(rs.getString(1)));
        }
        return out;
    }

    public static int purgeNotices(Connection c, long olderThan) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM cup_notice WHERE created_at < ?")) {
            ps.setLong(1, olderThan);
            return ps.executeUpdate();
        }
    }

    // ------------------------------------------------------------------ players

    public static Map<UUID, PlayerRow> players(Connection c) throws SQLException {
        Map<UUID, PlayerRow> out = new LinkedHashMap<>();
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT * FROM cup_player")) {
            while (rs.next()) {
                UUID u = UUID.fromString(rs.getString("uuid"));
                out.put(u, new PlayerRow(u, rs.getString("name"), rs.getInt("notify") != 0, getLong(rs, "last_seen_week")));
            }
        }
        return out;
    }

    public static void upsertPlayer(Connection c, PlayerRow p) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT OR REPLACE INTO cup_player (uuid, name, notify, last_seen_week) VALUES (?,?,?,?)")) {
            ps.setString(1, p.uuid().toString());
            ps.setString(2, p.name());
            ps.setInt(3, p.notifyOn() ? 1 : 0);
            setLong(ps, 4, p.lastSeenWeek());
            ps.executeUpdate();
        }
    }
}
