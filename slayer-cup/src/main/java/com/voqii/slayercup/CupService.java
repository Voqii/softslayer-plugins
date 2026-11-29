package com.voqii.slayercup;

import com.voqii.slayercup.config.CupConfig;
import com.voqii.slayercup.core.BackfillMerger;
import com.voqii.slayercup.core.Best;
import com.voqii.slayercup.core.CupEvent;
import com.voqii.slayercup.core.FeaturedTrack;
import com.voqii.slayercup.core.GuildAttribution;
import com.voqii.slayercup.core.GuildRef;
import com.voqii.slayercup.core.MergeReport;
import com.voqii.slayercup.core.OfferResult;
import com.voqii.slayercup.core.RunRecord;
import com.voqii.slayercup.core.SeasonTable;
import com.voqii.slayercup.core.Source;
import com.voqii.slayercup.core.Standings;
import com.voqii.slayercup.core.StandingsDiff;
import com.voqii.slayercup.core.TrackBoard;
import com.voqii.slayercup.guild.GuildInfo;
import com.voqii.slayercup.store.Rows;
import com.voqii.slayercup.store.RulesJson;
import com.voqii.slayercup.store.TrackRow;
import com.voqii.slayercup.ts.TsBridge;
import com.voqii.slayercup.ts.TsFinish;
import org.bukkit.Bukkit;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Main-thread orchestration of everything that changes the open cup's results: live runs (§2.4), backfill and
 * reconcile (§2.10), voids, track changes and guild renames.
 */
public final class CupService {
    private static final int BUFFER_MAX = 500;

    private final SlayerCup plugin;
    private final Deque<Object[]> buffer = new ArrayDeque<>();
    private boolean ready;
    private boolean viewsScheduled;
    private boolean guildsScheduled;
    private boolean tickScheduled;
    private MergeReport lastBackfill;
    private String lastBackfillCause = "-";

    public CupService(SlayerCup plugin) {
        this.plugin = plugin;
    }

    private CupState state() {
        return plugin.state();
    }

    private CupConfig cfg() {
        return plugin.cfg();
    }

    // ------------------------------------------------------------------ readiness

    public void setReady(boolean r) {
        ready = r;
        if (r) {
            while (!buffer.isEmpty()) {
                Object[] e = buffer.poll();
                accept((RunRecord) e[0], (Player) e[1]);
            }
        }
    }

    public boolean isReady() {
        return ready;
    }

    // ------------------------------------------------------------------ live runs

    /** Live guild attribution for an online player (§2.8). */
    public GuildRef attribute(Player p, Instant now) {
        plugin.freeze().ensure(now);
        GuildInfo cur = plugin.guilds().available() ? plugin.guilds().current(p.getUniqueId()) : null;
        long ticks;
        try {
            ticks = p.getStatistic(Statistic.PLAY_ONE_MINUTE);
        } catch (RuntimeException e) {
            ticks = Long.MAX_VALUE;
        }
        return resolve(p.getUniqueId(), cur, now.getEpochSecond(), ticks);
    }

    private GuildRef resolve(UUID uuid, GuildInfo cur, long runAtSec, Long playtime) {
        CupState s = state();
        CupConfig c = cfg();
        return GuildAttribution.resolve(new GuildAttribution.Inputs(
                c.guildsEnabled && plugin.guilds().available(), cur == null ? null : cur.like(),
                s.snapshot.get(uuid), s.frozen, runAtSec, s.week == null ? null : s.week.freezeAt(),
                c.minMembershipHours, c.requireVerified, playtime, c.minPlaytimeHours));
    }

    public boolean isExcluded(UUID uuid, String name, Player p) {
        return cfg().isExcluded(uuid, name) || (p != null && p.hasPermission("slayercup.exclude"));
    }

