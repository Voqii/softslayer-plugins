package com.voqii.playertitles;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Optional second line above a player's own name: their equipped title, as a text display riding the player.
 * Only players who opted in (/titles hide|nametags, default per nametag.default-visible) see it; never the wearer; nobody while the wearer is vanished or in spectator mode. Off unless
 * nametag.enabled is true. A once-a-second sync keeps it attached (teleports eject passengers) and current.
 */
final class NametagLine implements Listener {
    private static final class Shown {
        final TextDisplay display; final String titleId, text; final double height;
        final java.util.Set<UUID> viewers = new java.util.HashSet<>();
        Shown(TextDisplay display, String titleId, String text, double height) { this.display = display; this.titleId = titleId; this.text = text; this.height = height; }
        TextDisplay display() { return display; } String titleId() { return titleId; } String text() { return text; } double height() { return height; }
    }

    private final PlayerTitles plugin;
    private final Map<UUID, Shown> shown = new HashMap<>();
    private BukkitTask task;

    NametagLine(PlayerTitles plugin) { this.plugin = plugin; }

    boolean enabled() { return plugin.getConfig().getBoolean("nametag.enabled", false); }

    void start() {
        if (!enabled()) return;
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::syncAll, 20L, 20L);
    }

    void stop() {
        if (task != null) task.cancel();
        task = null;
        removeAll();
    }

    /** After /titles reload: pick up enabled/height/scale changes. */
    void restart() { stop(); start(); }

    private void syncAll() {
        for (Player p : Bukkit.getOnlinePlayers()) sync(p);
        shown.keySet().removeIf(id -> {
            Player p = Bukkit.getPlayer(id);
            if (p == null || !p.isOnline()) { remove(id); return true; }
            return false;
        });
    }

    private static final org.bukkit.NamespacedKey PREF = new org.bukkit.NamespacedKey("playertitles", "see_nametag_titles");

    /** Does this viewer see other players' titles above their heads? Their own choice, else the server default. */
    boolean sees(Player viewer) {
        Byte b = viewer.getPersistentDataContainer().get(PREF, org.bukkit.persistence.PersistentDataType.BYTE);
        return b != null ? b == 1 : plugin.getConfig().getBoolean("nametag.default-visible", false);
    }

    void setSees(Player viewer, boolean on) {
        viewer.getPersistentDataContainer().set(PREF, org.bukkit.persistence.PersistentDataType.BYTE, (byte) (on ? 1 : 0));
        syncViewers();
    }

    private void applyViewers(Player wearer, Shown s) {
        for (Player v : Bukkit.getOnlinePlayers()) {
            boolean want = !v.getUniqueId().equals(wearer.getUniqueId()) && sees(v);
            boolean has = s.viewers.contains(v.getUniqueId());
            if (want && !has) { v.showEntity(plugin, s.display); s.viewers.add(v.getUniqueId()); }
            else if (!want && has) { v.hideEntity(plugin, s.display); s.viewers.remove(v.getUniqueId()); }
        }
        s.viewers.removeIf(id -> Bukkit.getPlayer(id) == null);
    }

    void syncViewers() {
        for (Map.Entry<UUID, Shown> e : shown.entrySet()) {
            Player w = Bukkit.getPlayer(e.getKey());
            if (w != null && e.getValue().display.isValid()) applyViewers(w, e.getValue());
        }
    }

    private boolean hidden(Player p) {
        return p.getGameMode() == GameMode.SPECTATOR || p.isDead() || p.hasMetadata("vanished")
                || p.hasPotionEffect(org.bukkit.potion.PotionEffectType.INVISIBILITY);
    }

    void sync(Player p) {
        Title t = plugin.equippedTitle(p.getUniqueId());
        double height = plugin.getConfig().getDouble("nametag.height", 0.85);
        Shown s = shown.get(p.getUniqueId());
        if (t == null || hidden(p)) { if (s != null) { remove(p.getUniqueId()); shown.remove(p.getUniqueId()); } return; }
        if (s != null && (!s.titleId().equals(t.id()) || !s.text().equals(t.display()) || s.height() != height || !s.display().isValid())) {
            remove(p.getUniqueId()); shown.remove(p.getUniqueId()); s = null;
        }
        if (s == null) {
            TextDisplay td = p.getWorld().spawn(p.getLocation(), TextDisplay.class, d -> {
                d.setPersistent(false);
                d.setVisibleByDefault(false);
                d.text(plugin.component(t.display()));
                d.setBillboard(Display.Billboard.CENTER);
                d.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
                d.setShadowed(true);
                d.setSeeThrough(false);
                d.setViewRange((float) plugin.getConfig().getDouble("nametag.view-range", 0.4));
                float sc = (float) plugin.getConfig().getDouble("nametag.scale", 1.0);
                d.setTransformation(new Transformation(new Vector3f(0, (float) height, 0), new AxisAngle4f(), new Vector3f(sc, sc, sc), new AxisAngle4f()));
            });
            p.addPassenger(td);
            s = new Shown(td, t.id(), t.display(), height);
            shown.put(p.getUniqueId(), s);
            applyViewers(p, s);
        } else {
            if (!p.getPassengers().contains(s.display())) p.addPassenger(s.display());
            applyViewers(p, s);
        }
    }

    private void remove(UUID id) {
        Shown s = shown.get(id);
        if (s != null && s.display().isValid()) s.display().remove();
    }

    private void removeAll() {
        for (UUID id : shown.keySet()) remove(id);
        shown.clear();
    }

    @EventHandler public void onJoin(PlayerJoinEvent e) { if (task != null) Bukkit.getScheduler().runTaskLater(plugin, () -> { sync(e.getPlayer()); syncViewers(); }, 10L); }
    @EventHandler public void onQuit(PlayerQuitEvent e) { remove(e.getPlayer().getUniqueId()); shown.remove(e.getPlayer().getUniqueId()); }
    @EventHandler public void onDeath(PlayerDeathEvent e) { remove(e.getPlayer().getUniqueId()); shown.remove(e.getPlayer().getUniqueId()); }
    @EventHandler public void onRespawn(PlayerRespawnEvent e) { if (task != null) Bukkit.getScheduler().runTaskLater(plugin, () -> sync(e.getPlayer()), 10L); }
    @EventHandler public void onTeleport(PlayerTeleportEvent e) { if (task != null) Bukkit.getScheduler().runTaskLater(plugin, () -> sync(e.getPlayer()), 3L); }
}
