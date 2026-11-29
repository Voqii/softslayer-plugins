package com.voqii.slayercup.week;

import com.voqii.slayercup.core.Best;
import com.voqii.slayercup.core.DriverStanding;
import com.voqii.slayercup.core.FeaturedTrack;
import com.voqii.slayercup.core.GuildContribution;
import com.voqii.slayercup.core.GuildStanding;
import com.voqii.slayercup.core.ScoringEngine;
import com.voqii.slayercup.core.SeasonTable;
import com.voqii.slayercup.core.Standings;
import com.voqii.slayercup.core.WeekBests;
import com.voqii.slayercup.store.CupStore;
import com.voqii.slayercup.store.Rows;
import com.voqii.slayercup.store.RulesJson;
import com.voqii.slayercup.store.TrackRow;
import com.voqii.slayercup.store.WeekRow;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * The §6 close procedure, database side. Runs on the DB thread; no Bukkit calls. Every step is idempotent and the
 * whole procedure is resumable from the {@code CLOSING} state: results are replaced (not appended), reward rows are
 * {@code INSERT OR IGNORE}, and the next cup is only opened if no cup is open yet.
 */
public final class WeekCloser {
    private static final Pattern NAME = Pattern.compile("^[.A-Za-z0-9_]{1,17}$");

    private WeekCloser() {
    }

    /** Reward commands of one scope (weekly or season), by placement. */
    public record RewardSpec(Map<Integer, List<String>> drivers, Map<Integer, List<String>> constructors,
                             String constructorsScope) {
        public static RewardSpec none() {
            return new RewardSpec(Map.of(), Map.of(), "drivers");
        }
    }

    public record NextWeek(WeekRow row, List<TrackRow> tracks) {
    }

    /**
     * @param reason          scheduled | forced | missed; null when resuming (the stored reason is kept)
     * @param next            the cup to open in step 5
     * @param currentMembers  guild tag to current members, for {@code scope: members} when the cup has no snapshot
     * @param stopAfterResults debug {@code close-partial}: stop after step 2
     */
    public record CloseJob(long weekId, String reason, long nowSec, NextWeek next, boolean rewardsEnabled,
                           RewardSpec weekly, RewardSpec season, Map<String, List<UUID>> currentMembers,
                           boolean stopAfterResults) {
    }

    public record SeasonClose(int season, List<SeasonTable.SeasonRow> drivers, List<SeasonTable.SeasonRow> guilds) {
    }

    public record Outcome(WeekRow closed, Standings standings, WeekRow opened, List<TrackRow> openedTracks,
                          List<Rows.RewardRow> pending, SeasonClose seasonClosed, List<SeasonTable.SeasonRow> seasonDrivers,
                          List<SeasonTable.SeasonRow> seasonGuilds, boolean partial) {
    }

    /** Runs steps 1-5 (plus the season close when the season number changes). */
    public static Outcome run(Connection c, CloseJob job) throws Exception {
        WeekRow w = Rows.week(c, job.weekId());
        if (w == null) {
            throw new IllegalStateException("no week " + job.weekId());
        }
        if (w.status().equals("OPEN")) {
            stepBeginClose(c, job.weekId(), job.reason(), job.nowSec());
        }
        Standings s = stepWriteResults(c, job.weekId());
        if (job.stopAfterResults()) {
            return new Outcome(Rows.week(c, job.weekId()), s, null, List.of(), List.of(), null, List.of(), List.of(), true);
        }
        stepSeasonPoints(c, w.season());
        if (job.rewardsEnabled()) {
            stepRewards(c, w, s, job.weekly(), job.currentMembers(), job.nowSec());
        }
        WeekRow opened = stepCloseAndOpen(c, job.weekId(), job.next());
        SeasonClose sc = null;
        if (opened != null && opened.season() != w.season()) {
            sc = closeSeason(c, w.season(), job.rewardsEnabled(), job.season(), job.nowSec());
        }
        List<SeasonTable.WeekResult> sw = Rows.seasonResults(c, w.season());
        List<Rows.RewardRow> pending = Rows.rewards(c, "WHERE status='PENDING' AND (scope=? OR scope=?) ORDER BY kind, position",
                "week:" + w.weekId(), "season:" + w.season());
        return new Outcome(Rows.week(c, job.weekId()), s, opened, opened == null ? List.of() : Rows.tracks(c, opened.weekId()),
                pending, sc, SeasonTable.drivers(sw), SeasonTable.guilds(sw), false);
    }