    /** Entry point for live finishes and {@code debug inject} ({@code player} null: no UI at all). */
    public OfferResult accept(RunRecord r, Player player) {
        if (!ready) {
            if (buffer.size() < BUFFER_MAX) {
                buffer.add(new Object[]{r, player});
            }
            return null;
        }
        CupState s = state();
        if (!s.hasWeek() || !s.isFeatured(r.trackId())) {
            return OfferResult.NOT_FEATURED;
        }
        Instant now = plugin.clock().now();
        OfferResult res;
        Standings before = s.standings;
        if (s.closing || !s.window().contains(now)) {
            res = OfferResult.CLOSED;
            if (!s.closing && !now.isBefore(s.window().end())) {
                requestTick();
            }
        } else if (r.timeMs() < s.engine.rules().floorFor(r.trackId())) {
            res = OfferResult.BELOW_FLOOR;
        } else if (isExcluded(r.uuid(), r.name(), player)) {
            res = OfferResult.EXCLUDED;
        } else {
            res = s.engine.offer(s.bests, r);
        }
        long weekId = s.weekId();
        GuildRef g = r.guild();
        plugin.store().submit(c -> Rows.insertRunLog(c, weekId, r.trackId(), r.uuid(), r.name(), r.timeMs(), r.setAt(),
                g == null ? null : g.tag(), r.tsFinishId(), r.source().name(), res.name()));
        if (r.tsFinishId() != null && (res == OfferResult.VOIDED || res == OfferResult.BELOW_FLOOR
                || res == OfferResult.EXCLUDED || res == OfferResult.CLOSED)) {
            s.rejectedFinishIds.add(r.tsFinishId());
        }
        if (res == OfferResult.IMPROVED) {
            Best b = s.bests.get(r.trackId(), r.uuid()).orElseThrow();
            plugin.store().submit(c -> Rows.upsertBest(c, weekId, b));
            Standings after = rerank(before, r.trackId());
            publish(after);
            if (player != null && r.source() == Source.LIVE) {
                List<CupEvent> events = StandingsDiff.diff(before, after, r.uuid(), r.trackId(),
                        new StandingsDiff.Rules(cfg().passedMaxPosition));
                long u0 = System.nanoTime();
                plugin.announcer().onImproved(player, r, before, after, events);
                plugin.perfUi().record(System.nanoTime() - u0);
            }
        } else if (res == OfferResult.NOT_BETTER && player != null) {
            long u0 = System.nanoTime();
            plugin.announcer().onNotImproved(player, r, s.standings);
            plugin.perfUi().record(System.nanoTime() - u0);
        }
        return res;
    }

    private void requestTick() {
        if (tickScheduled) {
            return;
        }
        tickScheduled = true;
        Bukkit.getScheduler().runTask(plugin, () -> {
            tickScheduled = false;
            plugin.weeks().tick();
        });
    }

    /** Re-ranks only the changed track and reassembles the tables. */
    private Standings rerank(Standings before, int trackId) {
        CupState s = state();
        FeaturedTrack ft = s.track(trackId);
        List<TrackBoard> boards = new ArrayList<>(before.tracks().size());
        boolean found = false;
        for (TrackBoard b : before.tracks()) {
            if (b.trackId() == trackId) {
                boards.add(s.engine.rankTrack(ft, s.bests.track(trackId)));
                found = true;
            } else {
                boards.add(b);
            }
        }
        if (!found) {
            return s.engine.compute(s.weekId(), s.tracks, s.bests);
        }
        return s.engine.assemble(s.weekId(), boards);
    }

    /** Full standings rebuild (load, backfill, void, track change). */
    public void recomputeAll() {
        CupState s = state();
        if (!s.hasWeek() || s.engine == null) {
            publish(Standings.empty(0));
            return;
        }
        publish(s.engine.compute(s.weekId(), s.tracks, s.bests));
    }

    private void publish(Standings st) {
        state().standings = st;
        scheduleViews();
    }

    // ------------------------------------------------------------------ derived views (debounced, one-shot)

