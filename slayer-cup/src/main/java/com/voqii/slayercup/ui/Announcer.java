package com.voqii.slayercup.ui;

import com.voqii.slayercup.CupState;
import com.voqii.slayercup.SlayerCup;
import com.voqii.slayercup.config.CupConfig;
import com.voqii.slayercup.core.Best;
import com.voqii.slayercup.core.Cooldowns;
import com.voqii.slayercup.core.CupEvent;
import com.voqii.slayercup.core.DriverPassed;
import com.voqii.slayercup.core.DriverStanding;
import com.voqii.slayercup.core.DriversLeadChanged;
import com.voqii.slayercup.core.FeaturedTrack;
import com.voqii.slayercup.core.GuildLeadChanged;
import com.voqii.slayercup.core.GuildStanding;
import com.voqii.slayercup.core.Improvement;
import com.voqii.slayercup.core.RunRecord;
import com.voqii.slayercup.core.Standings;
import com.voqii.slayercup.core.TimeFormat;
import com.voqii.slayercup.core.TrackBoard;
import com.voqii.slayercup.core.TrackEntry;
import com.voqii.slayercup.core.TrackLeadChanged;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import static com.voqii.slayercup.ui.Messages.c;
import static com.voqii.slayercup.ui.Messages.u;

/**
 * Action bars and server broadcasts (§4.4, §4.5). Broadcast kinds have cooldowns; a change inside a cooldown
 * schedules one delayed check at the cooldown's end that announces only if the leader still differs from the last
 * one announced.
 */
public final class Announcer {
    public static final String RECEIVE = "slayercup.announce.receive";

    private final SlayerCup plugin;
    private final Cooldowns cooldowns = new Cooldowns(System::currentTimeMillis);
    private final Map<String, Object> lastAnnounced = new HashMap<>();
    private final Set<String> delayed = new HashSet<>();

    public Announcer(SlayerCup plugin) {
        this.plugin = plugin;
    }

    private Messages msg() {
        return plugin.messages();
    }

    private CupConfig cfg() {
        return plugin.cfg();
    }

    /** Remembers the current leaders as already announced (enable, week open), so nothing is re-announced. */
    public void primeLeaders(Standings s) {
        lastAnnounced.clear();
        for (TrackBoard b : s.tracks()) {
            b.leader().ifPresent(e -> lastAnnounced.put("p1:" + b.trackId(), e.uuid()));
        }
        if (!s.guilds().isEmpty()) lastAnnounced.put("guild", s.guilds().get(0).guild().tag());
        if (!s.drivers().isEmpty()) lastAnnounced.put("drivers", s.drivers().get(0).uuid());
    }

