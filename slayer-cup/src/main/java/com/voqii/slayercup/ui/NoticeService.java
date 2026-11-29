package com.voqii.slayercup.ui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.voqii.slayercup.CupState;
import com.voqii.slayercup.SlayerCup;
import com.voqii.slayercup.core.Best;
import com.voqii.slayercup.core.Cooldowns;
import com.voqii.slayercup.core.DriverPassed;
import com.voqii.slayercup.core.FeaturedTrack;
import com.voqii.slayercup.core.Source;
import com.voqii.slayercup.core.TimeFormat;
import com.voqii.slayercup.hooks.GhostHook;
import com.voqii.slayercup.store.Rows;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.voqii.slayercup.ui.Messages.c;
import static com.voqii.slayercup.ui.Messages.u;

/** "You were passed" notices (live or queued for the next join) and the once-per-cup join reminder (§4.5, §4.6). */
public final class NoticeService implements Listener {
    private final SlayerCup plugin;
    private final Cooldowns cooldowns = new Cooldowns(System::currentTimeMillis);
    /** (victim:track) -> the newest notice text held back by the cooldown. */
    private final Map<String, Component> held = new HashMap<>();
    private final Set<String> heldScheduled = new HashSet<>();

    public NoticeService(SlayerCup plugin) {
        this.plugin = plugin;
    }

    private Messages msg() {
        return plugin.messages();
    }

    /** The [Race the ghost] / [Drive it] button, or the typed-command hint for Bedrock. */
    public Component button(Player viewer, String trackCmd) {
        Map<String, String> lit = Map.of("track_cmd", Messages.safeToken(trackCmd));
        if (viewer != null && plugin.caps().isBedrock(viewer)) {
            return msg().get("passed.bedrock-hint", lit);
        }
        return msg().get(GhostHook.isAvailable() ? "passed.button-ghost" : "passed.button-drive", lit);
    }

    public void passed(DriverPassed dp, String byName, FeaturedTrack t) {
        if (!plugin.cfg().passedEnabled) return;
        CupState s = plugin.state();
        Rows.PlayerRow pr = s.players.get(dp.victim());
        if (pr != null && !pr.notifyOn()) return;
        Optional<Best> vb = s.bests.get(t.trackId(), dp.victim());
        if (vb.isPresent() && vb.get().source() == Source.INJECT) return; // synthetic drivers
        Player v = Bukkit.getPlayer(dp.victim());
        if (v != null) {
            Component line = msg().get("passed.live", u("track", t.displayName()), u("player", byName),
                    u("delta", TimeFormat.delta(dp.deltaMs())), u("pos", dp.newPos()), c("button", button(v, t.commandName())));
            String key = dp.victim() + ":" + t.trackId();
            Cooldowns.Result cd = cooldowns.tryFire(key, plugin.cfg().passedCooldownSeconds * 1000L);
            if (cd.allowed()) {
                v.sendMessage(line);
            } else {
                held.put(key, line);
                if (heldScheduled.add(key)) {
                    long ticks = Math.max(1, (cd.retryAtMs() - System.currentTimeMillis() + 49) / 50);
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        heldScheduled.remove(key);
                        Component pending = held.remove(key);
                        Player again = Bukkit.getPlayer(dp.victim());
                        if (pending != null && again != null) {
                            cooldowns.tryFire(key, 0);
                            again.sendMessage(pending);
                        }
                    }, ticks);
                }
            }
            return;
        }
        long weekId = s.weekId();
        long now = plugin.clock().now().getEpochSecond();
        s.pendingNotices.add(dp.victim());
        plugin.store().submit(c -> Rows.upsertNotice(c, dp.victim(), weekId, t.trackId(), byName, dp.deltaMs(),
                dp.newPos(), t.displayName(), t.commandName(), now));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        UUID uuid = p.getUniqueId();
        CupState s = plugin.state();
        Rows.PlayerRow pr = s.players.get(uuid);
        long weekId = s.weekId();
        boolean firstThisCup = pr == null || pr.lastSeenWeek() == null || pr.lastSeenWeek() != weekId;
        boolean renamed = pr != null && !pr.name().equals(p.getName());
        if (firstThisCup || renamed) {
            Rows.PlayerRow np = new Rows.PlayerRow(uuid, p.getName(), pr == null || pr.notifyOn(), s.hasWeek() ? weekId : null);
            s.players.put(uuid, np);
            plugin.store().submit(c -> Rows.upsertPlayer(c, np));
        }
        if (firstThisCup && s.hasWeek() && !s.tracks.isEmpty() && plugin.cfg().joinReminder) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline() && p.hasPermission(Announcer.RECEIVE)) {
                    p.sendMessage(msg().get("join-reminder", u("tracks", plugin.views().trackList())));
                }
            }, 60L);
        }
        if (s.pendingNotices.contains(uuid)) {
            plugin.store().call(c -> Rows.notices(c, uuid)).thenAccept(rows ->
                    Bukkit.getScheduler().runTaskLater(plugin, () -> deliver(p, rows),
                            Math.max(1, plugin.cfg().passedJoinDelaySeconds * 20L)));
        }
    }

    private void deliver(Player p, List<Rows.NoticeRow> rows) {
        CupState s = plugin.state();
        UUID uuid = p.getUniqueId();
        s.pendingNotices.remove(uuid);
        plugin.store().submit(c -> Rows.markNoticesDelivered(c, uuid));
        if (!p.isOnline()) {
            // keep them for the next join
            s.pendingNotices.add(uuid);
            plugin.store().submit(c -> {
                try (var ps = c.prepareStatement("UPDATE cup_notice SET delivered=0 WHERE uuid=? AND week_id=?")) {
                    ps.setString(1, uuid.toString());
                    ps.setLong(2, s.weekId());
                    ps.executeUpdate();
                }
            });
            return;
        }
        Rows.PlayerRow pr = s.players.get(uuid);
        if (pr != null && !pr.notifyOn()) return;
        int sent = 0;
        for (Rows.NoticeRow n : rows) {
            if (n.weekId() != s.weekId() || s.closing) continue; // stale: from a closed cup
            if (sent >= plugin.cfg().passedMaxOnJoin) break;
            JsonObject o = JsonParser.parseString(n.payload()).getAsJsonObject();
            List<String> passers = new ArrayList<>();
            for (JsonElement el : o.getAsJsonArray("passers")) passers.add(el.getAsString());
            String cmd = o.has("trackCmd") ? o.get("trackCmd").getAsString() : "";
            FeaturedTrack ft = s.track(n.trackId());
            // the current position is better information than the one stored at pass time
            int pos = o.get("newPos").getAsInt();
            if (ft != null) {
                var b = s.standings.board(ft.trackId());
                if (b != null) pos = b.find(uuid).map(e -> e.position()).orElse(pos);
                cmd = ft.commandName();
            }
            p.sendMessage(msg().get("passed.join", u("track", o.get("trackName").getAsString()),
                    u("players", String.join(", ", passers)), u("pos", pos), c("button", button(p, cmd))));
            sent++;
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        String prefix = e.getPlayer().getUniqueId() + ":";
        cooldowns.clear(prefix);
        held.keySet().removeIf(k -> k.startsWith(prefix));
    }

    public void setNotify(UUID uuid, String name, boolean on) {
        CupState s = plugin.state();
        Rows.PlayerRow pr = s.players.get(uuid);
        Rows.PlayerRow np = new Rows.PlayerRow(uuid, name, on, pr == null ? null : pr.lastSeenWeek());
        s.players.put(uuid, np);
        plugin.store().submit(c -> Rows.upsertPlayer(c, np));
    }
}
