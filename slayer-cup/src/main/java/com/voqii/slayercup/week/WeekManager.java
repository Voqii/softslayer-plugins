package com.voqii.slayercup.week;

import com.voqii.slayercup.CupState;
import com.voqii.slayercup.SlayerCup;
import com.voqii.slayercup.config.CupConfig;
import com.voqii.slayercup.core.Best;
import com.voqii.slayercup.core.DriverStanding;
import com.voqii.slayercup.core.FeaturedTrack;
import com.voqii.slayercup.core.GuildAttribution;
import com.voqii.slayercup.core.GuildRef;
import com.voqii.slayercup.core.GuildStanding;
import com.voqii.slayercup.core.ScoringEngine;
import com.voqii.slayercup.core.SeasonTable;
import com.voqii.slayercup.core.Standings;
import com.voqii.slayercup.core.TrackBoard;
import com.voqii.slayercup.core.TrackEntry;
import com.voqii.slayercup.core.WeekBests;
import com.voqii.slayercup.core.WeekCalendar;
import com.voqii.slayercup.core.WeekWindow;
import com.voqii.slayercup.hooks.DiscordWebhook;
import com.voqii.slayercup.store.CupStore;
import com.voqii.slayercup.store.Rows;
import com.voqii.slayercup.store.RulesJson;
import com.voqii.slayercup.store.TrackRow;
import com.voqii.slayercup.store.WeekRow;
import com.voqii.slayercup.ui.ChatViews;
import com.voqii.slayercup.ui.Messages;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Level;

import static com.voqii.slayercup.ui.Messages.c;
import static com.voqii.slayercup.ui.Messages.u;

/**
 * Cup lifecycle: open, resume a half-done close, close a missed week on enable, the 1-minute clock check
 * (freeze, reminders, scheduled close) and forced closes. All state changes happen on the main thread; the close's
 * database work runs as one job on the DB thread ({@link WeekCloser}).
 */
public final class WeekManager {
    public static final long CLOCK_PERIOD_TICKS = 1200L;

    /** Everything read from the database at enable. */
    public record Loaded(Map<String, String> meta, List<WeekRow> active, Map<Long, List<TrackRow>> tracks,
                         Map<Long, List<Best>> bests, Map<Long, List<Rows.VoidRow>> voids,
                         Map<Long, List<Rows.SnapshotRow>> snapshots, Map<Long, Set<Integer>> rejected,
                         Map<UUID, Rows.PlayerRow> players, Set<UUID> pendingNotices,
                         List<Rows.RewardRow> pendingRewards) {
    }

    private final SlayerCup plugin;
    private final TrackPicker picker;
    private BukkitTask clockTask;
    private boolean closeInProgress;
    private boolean holdResume;

    public WeekManager(SlayerCup plugin) {
        this.plugin = plugin;
        this.picker = new TrackPicker(plugin.getLogger());
    }

    private CupState s() {
        return plugin.state();
    }

    private CupConfig cfg() {
        return plugin.cfg();
    }

    public TrackPicker picker() {
        return picker;
    }

    public boolean closeInProgress() {
        return closeInProgress;
    }

    // ------------------------------------------------------------------ loading

    public static Loaded load(java.sql.Connection c) throws Exception {
        Map<String, String> meta = Rows.meta(c);
        List<WeekRow> active = Rows.weeks(c, "WHERE status IN ('CLOSING','OPEN') ORDER BY CASE status WHEN 'CLOSING' THEN 0 ELSE 1 END, week_id");
        Map<Long, List<TrackRow>> tracks = new HashMap<>();
        Map<Long, List<Best>> bests = new HashMap<>();
        Map<Long, List<Rows.VoidRow>> voids = new HashMap<>();
        Map<Long, List<Rows.SnapshotRow>> snaps = new HashMap<>();
        Map<Long, Set<Integer>> rejected = new HashMap<>();
        for (WeekRow w : active) {
            tracks.put(w.weekId(), Rows.tracks(c, w.weekId()));
            bests.put(w.weekId(), Rows.bests(c, w.weekId()));
            voids.put(w.weekId(), Rows.voids(c, w.weekId()));
            snaps.put(w.weekId(), Rows.snapshot(c, w.weekId()));
            rejected.put(w.weekId(), Rows.rejectedFinishIds(c, w.weekId()));
        }
        return new Loaded(meta, active, tracks, bests, voids, snaps, rejected, Rows.players(c), Rows.pendingNoticeUuids(c),
                Rows.rewards(c, "WHERE status='PENDING' ORDER BY scope, kind, position"));
    }