    public void scheduleViews() {
        if (viewsScheduled || !plugin.isEnabled()) {
            return;
        }
        viewsScheduled = true;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            viewsScheduled = false;
            refreshViewsNow();
        }, 20L);
    }

    public void refreshViewsNow() {
        CupState s = state();
        s.index = CupState.Index.of(s.standings);
        if (!s.hasWeek()) {
            return;
        }
        List<SeasonTable.WeekResult> weeks = new ArrayList<>(s.seasonClosedWeeks);
        weeks.add(new SeasonTable.WeekResult(s.weekId(), s.standings.drivers(), s.standings.guilds()));
        List<SeasonTable.SeasonRow> d = SeasonTable.drivers(weeks);
        List<SeasonTable.SeasonRow> g = SeasonTable.guilds(weeks);
        Map<String, SeasonTable.SeasonRow> di = new HashMap<>();
        for (SeasonTable.SeasonRow r : d) di.put(r.subject(), r);
        Map<String, SeasonTable.SeasonRow> gi = new HashMap<>();
        for (SeasonTable.SeasonRow r : g) gi.put(r.subject(), r);
        s.season = new CupState.SeasonView(s.week.season(), s.week.weekInSeason(), weeks.size(), List.copyOf(d),
                List.copyOf(g), Map.copyOf(di), Map.copyOf(gi));
    }

    public void guildsChanged() {
        if (guildsScheduled || !plugin.isEnabled()) {
            return;
        }
        guildsScheduled = true;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            guildsScheduled = false;
            refreshGuildOfRecord();
        }, 1L);
    }

    /** Placeholder view of each player's guild of record: the snapshot while frozen, otherwise current guilds. */
    public void refreshGuildOfRecord() {
        CupState s = state();
        Map<UUID, GuildRef> m = new HashMap<>();
        if (cfg().guildsEnabled && plugin.guilds().available()) {
            if (s.frozen) {
                s.snapshot.forEach((u, g) -> m.put(u, new GuildRef(g.tag(), g.display())));
            } else {
                plugin.guilds().allMembers().forEach((u, g) -> m.put(u, new GuildRef(g.tag(), g.display())));
            }
        }
        s.guildOfRecord = Map.copyOf(m);
    }

    // ------------------------------------------------------------------ backfill / reconcile

    public MergeReport lastBackfill() {
        return lastBackfill;
    }

    public String lastBackfillCause() {
        return lastBackfillCause;
    }

    /**
     * Merges TimingSystem memory into the open cup (§2.10). Main thread. May throw ConcurrentModificationException
     * while TimingSystem is still loading finishes (the scheduler retries).
     *
     * @param reattribute re-attribute unguilded rows with their own set_at (startup and /cup recompute)
     * @param honorDeletions void rows whose TimingSystem finish is gone (only on a full, loaded pass)
     */
    public MergeReport backfill(String cause, boolean reattribute, boolean honorDeletions) {
        long t0 = System.nanoTime();
        CupState s = state();
        if (!s.hasWeek() || s.closing) {
            return MergeReport.zero();
        }
        long from = s.week.startsAt(), to = s.week.endsAt();
        List<RunRecord> runs = new ArrayList<>();
        Map<Integer, Set<Integer>> idsByTrack = new HashMap<>();
        int scanned = 0;
        for (FeaturedTrack t : s.tracks) {
            long floor = s.engine.rules().floorFor(t.trackId());
            TsBridge.Scan scan = TsBridge.finishesInWindow(t.trackId(), from, to, floor, (TsFinish f) ->
                    s.rejectedFinishIds.contains(f.id()) || isExcluded(f.uuid(), f.name(), Bukkit.getPlayer(f.uuid())));
            scanned += scan.scanned();
            idsByTrack.put(t.trackId(), scan.allIds());
            for (TsFinish f : scan.bestPerPlayer()) {
                GuildInfo cur = plugin.guilds().available() ? plugin.guilds().current(f.uuid()) : null;
                runs.add(new RunRecord(t.trackId(), f.uuid(), f.name(), f.timeMs(), f.dateSec(), f.dateSec(),
                        resolve(f.uuid(), cur, f.dateSec(), null), f.id(), Source.BACKFILL));
            }
        }
        List<Best> changed = new ArrayList<>();
        MergeReport rep = BackfillMerger.merge(s.bests, runs, s.engine.rules(), changed);
        int reattributed = 0;
        if (reattribute && cfg().guildsEnabled && plugin.guilds().available()) {
            for (FeaturedTrack t : s.tracks) {
                for (Best b : new ArrayList<>(s.bests.track(t.trackId()))) {
                    if (b.guild() != null || b.source() == Source.INJECT) continue;
                    GuildInfo cur = plugin.guilds().current(b.uuid());
                    GuildRef g = resolve(b.uuid(), cur, b.setAt(), null);
                    if (g != null) {
                        Best nb = b.withGuild(g);
                        s.bests.put(nb);
                        changed.add(nb);
                        reattributed++;
                    }
                }
            }
        }
        int voidedDeleted = 0;
        if (honorDeletions && cfg().honorTsDeletions) {
            for (FeaturedTrack t : s.tracks) {
                Set<Integer> present = idsByTrack.getOrDefault(t.trackId(), Set.of());
                for (Best b : new ArrayList<>(s.bests.track(t.trackId()))) {
                    if (b.voided() || b.tsFinishId() == null || b.source() == Source.INJECT || present.contains(b.tsFinishId())) {
                        continue;
                    }
                    s.bests.markDeleted(b.tsFinishId());
                    changed.add(s.bests.get(b.trackId(), b.uuid()).orElseThrow());
                    voidedDeleted++;
                    long weekId = s.weekId();
                    Best fb = b;
                    plugin.store().submit(c -> Rows.insertRunLog(c, weekId, fb.trackId(), fb.uuid(), fb.name(), fb.timeMs(),
                            plugin.clock().now().getEpochSecond(), fb.guild() == null ? null : fb.guild().tag(),
                            fb.tsFinishId(), "RECONCILE", "TS_DELETED"));
                }
            }
        }
        if (!changed.isEmpty()) {
            long weekId = s.weekId();
            List<Best> copy = List.copyOf(changed);
            plugin.store().submit(c -> com.voqii.slayercup.store.CupStore.tx(c, tx -> Rows.upsertBests(tx, weekId, copy)));
        }
        recomputeAll();
        long ms = (System.nanoTime() - t0) / 1_000_000;
        MergeReport out = new MergeReport(scanned, rep.inserted(), rep.improved(), rep.unchanged(), rep.skippedVoided(), ms);
        lastBackfill = out;
        lastBackfillCause = cause;
        plugin.getLogger().info("Backfill(" + cause + "): scanned " + scanned + " finishes on " + s.tracks.size()
                + " tracks in " + ms + " ms, +" + out.inserted() + " new, " + out.improved() + " improved"
                + (reattributed > 0 ? ", " + reattributed + " re-attributed to a guild" : "")
                + (voidedDeleted > 0 ? ", " + voidedDeleted + " voided (deleted in TimingSystem)" : ""));
        return out;
    }

    // ------------------------------------------------------------------ voids

    public void voidPlayer(UUID uuid, int trackIdOrZero, String by, String reason) {
        CupState s = state();
        long weekId = s.weekId();
        long now = plugin.clock().now().getEpochSecond();
        s.bests.setVoided(uuid, trackIdOrZero, true);
        plugin.store().submit(c -> com.voqii.slayercup.store.CupStore.tx(c, tx -> {
            Rows.insertVoid(tx, weekId, uuid, trackIdOrZero, by, reason, now);
            Rows.setBestVoided(tx, weekId, uuid, trackIdOrZero, true);
        }));
        recomputeAll();
    }

    /** @return false when there was no such void */
    public boolean unvoidPlayer(UUID uuid, int trackIdOrZero) {
        CupState s = state();
        if (!s.bests.voidKeys().contains(uuid + ":" + trackIdOrZero)) {
            return false;
        }
        long weekId = s.weekId();
        s.bests.setVoided(uuid, trackIdOrZero, false);
        List<Best> rows = new ArrayList<>();
        for (FeaturedTrack t : s.tracks) s.bests.get(t.trackId(), uuid).ifPresent(rows::add);
        for (int id : s.bests.trackIds()) {
            if (s.track(id) == null) s.bests.get(id, uuid).ifPresent(rows::add);
        }
        plugin.store().submit(c -> com.voqii.slayercup.store.CupStore.tx(c, tx -> {
            Rows.deleteVoid(tx, weekId, uuid, trackIdOrZero);
            Rows.upsertBests(tx, weekId, rows);
        }));
        recomputeAll();
        return true;
    }

    // ------------------------------------------------------------------ tracks and guilds

    /** Replaces the open cup's tracks (staff-set or self-heal), backfills the new ones and rebuilds standings. */
    public MergeReport replaceTracks(List<FeaturedTrack> tracks, String source) {
        CupState s = state();
        long weekId = s.weekId();
        List<TrackRow> rows = new ArrayList<>();
        for (FeaturedTrack t : tracks) {
            rows.add(new TrackRow(t.slot(), t.trackId(), t.commandName(), t.displayName(), t.easy(), source));
        }
        s.setTracks(tracks);
        s.engine = new com.voqii.slayercup.core.ScoringEngine(RulesJson.decode(s.week.rulesJson()).toRules(tracks));
        plugin.store().submit(c -> com.voqii.slayercup.store.CupStore.tx(c, tx -> Rows.replaceTracks(tx, weekId, rows)));
        recomputeAll();
        return backfill(source, false, false);
    }

    public void renameGuild(String oldTag, String newTag, String newDisplay) {
        CupState s = state();
        if (oldTag == null || newTag == null) {
            return;
        }
        if (oldTag.equals(newTag) && s.standings.guildIndex().get(oldTag) != null
                && newDisplay.equals(s.standings.guildIndex().get(oldTag).guild().display())) {
            return;
        }
        GuildRef renamed = new GuildRef(newTag, newDisplay);
        int n = s.bests.renameGuild(oldTag, renamed);
        Map<UUID, GuildAttribution.GuildInfoLike> snap = new HashMap<>(s.snapshot);
        snap.replaceAll((u, g) -> g.tag().equals(oldTag) ? new GuildAttribution.GuildInfoLike(newTag, newDisplay, g.verified(), g.joinDateMs()) : g);
        s.snapshot = Map.copyOf(snap);
        // the season's closed weeks are rebuilt from cup_result on the next close; rename the in-memory copy too
        List<SeasonTable.WeekResult> sw = new ArrayList<>();
        for (SeasonTable.WeekResult w : s.seasonClosedWeeks) {
            List<com.voqii.slayercup.core.GuildStanding> gl = new ArrayList<>();
            for (var g : w.guilds()) {
                gl.add(g.guild().tag().equals(oldTag)
                        ? new com.voqii.slayercup.core.GuildStanding(g.position(), renamed, g.points(), g.counted(), g.countback(), g.lastImprovedAt())
                        : g);
            }
            sw.add(new SeasonTable.WeekResult(w.weekId(), w.drivers(), gl));
        }
        s.seasonClosedWeeks = sw;
        if (s.hasWeek()) {
            long weekId = s.weekId();
            int season = s.week.season();
            plugin.store().submit(c -> com.voqii.slayercup.store.CupStore.tx(c, tx ->
                    Rows.renameGuild(tx, weekId, season, oldTag, newTag, newDisplay)));
        }
        plugin.getLogger().info("Guild tag " + oldTag + " -> " + newTag + ": " + n + " Cup results follow the rename");
        recomputeAll();
        guildsChanged();
    }

    public UUID resolvePlayer(String name) {
        Player p = Bukkit.getPlayerExact(name);
        if (p != null) {
            return p.getUniqueId();
        }
        try {
            return UUID.fromString(name);
        } catch (IllegalArgumentException ignored) {
            // not a uuid
        }
        return state().uuidByName(name);
    }

    public String displayName(UUID uuid) {
        Player p = Bukkit.getPlayer(uuid);
        if (p != null) return p.getName();
        var d = state().standings.driverIndex().get(uuid);
        if (d != null) return d.name();
        String n = state().nameOf(uuid);
        return n == null ? uuid.toString().substring(0, 8) : n;
    }
}