    /** Step 1: OPEN to CLOSING. */
    public static void stepBeginClose(Connection c, long weekId, String reason, long now) throws Exception {
        CupStore.tx(c, tx -> {
            try (PreparedStatement ps = tx.prepareStatement(
                    "UPDATE cup_week SET status='CLOSING', closed_at=?, close_reason=COALESCE(?, close_reason) WHERE week_id=? AND status='OPEN'")) {
                ps.setLong(1, now);
                ps.setString(2, reason);
                ps.setLong(3, weekId);
                ps.executeUpdate();
            }
        });
    }

    /** Final standings of a week from the stored bests and the week's own frozen rules. */
    public static Standings computeFromDb(Connection c, long weekId) throws Exception {
        WeekRow w = Rows.week(c, weekId);
        List<FeaturedTrack> tracks = new ArrayList<>();
        for (TrackRow t : Rows.tracks(c, weekId)) {
            tracks.add(new FeaturedTrack(t.slot(), t.trackId(), t.commandName(), t.displayName(), t.easy()));
        }
        WeekBests bests = new WeekBests();
        for (Best b : Rows.bests(c, weekId)) {
            bests.put(b);
        }
        return new ScoringEngine(RulesJson.decode(w.rulesJson()).toRules(tracks)).compute(weekId, tracks, bests);
    }

    /** Step 2: DELETE + INSERT of the week's results in one transaction. */
    public static Standings stepWriteResults(Connection c, long weekId) throws Exception {
        Standings s = computeFromDb(c, weekId);
        CupStore.tx(c, tx -> Rows.replaceResults(tx, weekId, s));
        return s;
    }

    /** Step 3. */
    public static void stepSeasonPoints(Connection c, int season) throws Exception {
        CupStore.tx(c, tx -> Rows.rebuildSeasonPoints(tx, season));
    }

    /** Step 4 (insert half): PENDING reward rows, INSERT OR IGNORE. */
    public static void stepRewards(Connection c, WeekRow w, Standings s, RewardSpec spec,
                                   Map<String, List<UUID>> currentMembers, long now) throws Exception {
        if (spec == null) {
            return;
        }
        Map<UUID, String> names = names(c);
        String scope = "week:" + w.weekId();
        List<Rows.RewardRow> rows = new ArrayList<>();
        for (DriverStanding d : s.drivers()) {
            for (String cmd : spec.drivers().getOrDefault(d.position(), List.of())) {
                rows.add(row(scope, "weekly-drivers", d.position(), d.uuid(), d.name(), d.points(), null,
                        w.label(), w.season(), cmd, now));
            }
        }
        for (GuildStanding g : s.guilds()) {
            List<String> cmds = spec.constructors().getOrDefault(g.position(), List.of());
            if (cmds.isEmpty()) {
                continue;
            }
            Map<UUID, String> members = new LinkedHashMap<>();
            if ("members".equalsIgnoreCase(spec.constructorsScope())) {
                List<Rows.SnapshotRow> snap = Rows.snapshot(c, w.weekId());
                if (!snap.isEmpty()) {
                    for (Rows.SnapshotRow r : snap) {
                        if (r.tag().equals(g.guild().tag())) members.put(r.uuid(), names.get(r.uuid()));
                    }
                } else if (currentMembers != null) {
                    for (UUID u : currentMembers.getOrDefault(g.guild().tag(), List.of())) members.put(u, names.get(u));
                }
            } else {
                for (GuildContribution gc : g.counted()) members.putIfAbsent(gc.uuid(), gc.name());
            }
            for (Map.Entry<UUID, String> m : members.entrySet()) {
                for (String cmd : cmds) {
                    rows.add(row(scope, "weekly-constructors", g.position(), m.getKey(), m.getValue(), g.points(),
                            g.guild().tag(), w.label(), w.season(), cmd, now));
                }
            }
        }
        CupStore.tx(c, tx -> {
            for (Rows.RewardRow r : rows) Rows.insertRewardIgnore(tx, r);
        });
    }

    /** Step 5: CLOSED, and the next cup opened in the same transaction (only if none is open). */
    public static WeekRow stepCloseAndOpen(Connection c, long weekId, NextWeek next) throws Exception {
        WeekRow[] opened = new WeekRow[1];
        CupStore.tx(c, tx -> {
            Rows.setWeekStatus(tx, weekId, "CLOSED", null, null);
            List<WeekRow> open = Rows.weeks(tx, "WHERE status='OPEN'");
            if (!open.isEmpty()) {
                opened[0] = open.get(0);
                return;
            }
            if (next != null) {
                long id = Rows.insertWeek(tx, next.row().withStatus("OPEN", null, null));
                Rows.replaceTracks(tx, id, next.tracks());
                opened[0] = Rows.week(tx, id);
            }
        });
        return opened[0];
    }