    private List<Integer> overrideIds() {
        String csv = s().meta.get("next_tracks");
        if (csv == null || csv.isBlank()) return null;
        List<Integer> ids = new ArrayList<>();
        for (String p : csv.split(",")) {
            try {
                ids.add(Integer.parseInt(p.trim()));
            } catch (NumberFormatException ignored) {
                // skip
            }
        }
        return ids;
    }

    public void setOverride(List<Integer> ids) {
        String v = ids == null || ids.isEmpty() ? null : String.join(",", ids.stream().map(String::valueOf).toList());
        if (v == null) s().meta.remove("next_tracks");
        else s().meta.put("next_tracks", v);
        plugin.store().submit(c -> Rows.setMeta(c, "next_tracks", v));
    }

    public WeekCalendar calendar() {
        CupConfig k = cfg();
        LocalDate anchor = k.anchor;
        if (anchor == null && s().meta.get("anchor_date") != null) {
            anchor = LocalDate.parse(s().meta.get("anchor_date"));
        }
        return new WeekCalendar(k.zone, k.resetDay, k.resetTime, k.freezeDay, k.freezeTime, anchor, k.seasonLength);
    }

    /** Installs a week (and its rows) as the open/closing cup in memory. */
    private void install(WeekRow w, List<TrackRow> tracks, List<Best> bests, List<Rows.VoidRow> voids,
                         List<Rows.SnapshotRow> snap, Set<Integer> rejected) {
        CupState st = s();
        st.week = w;
        st.closing = w.status().equals("CLOSING");
        List<FeaturedTrack> ft = new ArrayList<>();
        for (TrackRow t : tracks) ft.add(new FeaturedTrack(t.slot(), t.trackId(), t.commandName(), t.displayName(), t.easy()));
        st.setTracks(ft);
        st.engine = new ScoringEngine(RulesJson.decode(w.rulesJson()).toRules(ft));
        WeekBests wb = new WeekBests();
        Set<String> voidKeys = new HashSet<>();
        for (Rows.VoidRow v : voids) voidKeys.add(v.uuid() + ":" + v.trackId());
        for (Best b : bests) wb.put(b.withVoided(false));
        for (Rows.VoidRow v : voids) wb.setVoided(v.uuid(), v.trackId(), true);
        for (Best b : bests) {
            boolean playerVoid = voidKeys.contains(b.uuid() + ":" + b.trackId()) || voidKeys.contains(b.uuid() + ":0");
            if (b.voided() && !playerVoid && b.tsFinishId() != null) wb.markDeleted(b.tsFinishId());
        }
        st.bests = wb;
        Map<UUID, GuildAttribution.GuildInfoLike> sm = new HashMap<>();
        for (Rows.SnapshotRow r : snap) sm.put(r.uuid(), new GuildAttribution.GuildInfoLike(r.tag(), r.display(), r.verified(), r.joinDateMs()));
        st.snapshot = Map.copyOf(sm);
        st.frozen = w.frozenAt() != null;
        st.rejectedFinishIds.clear();
        st.rejectedFinishIds.addAll(rejected);
        st.remindersSent.clear();
        String sent = st.meta.get("reminders_sent");
        if (sent != null) {
            for (String p : sent.split(",")) {
                if (p.startsWith(w.weekId() + ":")) st.remindersSent.add(p.substring(p.indexOf(':') + 1));
            }
        }
    }

