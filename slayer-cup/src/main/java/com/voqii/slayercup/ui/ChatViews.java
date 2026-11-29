package com.voqii.slayercup.ui;

import com.voqii.slayercup.CupState;
import com.voqii.slayercup.SlayerCup;
import com.voqii.slayercup.core.DriverStanding;
import com.voqii.slayercup.core.FeaturedTrack;
import com.voqii.slayercup.core.GuildContribution;
import com.voqii.slayercup.core.GuildRef;
import com.voqii.slayercup.core.GuildStanding;
import com.voqii.slayercup.core.PointsTable;
import com.voqii.slayercup.core.SeasonTable;
import com.voqii.slayercup.core.Standings;
import com.voqii.slayercup.core.TimeFormat;
import com.voqii.slayercup.core.TrackBoard;
import com.voqii.slayercup.core.TrackEntry;
import com.voqii.slayercup.store.Rows;
import com.voqii.slayercup.store.RulesJson;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.voqii.slayercup.ui.Messages.c;
import static com.voqii.slayercup.ui.Messages.u;

/** Text views of the cup. Chat commands send these lines; the dialogs reuse them as body text. */
public final class ChatViews {
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE HH:mm z", Locale.ENGLISH);
    private static final DateTimeFormatter LABEL = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH);

    private final SlayerCup plugin;

    public ChatViews(SlayerCup plugin) {
        this.plugin = plugin;
    }

    private Messages msg() {
        return plugin.messages();
    }

    private CupState s() {
        return plugin.state();
    }

    public static String weekLabel(String isoDate) {
        try {
            return java.time.LocalDate.parse(isoDate).format(LABEL);
        } catch (RuntimeException e) {
            return isoDate;
        }
    }

    private ZoneId zone() {
        try {
            return ZoneId.of(s().week.zone());
        } catch (RuntimeException e) {
            return plugin.cfg().zone;
        }
    }

    public String when(long epochSec) {
        return Instant.ofEpochSecond(epochSec).atZone(zone()).format(WHEN);
    }

    public String closesIn() {
        if (!s().hasWeek()) return "-";
        return TimeFormat.duration(Duration.between(plugin.clock().now(), Instant.ofEpochSecond(s().week.endsAt())));
    }

    public String trackList() {
        return s().tracks.stream().map(FeaturedTrack::displayName).collect(Collectors.joining(", "));
    }

    private PointsTable points() {
        RulesJson r = RulesJson.decode(s().week.rulesJson());
        return new PointsTable(r.points(), r.finisher());
    }

    private int topN() {
        return RulesJson.decode(s().week.rulesJson()).topN();
    }

    public GuildRef guildOf(UUID uuid) {
        return s().guildOfRecord.get(uuid);
    }

    // ------------------------------------------------------------------ pieces

    public Component nav(CommandSender viewer) {
        if (viewer instanceof Player p && plugin.caps().isBedrock(p)) {
            return msg().get("chat.bedrock-nav", u("count", Math.max(1, s().tracks.size())));
        }
        Component tracks = Component.empty();
        for (FeaturedTrack t : s().tracks) {
            if (!tracks.equals(Component.empty())) tracks = tracks.append(Component.space());
            tracks = tracks.append(msg().get("chat.nav-track", Map.of("slot", Integer.toString(t.slot()),
                    "track", Messages.escape(t.displayName()))));
        }
        return msg().get("chat.nav", c("tracks_nav", tracks));
    }

    public Component header() {
        var w = s().week;
        return msg().get("chat.header", u("week", weekLabel(w.label())), u("season", w.season()),
                u("week_in_season", w.weekInSeason()), u("season_length", plugin.cfg().seasonLength),
                u("closes_in", closesIn()));
    }

    public Component transferLine(boolean dialog) {
        var w = s().week;
        if (w.freezeAt() == null) {
            return msg().get(dialog ? "dialog.transfer-none" : "chat.no-freeze");
        }
        if (s().frozen) {
            return dialog ? msg().get("dialog.transfer-closed", u("since", when(w.freezeAt())))
                    : msg().get("chat.frozen", u("reopens", when(w.endsAt())));
        }
        return msg().get(dialog ? "dialog.transfer-open" : "chat.open", u("freeze", when(w.freezeAt())));
    }

    public Component youLine(UUID viewer, boolean dialog) {
        Standings st = s().standings;
        DriverStanding d = st.driverIndex().get(viewer);
        if (d == null) {
            return msg().get(dialog ? "dialog.you-none" : "chat.you-none");
        }
        Component gp = Component.empty();
        GuildRef g = guildOf(viewer);
        if (g != null && plugin.guildsActive()) {
            GuildStanding gs = st.guildIndex().get(g.tag());
            gp = msg().get(dialog ? "dialog.you-guild-part" : "chat.you-guild-part", c("guild", Messages.guild(g, false)),
                    u("guild_rank", gs == null ? "-" : gs.position()), u("guild_points", gs == null ? 0 : gs.points()));
        }
        return msg().get(dialog ? "dialog.you" : "chat.you", u("rank", d.position()), u("points", d.points()), c("guild_part", gp));
    }

    public Component trackLine(FeaturedTrack t, UUID viewer) {
        TrackBoard b = s().standings.board(t.trackId());
        if (b == null || b.leader().isEmpty()) {
            return msg().get("chat.track-line-empty", u("slot", t.slot()), u("track", t.displayName()));
        }
        TrackEntry lead = b.leader().get();
        Component you = Component.empty();
        if (viewer != null) {
            Optional<TrackEntry> me = b.find(viewer);
            if (me.isPresent()) {
                you = msg().get("chat.track-you-part", u("pos", me.get().position()), u("my_time", TimeFormat.time(me.get().timeMs())));
            }
        }
        return msg().get("chat.track-line", u("slot", t.slot()), u("track", t.displayName()), u("leader", lead.name()),
                u("time", TimeFormat.time(lead.timeMs())), c("you_part", you));
    }

    /** "Finish X to add at least +N for G": the first featured track the viewer hasn't finished where it'd count. */
    public Component gainHint(UUID viewer) {
        GuildRef g = guildOf(viewer);
        if (g == null || !plugin.guildsActive() || !s().hasWeek()) return null;
        for (FeaturedTrack t : s().tracks) {
            TrackBoard b = s().standings.board(t.trackId());
            List<TrackEntry> entries = b == null ? List.of() : b.entries();
            if (b != null && b.find(viewer).isPresent()) continue;
            long counted = entries.stream().filter(e -> e.guild() != null && e.guild().tag().equals(g.tag())).count();
            if (counted >= topN()) continue;
            int pts = points().pointsFor(entries.size() + 1);
            return msg().get("chat.gain-hint", u("track", t.displayName()), u("points", pts), c("guild", Messages.guild(g, false)));
        }
        return null;
    }

    private Component guildPart(GuildRef g) {
        if (g == null || !plugin.guildsActive()) return Component.empty();
        return msg().get("chat.guild-part", c("guild", Messages.guild(g, true)));
    }

    // ------------------------------------------------------------------ views

    public List<Component> summary(CommandSender viewer) {
        List<Component> out = new ArrayList<>();
        UUID me = viewer instanceof Player p ? p.getUniqueId() : null;
        out.add(header());
        out.add(transferLine(false));
        if (me != null) out.add(youLine(me, false));
        if (s().tracks.isEmpty()) {
            out.add(msg().get("no-tracks"));
        }
        for (FeaturedTrack t : s().tracks) out.add(trackLine(t, me));
        if (me != null) {
            Component h = gainHint(me);
            if (h != null) out.add(h);
        }
        out.add(nav(viewer));
        return out;
    }

    public List<Component> drivers(UUID viewer, int page, int perPage, boolean title) {
        List<DriverStanding> all = s().standings.drivers();
        int pages = Math.max(1, (all.size() + perPage - 1) / perPage);
        int pg = Math.max(1, Math.min(page, pages));
        List<Component> out = new ArrayList<>();
        if (title) out.add(msg().get("chat.drivers-title", u("page", pg), u("pages", pages)));
        if (all.isEmpty()) {
            out.add(msg().get("chat.empty"));
            return out;
        }
        boolean shown = false;
        for (int i = (pg - 1) * perPage; i < Math.min(all.size(), pg * perPage); i++) {
            DriverStanding d = all.get(i);
            out.add(driverRow(d));
            if (d.uuid().equals(viewer)) shown = true;
        }
        DriverStanding mine = viewer == null ? null : s().standings.driverIndex().get(viewer);
        if (mine != null && !shown) out.add(driverRow(mine));
        return out;
    }

    private Component driverRow(DriverStanding d) {
        return msg().get("chat.driver-row", u("pos", d.position()), u("name", d.name()), u("points", d.points()),
                c("guild_part", guildPart(guildOf(d.uuid()))));
    }

    public List<Component> guilds(boolean title) {
        List<Component> out = new ArrayList<>();
        if (title) out.add(msg().get("chat.guilds-title"));
        if (!plugin.guildsActive()) {
            out.add(msg().get("guilds-off"));
            return out;
        }
        List<GuildStanding> all = s().standings.guilds();
        if (all.isEmpty()) out.add(msg().get("chat.empty"));
        for (GuildStanding g : all) {
            java.util.Map<UUID, Integer> per = new java.util.LinkedHashMap<>();
            java.util.Map<UUID, String> names = new java.util.HashMap<>();
            for (GuildContribution gc : g.counted()) {
                per.merge(gc.uuid(), gc.points(), Integer::sum);
                names.put(gc.uuid(), gc.name());
            }
            String drivers = per.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue())
                    .map(e -> names.get(e.getKey()) + " " + e.getValue()).collect(Collectors.joining(", "));
            out.add(msg().get("chat.guild-row", u("pos", g.position()), c("guild", Messages.guild(g.guild(), true)),
                    u("points", g.points()), u("drivers", drivers)));
        }
        return out;
    }

    public List<Component> track(FeaturedTrack t, UUID viewer, int top, boolean title) {
        List<Component> out = new ArrayList<>();
        if (title) out.add(msg().get("chat.track-title", u("track", t.displayName())));
        TrackBoard b = s().standings.board(t.trackId());
        if (b == null || b.entries().isEmpty()) {
            out.add(msg().get("chat.empty"));
        } else {
            boolean shown = false;
            for (TrackEntry e : b.entries().subList(0, Math.min(top, b.entries().size()))) {
                out.add(trackRow(e));
                if (e.uuid().equals(viewer)) shown = true;
            }
            Optional<TrackEntry> me = viewer == null ? Optional.empty() : b.find(viewer);
            if (me.isPresent() && !shown) out.add(trackRow(me.get()));
            if (me.isPresent() && me.get().position() > 1) {
                TrackEntry above = b.entries().get(me.get().position() - 2);
                out.add(msg().get("chat.track-gap", u("pos", above.position()), u("name", above.name()),
                        u("gap", TimeFormat.delta(me.get().gapToAboveMs()))));
            }
        }
        if (viewer != null) {
            Component h = gainHint(viewer);
            if (h != null) out.add(h);
        }
        return out;
    }

    private Component trackRow(TrackEntry e) {
        return msg().get("chat.track-row", u("pos", e.position()), u("name", e.name()), u("time", TimeFormat.time(e.timeMs())),
                u("points", e.points()), c("guild_part", guildPart(e.guild())));
    }

    public List<Component> season(int topDrivers, int topGuilds, boolean title) {
        CupState.SeasonView v = s().season;
        List<Component> out = new ArrayList<>();
        if (title) out.add(msg().get("chat.season-title", u("season", v.season()), u("weeks", v.weeks())));
        if (v.drivers().isEmpty()) {
            out.add(msg().get("chat.empty"));
            return out;
        }
        for (SeasonTable.SeasonRow r : v.drivers().subList(0, Math.min(topDrivers, v.drivers().size()))) {
            out.add(msg().get("chat.season-row", u("pos", r.position()), u("name", r.name()), u("points", r.points()), u("wins", r.wins())));
        }
        if (plugin.guildsActive() && !v.guilds().isEmpty()) {
            out.add(msg().get("chat.season-guilds-title"));
            for (SeasonTable.SeasonRow r : v.guilds().subList(0, Math.min(topGuilds, v.guilds().size()))) {
                out.add(msg().get("chat.season-guild-row", u("pos", r.position()),
                        c("guild", Messages.guild(new GuildRef(r.subject(), r.name()), true)), u("points", r.points()), u("wins", r.wins())));
            }
        }
        return out;
    }

    public List<Component> me(UUID target, String name) {
        List<Component> out = new ArrayList<>();
        Standings st = s().standings;
        out.add(msg().get("chat.me-title", u("player", name)));
        DriverStanding d = st.driverIndex().get(target);
        Component gp = Component.empty();
        GuildRef g = guildOf(target);
        if (g != null && plugin.guildsActive()) {
            GuildStanding gs = st.guildIndex().get(g.tag());
            gp = msg().get("chat.you-guild-part", c("guild", Messages.guild(g, true)),
                    u("guild_rank", gs == null ? "-" : gs.position()), u("guild_points", gs == null ? 0 : gs.points()));
        }
        if (d == null) {
            out.add(msg().get("chat.you-none"));
        } else {
            out.add(msg().get("chat.me-summary", u("rank", d.position()), u("points", d.points()), c("guild_part", gp)));
        }
        for (FeaturedTrack t : s().tracks) {
            TrackBoard b = st.board(t.trackId());
            Optional<TrackEntry> e = b == null ? Optional.empty() : b.find(target);
            if (e.isEmpty()) {
                out.add(msg().get("chat.me-track-none", u("track", t.displayName())));
                continue;
            }
            Component gap = Component.empty();
            if (e.get().position() > 1) {
                TrackEntry above = b.entries().get(e.get().position() - 2);
                gap = msg().get("chat.me-gap", u("gap", TimeFormat.delta(e.get().gapToAboveMs())),
                        u("above_pos", above.position()), u("above", above.name()));
            }
            out.add(msg().get("chat.me-track", u("track", t.displayName()), u("pos", e.get().position()),
                    u("time", TimeFormat.time(e.get().timeMs())), u("points", e.get().points()), c("gap_part", gap)));
        }
        if (plugin.guildsActive()) {
            out.add(g == null ? msg().get("chat.me-no-guild") : msg().get("chat.me-guild", c("guild", Messages.guild(g, true))));
        }
        return out;
    }

    public List<Component> history(String label, List<Rows.ResultRow> rows, Map<Integer, String> trackNames) {
        List<Component> out = new ArrayList<>();
        out.add(msg().get("chat.history-title", u("week", weekLabel(label))));
        out.addAll(resultLines(rows, trackNames, 10));
        return out;
    }

    /** The results block body lines (shared by the close broadcast and /cup history). */
    public List<Component> resultLines(List<Rows.ResultRow> rows, Map<Integer, String> trackNames, int top) {
        List<Component> out = new ArrayList<>();
        Component sep = msg().get("broadcast.separator");
        Component drivers = Component.empty(), guilds = Component.empty(), tracks = Component.empty();
        int nd = 0, ng = 0, nt = 0;
        for (Rows.ResultRow r : rows) {
            if (r.kind().equals("DRIVER") && r.position() <= top) {
                drivers = (nd++ == 0 ? drivers : drivers.append(sep)).append(msg().get("broadcast.entry-driver",
                        u("pos", r.position()), u("name", r.name()), u("points", r.points())));
            } else if (r.kind().equals("GUILD") && r.position() <= top) {
                guilds = (ng++ == 0 ? guilds : guilds.append(sep)).append(msg().get("broadcast.entry-guild",
                        u("pos", r.position()), c("guild", Messages.guild(new GuildRef(r.subject(), r.name()), true)), u("points", r.points())));
            } else if (r.kind().equals("TRACK") && r.position() == 1) {
                tracks = (nt++ == 0 ? tracks : tracks.append(msg().get("broadcast.track-separator"))).append(msg().get("broadcast.entry-track",
                        u("track", trackNames.getOrDefault(r.trackId(), "#" + r.trackId())), u("name", r.name()),
                        u("time", r.timeMs() == null ? "-" : TimeFormat.time(r.timeMs()))));
            }
        }
        if (nd == 0) {
            out.add(msg().get("broadcast.results-empty"));
            return out;
        }
        out.add(msg().get("broadcast.results-drivers", c("entries", drivers)));
        if (ng > 0 && plugin.guildsActive()) out.add(msg().get("broadcast.results-guilds", c("entries", guilds)));
        if (nt > 0) out.add(msg().get("broadcast.results-tracks", c("entries", tracks)));
        return out;
    }
}