    /** Season close: marks the season CLOSED and queues season rewards. No-op when it's already closed. */
    public static SeasonClose closeSeason(Connection c, int season, boolean rewardsEnabled, RewardSpec spec, long now) throws Exception {
        if ("CLOSED".equals(Rows.seasonStatus(c, season))) {
            return null;
        }
        List<SeasonTable.WeekResult> weeks = Rows.seasonResults(c, season);
        List<SeasonTable.SeasonRow> drivers = SeasonTable.drivers(weeks);
        List<SeasonTable.SeasonRow> guilds = SeasonTable.guilds(weeks);
        Map<UUID, String> names = names(c);
        String scope = "season:" + season;
        List<Rows.RewardRow> rows = new ArrayList<>();
        if (rewardsEnabled && spec != null) {
            for (SeasonTable.SeasonRow d : drivers) {
                for (String cmd : spec.drivers().getOrDefault(d.position(), List.of())) {
                    rows.add(row(scope, "season-drivers", d.position(), UUID.fromString(d.subject()), d.name(), d.points(),
                            null, "", season, cmd, now));
                }
            }
            for (SeasonTable.SeasonRow g : guilds) {
                List<String> cmds = spec.constructors().getOrDefault(g.position(), List.of());
                if (cmds.isEmpty()) continue;
                Set<UUID> members = new LinkedHashSet<>();
                if ("members".equalsIgnoreCase(spec.constructorsScope())) {
                    try (PreparedStatement ps = c.prepareStatement("""
                            SELECT DISTINCT s.uuid FROM cup_guild_snapshot s JOIN cup_week w ON w.week_id = s.week_id
                            WHERE w.season=? AND s.guild_tag=?""")) {
                        ps.setInt(1, season);
                        ps.setString(2, g.subject());
                        try (ResultSet rs = ps.executeQuery()) {
                            while (rs.next()) members.add(UUID.fromString(rs.getString(1)));
                        }
                    }
                }
                if (members.isEmpty()) {
                    // drivers: everyone whose best was credited to the guild in a cup of this season
                    try (PreparedStatement ps = c.prepareStatement("""
                            SELECT DISTINCT b.uuid, b.name FROM cup_best b JOIN cup_week w ON w.week_id = b.week_id
                            WHERE w.season=? AND w.status='CLOSED' AND b.guild_tag=? AND b.voided=0""")) {
                        ps.setInt(1, season);
                        ps.setString(2, g.subject());
                        try (ResultSet rs = ps.executeQuery()) {
                            while (rs.next()) {
                                UUID u = UUID.fromString(rs.getString(1));
                                members.add(u);
                                names.putIfAbsent(u, rs.getString(2));
                            }
                        }
                    }
                }
                for (UUID u : members) {
                    for (String cmd : cmds) {
                        rows.add(row(scope, "season-constructors", g.position(), u, names.get(u), g.points(),
                                g.subject(), "", season, cmd, now));
                    }
                }
            }
        }
        CupStore.tx(c, tx -> {
            Rows.rebuildSeasonPoints(tx, season);
            Rows.closeSeason(tx, season, now);
            for (Rows.RewardRow r : rows) Rows.insertRewardIgnore(tx, r);
        });
        return new SeasonClose(season, drivers, guilds);
    }

    private static Map<UUID, String> names(Connection c) throws Exception {
        Map<UUID, String> names = new java.util.HashMap<>();
        for (Rows.PlayerRow p : Rows.players(c).values()) names.put(p.uuid(), p.name());
        return names;
    }

    /** Expands a reward template. A name that fails validation makes the row FAILED instead of PENDING. */
    static Rows.RewardRow row(String scope, String kind, int pos, UUID uuid, String name, int points, String guild,
                              String week, int season, String template, long now) {
        boolean okName = name != null && NAME.matcher(name).matches();
        String cmd = template
                .replace("{player}", okName ? name : "{player}")
                .replace("{uuid}", uuid.toString())
                .replace("{position}", Integer.toString(pos))
                .replace("{points}", Integer.toString(points))
                .replace("{guild}", guild == null ? "" : guild)
                .replace("{week}", week)
                .replace("{season}", Integer.toString(season))
                .replace("{kind}", kind);
        return new Rows.RewardRow(scope, kind, pos, uuid, cmd, okName ? "PENDING" : "FAILED", now);
    }
}