    /** Enable: load, then resume a CLOSING week, close a missed one, or open the first cup. */
    public void start(Loaded l) throws Exception {
        CupState st = s();
        st.meta.clear();
        st.meta.putAll(l.meta());
        st.players.clear();
        st.players.putAll(l.players());
        st.pendingNotices.clear();
        st.pendingNotices.addAll(l.pendingNotices());
        st.previousTrackIds = previousTrackIds();
        if (l.active().isEmpty()) {
            openFirst();
        } else {
            WeekRow w = l.active().get(0);
            install(w, l.tracks().get(w.weekId()), l.bests().get(w.weekId()), l.voids().get(w.weekId()),
                    l.snapshots().get(w.weekId()), l.rejected().get(w.weekId()));
            loadSeason();
        }
        plugin.service().recomputeAll();
        plugin.service().refreshViewsNow();
        plugin.announcer().primeLeaders(st.standings);
        if (!l.pendingRewards().isEmpty()) {
            plugin.getLogger().info("Re-sending " + l.pendingRewards().size() + " reward commands left PENDING by the last run");
            plugin.rewards().dispatch(l.pendingRewards());
        }
        if (st.closing) {
            plugin.getLogger().info("Resuming close of week " + st.weekId());
            runClose(null, false, null, false);
        } else if (!plugin.clock().now().isBefore(Instant.ofEpochSecond(st.week.endsAt()))) {
            plugin.getLogger().info("Closing missed week " + st.weekId() + " (" + st.week.label() + ")");
            runClose("missed", false, null, true);
        } else {
            if (st.tracks.isEmpty()) {
                selfHealTracks();
            }
            plugin.freeze().ensure(plugin.clock().now());
        }
    }

    private Set<Integer> previousTrackIds() throws Exception {
        return plugin.store().await(plugin.store().call(c -> {
            List<WeekRow> last = Rows.weeks(c, "WHERE status='CLOSED' ORDER BY week_id DESC LIMIT 1");
            Set<Integer> ids = new HashSet<>();
            if (!last.isEmpty()) for (TrackRow t : Rows.tracks(c, last.get(0).weekId())) ids.add(t.trackId());
            return ids;
        }), 10);
    }

    private void loadSeason() throws Exception {
        int season = s().week.season();
        s().seasonClosedWeeks = new ArrayList<>(plugin.store().await(plugin.store().call(c -> Rows.seasonResults(c, season)), 10));
    }

    /** First install: opens the calendar week containing now (and pins the season anchor). Blocks on the DB (enable only). */
    private void openFirst() throws Exception {
        Instant now = plugin.clock().now();
        WeekCalendar cal = calendar();
        if (cfg().anchor == null && s().meta.get("anchor_date") == null) {
            String anchor = cal.startDateContaining(now).toString();
            s().meta.put("anchor_date", anchor);
            plugin.store().submit(c -> Rows.setMeta(c, "anchor_date", anchor));
            cal = calendar();
        }
        WeekWindow win = cal.windowContaining(now);
        TrackPicker.Pick pick = picker.pick(cfg(), win.calendarIndex(), win.attempt(), s().previousTrackIds, overrideIds(), false);
        if ("override".equals(pick.source())) setOverride(null);
        WeekRow row = rowFor(cal, win);
        List<TrackRow> trackRows = trackRows(pick);
        WeekRow saved = plugin.store().await(plugin.store().call(c -> {
            WeekRow[] out = new WeekRow[1];
            CupStore.tx(c, tx -> {
                long id = Rows.insertWeek(tx, row);
                Rows.replaceTracks(tx, id, trackRows);
                out[0] = Rows.week(tx, id);
            });
            return out[0];
        }), 10);
        install(saved, trackRows, List.of(), List.of(), List.of(), Set.of());
        s().seasonClosedWeeks = new ArrayList<>();
        plugin.getLogger().info("Opened week " + saved.weekId() + " (" + saved.label() + ", season " + saved.season()
                + " week " + saved.weekInSeason() + ") with tracks " + names(s().tracks));
        warnFreeze(win);
        if (s().tracks.isEmpty()) noTracksAlert();
    }