    public void broadcast(Component line) {
        if (line == null) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission(RECEIVE)) p.sendMessage(line);
        }
        Bukkit.getConsoleSender().sendMessage(line);
    }

    // ------------------------------------------------------------------ run feedback

    public void onImproved(Player p, RunRecord r, Standings before, Standings after, List<CupEvent> events) {
        CupState s = plugin.state();
        FeaturedTrack ft = s.track(r.trackId());
        String trackName = ft == null ? "?" : ft.displayName();
        TrackLeadChanged tl = null;
        GuildLeadChanged gl = null;
        DriversLeadChanged dl = null;
        Improvement imp = null;
        for (CupEvent e : events) {
            if (e instanceof Improvement i) imp = i;
            else if (e instanceof TrackLeadChanged t) tl = t;
            else if (e instanceof GuildLeadChanged g) gl = g;
            else if (e instanceof DriversLeadChanged d) dl = d;
        }
        if (imp != null) {
            actionBarImproved(p, r, trackName, imp, after);
        }
        Component line = null;
        if (tl != null && cfg().announceP1) {
            String key = "p1:" + r.trackId();
            Cooldowns.Result cd = cooldowns.tryFire(key, cfg().p1CooldownSeconds * 1000L);
            if (cd.allowed()) {
                Component margin = tl.marginMs() == null ? Component.empty()
                        : msg().get("broadcast.p1-margin", u("margin", TimeFormat.delta(tl.marginMs())));
                line = msg().get("broadcast.p1", u("player", p.getName()), u("track", trackName),
                        u("time", TimeFormat.time(tl.timeMs())), c("margin_part", margin),
                        u("delta_pts", imp == null ? 0 : imp.pointsDelta()));
                lastAnnounced.put(key, tl.newLeader());
            } else {
                scheduleCatchUp(key, cd.retryAtMs());
            }
        }
        if (gl != null && cfg().announceGuildLead && plugin.guildsActive()) {
            Cooldowns.Result cd = cooldowns.tryFire("guild", cfg().guildLeadCooldownSeconds * 1000L);
            if (cd.allowed()) {
                Component part = guildLeadLine(gl, line != null, after);
                line = line == null ? part : line.append(part);
                lastAnnounced.put("guild", gl.newLeader().tag());
            } else {
                scheduleCatchUp("guild", cd.retryAtMs());
            }
        }
        broadcast(line);
        if (dl != null && cfg().announceDriversLead) {
            Cooldowns.Result cd = cooldowns.tryFire("drivers", cfg().driversLeadCooldownSeconds * 1000L);
            if (cd.allowed()) {
                broadcast(msg().get("broadcast.drivers-lead", u("player", nameOf(after, dl.newLeader())), u("points", dl.points())));
                lastAnnounced.put("drivers", dl.newLeader());
            } else {
                scheduleCatchUp("drivers", cd.retryAtMs());
            }
        }
        for (CupEvent e : events) {
            if (e instanceof DriverPassed dp && ft != null) {
                plugin.notices().passed(dp, p.getName(), ft);
            }
        }
    }

    private Component guildLeadLine(GuildLeadChanged gl, boolean joined, Standings after) {
        String suffix = joined ? "-joined" : "";
        if (gl.oldLeader() == null) {
            return msg().get("broadcast.guild-lead-first" + suffix, c("guild", Messages.guild(gl.newLeader(), false)),
                    u("points", gl.points()));
        }
        return msg().get("broadcast.guild-lead" + suffix, c("guild", Messages.guild(gl.newLeader(), false)),
                c("old_guild", Messages.guild(gl.oldLeader(), false)), u("points", gl.points()));
    }

    private static String nameOf(Standings s, java.util.UUID uuid) {
        DriverStanding d = s.driverIndex().get(uuid);
        return d == null ? "?" : d.name();
    }

    private void scheduleCatchUp(String key, long retryAtMs) {
        if (!delayed.add(key)) {
            return;
        }
        long ticks = Math.max(1, (retryAtMs - System.currentTimeMillis() + 49) / 50);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            delayed.remove(key);
            catchUp(key);
        }, ticks);
    }

    /** The delayed check: announce the current leader if it differs from the last one announced. */
    private void catchUp(String key) {
        Standings s = plugin.state().standings;
        if (plugin.state().closing) return;
        if (key.startsWith("p1:")) {
            int trackId = Integer.parseInt(key.substring(3));
            TrackBoard b = s.board(trackId);
            if (b == null || b.leader().isEmpty()) return;
            TrackEntry lead = b.leader().get();
            if (Objects.equals(lastAnnounced.get(key), lead.uuid())) return;
            cooldowns.tryFire(key, 0);
            lastAnnounced.put(key, lead.uuid());
            broadcast(msg().get("broadcast.p1-catchup", u("player", lead.name()), u("track", b.trackName()),
                    u("time", TimeFormat.time(lead.timeMs()))));
        } else if (key.equals("guild")) {
            if (s.guilds().isEmpty() || !plugin.guildsActive()) return;
            GuildStanding g = s.guilds().get(0);
            Object last = lastAnnounced.get(key);
            if (Objects.equals(last, g.guild().tag())) return;
            cooldowns.tryFire(key, 0);
            lastAnnounced.put(key, g.guild().tag());
            broadcast(msg().get("broadcast.guild-lead-first", c("guild", Messages.guild(g.guild(), false)), u("points", g.points())));
        } else if (key.equals("drivers")) {
            if (s.drivers().isEmpty()) return;
            DriverStanding d = s.drivers().get(0);
            if (Objects.equals(lastAnnounced.get(key), d.uuid())) return;
            cooldowns.tryFire(key, 0);
            lastAnnounced.put(key, d.uuid());
            broadcast(msg().get("broadcast.drivers-lead", u("player", d.name()), u("points", d.points())));
        }
    }

    private void actionBarImproved(Player p, RunRecord r, String trackName, Improvement imp, Standings after) {
        DriverStanding d = after.driverIndex().get(r.uuid());
        Component guildPart = Component.empty();
        if (r.guild() != null && plugin.guildsActive()) {
            GuildStanding g = after.guildIndex().get(r.guild().tag());
            if (g != null) {
                guildPart = msg().get("actionbar.guild-part", c("guild", Messages.guild(g.guild(), false)),
                        u("guild_rank", g.position()));
            }
        }
        p.sendActionBar(msg().get("actionbar.improved", u("track", trackName), u("pos", imp.newPos()),
                u("delta_pts", imp.pointsDelta()), u("points", d == null ? 0 : d.points()),
                u("rank", d == null ? "-" : d.position()), c("guild_part", guildPart)));
    }

    public void onNotImproved(Player p, RunRecord r, Standings st) {
        CupState s = plugin.state();
        Optional<Best> best = s.bests.get(r.trackId(), r.uuid());
        FeaturedTrack ft = s.track(r.trackId());
        if (best.isEmpty() || best.get().voided() || ft == null) return;
        TrackBoard b = st.board(r.trackId());
        int pos = b == null ? 0 : b.find(r.uuid()).map(TrackEntry::position).orElse(0);
        p.sendActionBar(msg().get("actionbar.not-improved", u("track", ft.displayName()),
                u("best", TimeFormat.time(best.get().timeMs())), u("pos", pos == 0 ? "-" : pos),
                u("gap", TimeFormat.delta(r.timeMs() - best.get().timeMs()))));
    }
}