    private WeekRow rowFor(WeekCalendar cal, WeekWindow win) {
        return new WeekRow(0, win.calendarIndex(), win.attempt(), win.label(), cal.season(win.calendarIndex()),
                cal.weekInSeason(win.calendarIndex()), cal.zone().getId(), win.start().getEpochSecond(),
                win.freezeAt() == null ? null : win.freezeAt().getEpochSecond(), win.end().getEpochSecond(),
                cfg().rules().encode(), "OPEN", null, null, null);
    }

    private static List<TrackRow> trackRows(TrackPicker.Pick pick) {
        List<TrackRow> rows = new ArrayList<>();
        for (FeaturedTrack t : pick.tracks()) {
            rows.add(new TrackRow(t.slot(), t.trackId(), t.commandName(), t.displayName(), t.easy(), pick.source()));
        }
        return rows;
    }

    private void warnFreeze(WeekWindow win) {
        if (win.freezeAt() == null) {
            plugin.getLogger().warning("Week " + win.label() + " has no freeze (freeze-day/time is not inside the week)");
        }
    }

    public static String names(List<FeaturedTrack> tracks) {
        List<String> n = new ArrayList<>();
        for (FeaturedTrack t : tracks) n.add(t.commandName());
        return n.toString();
    }

    private void noTracksAlert() {
        plugin.getLogger().warning("No featured tracks resolved for week " + s().week.label()
                + "; check tracks.* in config.yml. Retrying on every clock tick and /cup recompute.");
        Component m = plugin.messages().get("admin.no-tracks-alert");
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission("slayercup.admin")) p.sendMessage(m);
        }
    }

    /** While the open cup has zero tracks, run the picker again; the first non-empty pick is stored and backfilled. */
    public void selfHealTracks() {
        CupState st = s();
        if (!st.hasWeek() || st.closing || !st.tracks.isEmpty()) return;
        TrackPicker.Pick pick = picker.pick(cfg(), st.week.calendarIndex(), st.week.attempt(), st.previousTrackIds,
                overrideIds(), true);
        if (pick.tracks().isEmpty()) return;
        if ("override".equals(pick.source())) setOverride(null);
        plugin.getLogger().info("Featured tracks resolved for week " + st.week.label() + ": " + names(pick.tracks()));
        plugin.service().replaceTracks(pick.tracks(), pick.source());
    }

    /** Next week's tracks for /cup tracks (no side effects). */
    public TrackPicker.Pick previewNext() {
        CupState st = s();
        WeekCalendar cal = calendar();
        WeekWindow next = cal.windowContaining(Instant.ofEpochSecond(st.week.endsAt()));
        Set<Integer> prev = new HashSet<>(st.featured);
        return picker.pick(cfg(), next.calendarIndex(), 0, prev, overrideIds(), true);
    }

    // ------------------------------------------------------------------ the clock

    public void startClock() {
        clockTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, CLOCK_PERIOD_TICKS, CLOCK_PERIOD_TICKS);
    }

    public int clockTaskId() {
        return clockTask == null ? -1 : clockTask.getTaskId();
    }

    public void stopClock() {
        if (clockTask != null) clockTask.cancel();
    }

    /** The 1-minute check: freeze, closing reminders, scheduled close. Also {@code /cup debug tick}. */
    public void tick() {
        CupState st = s();
        if (!st.hasWeek()) return;
        Instant now = plugin.clock().now();
        if (st.closing) {
            if (!closeInProgress && !holdResume) {
                plugin.getLogger().info("Resuming close of week " + st.weekId());
                runClose(null, false, null, false);
            }
            return;
        }
        selfHealTracks();
        if (plugin.freeze().ensure(now)) {
            plugin.service().guildsChanged();
        }
        reminders(now);
        if (!now.isBefore(Instant.ofEpochSecond(st.week.endsAt()))) {
            runClose("scheduled", false, null, false);
        }
    }

    private void reminders(Instant now) {
        CupState st = s();
        long remainingSec = st.week.endsAt() - now.getEpochSecond();
        if (remainingSec <= 0 || st.tracks.isEmpty()) return;
        Integer due = null;
        for (int m : cfg().closingReminders) { // descending
            if (remainingSec <= m * 60L && !st.remindersSent.contains(Integer.toString(m))) {
                due = m;
            }
        }
        if (due == null) return;
        for (int m : cfg().closingReminders) {
            if (m >= due) st.remindersSent.add(Integer.toString(m));
        }
        List<String> all = new ArrayList<>();
        String prev = st.meta.get("reminders_sent");
        if (prev != null) {
            for (String p : prev.split(",")) if (p.startsWith(st.weekId() + ":")) all.add(p);
        }
        for (String m : st.remindersSent) if (!all.contains(st.weekId() + ":" + m)) all.add(st.weekId() + ":" + m);
        String v = String.join(",", all);
        st.meta.put("reminders_sent", v);
        plugin.store().submit(c -> Rows.setMeta(c, "reminders_sent", v));
        long minutes = Math.min(due, (remainingSec + 59) / 60);
        Standings sd = st.standings;
        DriverStanding lead = sd.drivers().isEmpty() ? null : sd.drivers().get(0);
        GuildStanding glead = sd.guilds().isEmpty() ? null : sd.guilds().get(0);
        Component gpart = glead == null || !plugin.guildsActive() ? Component.empty()
                : plugin.messages().get("broadcast.closing-guild-part", c("guild", Messages.guild(glead.guild(), false)),
                u("guild_points", glead.points()));
        plugin.announcer().broadcast(plugin.messages().get("broadcast.closing", u("minutes", minutes),
                u("leader", lead == null ? "-" : lead.name()), u("leader_points", lead == null ? 0 : lead.points()),
                c("guild_leader_part", gpart)));
    }

    // ------------------------------------------------------------------ closing

    /** Forced close preview text values: the new cup's end. */
    public Instant forcedEnd() {
        WeekCalendar cal = calendar();
        Instant now = plugin.clock().now();
        WeekWindow win = cal.windowContaining(now);
        return win.end();
    }

    private WeekCloser.NextWeek nextWeek(WeekRow closed, Instant now) {
        WeekCalendar cal = calendar();
        WeekWindow win = cal.windowContaining(now);
        if (win.calendarIndex() == closed.calendarIndex() && win.label().equals(closed.label())) {
            win = cal.forcedFrom(now, win, closed.attempt());
        }
        Set<Integer> prev = new HashSet<>();
        for (FeaturedTrack t : s().tracks) prev.add(t.trackId());
        TrackPicker.Pick pick = picker.pick(cfg(), win.calendarIndex(), win.attempt(), prev, overrideIds(), false);
        if ("override".equals(pick.source())) setOverride(null);
        WeekRow row = rowFor(cal, win);
        if (win.freezeAt() == null) warnFreeze(win);
        return new WeekCloser.NextWeek(row, trackRows(pick));
    }

    /**
     * Starts a close. {@code reason} null = resume (keeps the stored reason). {@code partial}: debug close-partial.
     * {@code done} gets the outcome on the main thread (admin feedback).
     */
    public boolean runClose(String reason, boolean partial, Consumer<WeekCloser.Outcome> done, boolean missed) {
        CupState st = s();
        if (closeInProgress || !st.hasWeek()) return false;
        closeInProgress = true;
        holdResume = false;
        st.closing = true;
        WeekRow closing = st.week;
        Instant now = plugin.clock().now();
        WeekCloser.NextWeek next = partial ? null : nextWeek(closing, now);
        Map<String, List<UUID>> members = new HashMap<>();
        if (plugin.guilds().available()) {
            plugin.guilds().allMembers().forEach((u, g) -> members.computeIfAbsent(g.tag(), k -> new ArrayList<>()).add(u));
        }
        boolean missedClose = missed || "missed".equals(closing.closeReason());
        WeekCloser.CloseJob job = new WeekCloser.CloseJob(closing.weekId(), reason, now.getEpochSecond(), next,
                cfg().rewardsEnabled, cfg().weeklyRewards, cfg().seasonRewards, members, partial);
        plugin.store().call(c -> WeekCloser.run(c, job)).whenComplete((out, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
            closeInProgress = false;
            if (err != null) {
                plugin.getLogger().log(Level.SEVERE, "Closing week " + closing.weekId() + " failed; it will be retried on the next clock tick", err);
                return;
            }
            if (out.partial()) {
                holdResume = true;
                s().week = out.closed();
                plugin.getLogger().warning("Close of week " + closing.weekId() + " stopped after results (debug close-partial); "
                        + "status CLOSING, it resumes on the next enable");
            } else {
                afterClose(closing, out, missedClose);
            }
            if (done != null) done.accept(out);
        }));
        return true;
    }

    private void afterClose(WeekRow closed, WeekCloser.Outcome out, boolean missed) {
        CupState st = s();
        Set<Integer> closedTracks = new HashSet<>(st.featured);
        Map<Integer, String> trackNames = new HashMap<>();
        for (FeaturedTrack t : st.tracks) trackNames.put(t.trackId(), t.displayName());
        WeekRow opened = out.opened();
        if (opened == null) {
            plugin.getLogger().severe("Week " + closed.weekId() + " closed but no next cup was opened");
            return;
        }
        boolean sameSeason = opened.season() == closed.season();
        if (sameSeason) {
            st.seasonClosedWeeks.add(new SeasonTable.WeekResult(closed.weekId(), out.standings().drivers(), out.standings().guilds()));
        } else {
            st.seasonClosedWeeks = new ArrayList<>();
        }
        st.previousTrackIds = closedTracks;
        install(opened, out.openedTracks(), List.of(), List.of(), List.of(), Set.of());
        plugin.service().recomputeAll();
        plugin.service().refreshViewsNow();
        plugin.announcer().primeLeaders(st.standings);
        plugin.freeze().ensure(plugin.clock().now());
        plugin.service().refreshGuildOfRecord();
        plugin.getLogger().info("Closed week " + closed.weekId() + " (" + closed.label() + ", "
                + (out.closed().closeReason() == null ? "?" : out.closed().closeReason()) + "): "
                + out.standings().drivers().size() + " drivers; opened week " + opened.weekId() + " (" + opened.label()
                + ", season " + opened.season() + " week " + opened.weekInSeason() + ", attempt " + opened.attempt()
                + ") with tracks " + names(st.tracks));
        plugin.rewards().dispatch(out.pending());

        List<Component> results = resultsBlock(closed, out, trackNames, missed);
        Runnable announce = () -> {
            if (cfg().announceResults) results.forEach(plugin.announcer()::broadcast);
            if (out.seasonClosed() != null) {
                var sc = out.seasonClosed();
                String driver = sc.drivers().isEmpty() ? "-" : sc.drivers().get(0).name();
                Component guild = sc.guilds().isEmpty() || !plugin.guildsActive() ? Component.text("-")
                        : Messages.guild(new GuildRef(sc.guilds().get(0).subject(), sc.guilds().get(0).name()), true);
                plugin.announcer().broadcast(plugin.messages().get("broadcast.season-champions", u("season", sc.season()),
                        u("driver", driver), c("guild", guild)));
            }
            if (cfg().announceNewWeek && !st.tracks.isEmpty()) {
                plugin.announcer().broadcast(plugin.messages().get("broadcast.new-week",
                        u("week", ChatViews.weekLabel(st.week.label())), u("tracks", plugin.views().trackList())));
            }
            if (st.tracks.isEmpty()) noTracksAlert();
        };
        if (missed) {
            Bukkit.getScheduler().runTaskLater(plugin, announce, 400L);
        } else {
            announce.run();
        }
        if (cfg().discordEnabled) {
            List<String> lines = new ArrayList<>();
            for (Component cmp : results) lines.add(DiscordWebhook.escape(Messages.plain(cmp)).replace("CUP » ", "**Slayer Cup** » "));
            if (cfg().discordPostNewWeek && !st.tracks.isEmpty()) {
                lines.add(DiscordWebhook.escape("New week of " + ChatViews.weekLabel(st.week.label()) + " is live! Tracks: "
                        + plugin.views().trackList()));
            }
            plugin.webhook().post(cfg().webhookUrl, cfg().discordUsername, lines);
        }
        if (cfg().passedEnabled) {
            long cutoff = plugin.clock().now().getEpochSecond() - 14 * 86400L;
            plugin.store().submit(c -> Rows.purgeNotices(c, cutoff));
        }
        // anything TimingSystem already has inside the new window (a forced cup starting now has nothing)
        plugin.service().backfill("rollover", false, false);
    }

    /** The §4.7 results block. */
    private List<Component> resultsBlock(WeekRow closed, WeekCloser.Outcome out, Map<Integer, String> trackNames, boolean missed) {
        Messages m = plugin.messages();
        List<Component> lines = new ArrayList<>();
        lines.add(m.get("broadcast.results-header", u("week", ChatViews.weekLabel(closed.label())),
                c("missed_part", missed ? m.get("broadcast.results-missed") : Component.empty())));
        lines.addAll(plugin.views().resultLines(rows(closed.weekId(), out.standings()), trackNames, 3));
        if (!out.seasonDrivers().isEmpty()) {
            SeasonTable.SeasonRow d = out.seasonDrivers().get(0);
            SeasonTable.SeasonRow g = out.seasonGuilds().isEmpty() || !plugin.guildsActive() ? null : out.seasonGuilds().get(0);
            lines.add(m.get(g == null ? "broadcast.results-season-drivers" : "broadcast.results-season", u("season", closed.season()), u("week_in_season", closed.weekInSeason()),
                    u("driver", d.name()), u("driver_points", d.points()),
                    c("guild", g == null ? Component.text("-") : Messages.guild(new GuildRef(g.subject(), g.name()), true)),
                    u("guild_points", g == null ? "" : g.points())));
        }
        return lines;
    }

    public static List<Rows.ResultRow> rows(long weekId, Standings s) {
        List<Rows.ResultRow> out = new ArrayList<>();
        for (DriverStanding d : s.drivers()) out.add(new Rows.ResultRow(weekId, "DRIVER", 0, d.position(), d.uuid().toString(), d.name(), d.points(), null));
        for (GuildStanding g : s.guilds()) out.add(new Rows.ResultRow(weekId, "GUILD", 0, g.position(), g.guild().tag(), g.guild().display(), g.points(), null));
        for (TrackBoard b : s.tracks()) {
            for (TrackEntry e : b.entries()) out.add(new Rows.ResultRow(weekId, "TRACK", b.trackId(), e.position(), e.uuid().toString(), e.name(), e.points(), e.timeMs()));
        }
        return out;
    }

    /** /cup season close confirm. */
    public void closeSeasonNow(CommandSender sender) {
        int season = s().week.season();
        long now = plugin.clock().now().getEpochSecond();
        plugin.store().call(c -> WeekCloser.closeSeason(c, season, cfg().rewardsEnabled, cfg().seasonRewards, now))
                .whenComplete((sc, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (err != null) {
                        plugin.getLogger().log(Level.SEVERE, "Season close failed", err);
                        return;
                    }
                    if (sc == null) {
                        sender.sendMessage(plugin.messages().get("admin.season-already-closed", u("season", season)));
                        return;
                    }
                    sender.sendMessage(plugin.messages().get("admin.season-closed", u("season", season)));
                    String driver = sc.drivers().isEmpty() ? "-" : sc.drivers().get(0).name();
                    Component guild = sc.guilds().isEmpty() || !plugin.guildsActive() ? Component.text("-")
                            : Messages.guild(new GuildRef(sc.guilds().get(0).subject(), sc.guilds().get(0).name()), true);
                    plugin.announcer().broadcast(plugin.messages().get("broadcast.season-champions", u("season", season),
                            u("driver", driver), c("guild", guild)));
                    plugin.store().call(c -> Rows.rewards(c, "WHERE scope=? AND status='PENDING'", "season:" + season))
                            .thenAccept(rows -> Bukkit.getScheduler().runTask(plugin, () -> plugin.rewards().dispatch(rows)));
                }));
    }

    public Duration untilClose() {
        return Duration.between(plugin.clock().now(), Instant.ofEpochSecond(s().week.endsAt()));
    }
}
