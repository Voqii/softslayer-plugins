package com.voqii.boattrails;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.metadata.MetadataValue;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class BoatTrails extends JavaPlugin implements Listener, TabExecutor {

    static final String PERM_PREFIX = "boattrails.trail.";
    static final String OFF = "off";

    record Emitter(Particle type, Object data, int count, double spread, double speed) {}
    record Trail(String id, String name, List<Emitter> emitters) {}

    private final MiniMessage mm = MiniMessage.miniMessage();
    private final Map<String, Trail> trails = new LinkedHashMap<>();
    /** Last drawn position per driver, to measure speed (boat velocity isn't reliable server-side). */
    private final Map<UUID, Location> lastPos = new HashMap<>();
    private NamespacedKey choiceKey;
    private BukkitTask task;

    private int interval;
    private double minSpeed, offsetBehind, offsetUp, viewDistance;

    @Override
    public void onEnable() {
        choiceKey = new NamespacedKey(this, "trail");
        saveDefaultConfig();
        load();
        getServer().getPluginManager().registerEvents(this, this);
        var cmd = getCommand("boattrail");
        cmd.setExecutor(this);
        cmd.setTabCompleter(this);
    }

    @Override
    public void onDisable() {
        if (task != null) task.cancel();
        lastPos.clear();
    }

    private void load() {
        reloadConfig();
        var cfg = getConfig();
        interval = Math.max(1, cfg.getInt("interval-ticks", 2));
        minSpeed = cfg.getDouble("min-speed", 0.08);
        offsetBehind = cfg.getDouble("offset-behind", 1.1);
        offsetUp = cfg.getDouble("offset-up", 0.25);
        viewDistance = cfg.getDouble("view-distance", 64);

        trails.clear();
        ConfigurationSection sec = cfg.getConfigurationSection("trails");
        if (sec != null) {
            for (String id : sec.getKeys(false)) {
                String key = id.toLowerCase(Locale.ROOT);
                if (key.equals(OFF) || key.equals("reload")) {
                    getLogger().warning("Trail id '" + id + "' is reserved, skipped.");
                    continue;
                }
                List<Emitter> emitters = new ArrayList<>();
                for (Map<?, ?> p : sec.getMapList(id + ".particles")) {
                    Emitter e = parseEmitter(id, p);
                    if (e != null) emitters.add(e);
                }
                if (emitters.isEmpty()) {
                    getLogger().warning("Trail '" + id + "' has no valid particles, skipped.");
                    continue;
                }
                trails.put(key, new Trail(key, sec.getString(id + ".name", id), emitters));
            }
        }

        registerPermissions();
        if (task != null) task.cancel();
        lastPos.clear();
        task = getServer().getScheduler().runTaskTimer(this, this::tick, interval, interval);
        getLogger().info("Loaded " + trails.size() + " boat trails.");
    }

    /** Register each trail node as default FALSE so ops don't get every trail; boattrails.trail.* covers them all. */
    private void registerPermissions() {
        var pm = getServer().getPluginManager();
        for (Permission old : List.copyOf(pm.getPermissions())) {
            String n = old.getName();
            if (n.startsWith(PERM_PREFIX) && !n.equals(PERM_PREFIX + "*")) pm.removePermission(old);
        }
        Map<String, Boolean> children = new LinkedHashMap<>();
        for (Trail t : trails.values()) {
            String node = PERM_PREFIX + t.id();
            pm.addPermission(new Permission(node, "Boat trail " + t.id(), PermissionDefault.FALSE));
            children.put(node, true);
        }
        Permission all = pm.getPermission(PERM_PREFIX + "*");
        if (all == null) {
            all = new Permission(PERM_PREFIX + "*", PermissionDefault.FALSE);
            pm.addPermission(all);
        }
        all.getChildren().clear();
        all.getChildren().putAll(children);
        all.recalculatePermissibles();
    }

    private Emitter parseEmitter(String trail, Map<?, ?> p) {
        String typeName = String.valueOf(p.get("type")).toUpperCase(Locale.ROOT);
        Particle type;
        try {
            type = Particle.valueOf(typeName);
        } catch (IllegalArgumentException ex) {
            getLogger().warning("Trail '" + trail + "': unknown particle " + typeName);
            return null;
        }
        Object data = null;
        Class<?> dataType = type.getDataType();
        if (dataType == Particle.DustOptions.class) {
            Color color = parseColor(String.valueOf(p.containsKey("color") ? p.get("color") : "#FFFFFF"));
            if (color == null) {
                getLogger().warning("Trail '" + trail + "': bad color " + p.get("color"));
                return null;
            }
            data = new Particle.DustOptions(color, (float) num(p, "size", 1.0));
        } else if (dataType == Color.class) {
            Color color = parseColor(String.valueOf(p.containsKey("color") ? p.get("color") : "#FFFFFF"));
            if (color == null) return null;
            data = color;
        } else if (dataType != Void.class) {
            getLogger().warning("Trail '" + trail + "': particle " + typeName
                    + " needs extra data this plugin doesn't support, skipped.");
            return null;
        }
        return new Emitter(type, data, (int) num(p, "count", 2), num(p, "spread", 0.25), num(p, "speed", 0));
    }

    private static double num(Map<?, ?> m, String k, double def) {
        Object v = m.get(k);
        return v instanceof Number n ? n.doubleValue() : def;
    }

    private static Color parseColor(String s) {
        s = s.trim();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.length() != 6) return null;
        try {
            return Color.fromRGB(Integer.parseInt(s, 16));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ---- drawing ----

    private void tick() {
        for (Player p : getServer().getOnlinePlayers()) {
            if (!(p.getVehicle() instanceof Boat boat) || !isDriver(p, boat)) {
                lastPos.remove(p.getUniqueId());
                continue;
            }
            Location now = boat.getLocation();
            Location before = lastPos.put(p.getUniqueId(), now);
            if (before == null || before.getWorld() != now.getWorld()) continue;
            double perTick = before.distance(now) / interval;
            if (perTick < minSpeed) continue;
            if (p.getGameMode() == GameMode.SPECTATOR || isVanished(p)) continue;

            Trail trail = activeTrail(p);
            if (trail == null) continue;

            // Behind the boat along its direction of travel (falls back to facing when barely moving sideways).
            Vector dir = now.toVector().subtract(before.toVector()).setY(0);
            if (dir.lengthSquared() < 1.0e-6) dir = now.getDirection().setY(0);
            if (dir.lengthSquared() < 1.0e-6) continue;
            dir.normalize();
            Location at = now.clone().subtract(dir.multiply(offsetBehind)).add(0, offsetUp, 0);
            draw(at, trail);
        }
    }

    private static boolean isDriver(Player p, Boat boat) {
        List<Entity> riders = boat.getPassengers();
        return !riders.isEmpty() && riders.get(0).equals(p);
    }

    private void draw(Location at, Trail trail) {
        World w = at.getWorld();
        double vd2 = viewDistance * viewDistance;
        List<Player> viewers = new ArrayList<>();
        for (Player v : w.getPlayers()) {
            if (v.getLocation().distanceSquared(at) <= vd2) viewers.add(v);
        }
        if (viewers.isEmpty()) return;
        for (Emitter e : trail.emitters()) {
            w.spawnParticle(e.type(), viewers, null, at.getX(), at.getY(), at.getZ(),
                    e.count(), e.spread(), e.spread() * 0.4, e.spread(), e.speed(), e.data(), true);
        }
    }

    /** Essentials, SuperVanish and PremiumVanish all set the "vanished" metadata. */
    private static boolean isVanished(Player p) {
        for (MetadataValue v : p.getMetadata("vanished")) {
            if (v.asBoolean()) return true;
        }
        return false;
    }

    // ---- choosing ----

    private List<Trail> owned(Player p) {
        List<Trail> out = new ArrayList<>();
        for (Trail t : trails.values()) {
            if (p.hasPermission(PERM_PREFIX + t.id())) out.add(t);
        }
        return out;
    }

    /** The trail this player draws right now: their pick if they still own it, else the first one they own. */
    Trail activeTrail(Player p) {
        String pick = p.getPersistentDataContainer().get(choiceKey, PersistentDataType.STRING);
        if (OFF.equals(pick)) return null;
        if (pick != null) {
            Trail t = trails.get(pick);
            if (t != null && p.hasPermission(PERM_PREFIX + t.id())) return t;
        }
        for (Trail t : trails.values()) {
            if (p.hasPermission(PERM_PREFIX + t.id())) return t;
        }
        return null;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        lastPos.remove(e.getPlayer().getUniqueId());
    }

    // ---- command ----

    private Component msg(String key, TagResolver... resolvers) {
        String prefix = getConfig().getString("messages.prefix", "");
        String body = getConfig().getString("messages." + key, key);
        return mm.deserialize(prefix + body, resolvers);
    }

    private Component trailName(Trail t) {
        return mm.deserialize(t.name());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("reload") && sender.hasPermission("boattrails.admin")) {
            load();
            sender.sendMessage(msg("reloaded", Placeholder.unparsed("count", String.valueOf(trails.size()))));
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage(msg("players-only"));
            return true;
        }
        if (args.length == 0) {
            list(p);
            return true;
        }
        String id = args[0].toLowerCase(Locale.ROOT);
        if (id.equals(OFF)) {
            p.getPersistentDataContainer().set(choiceKey, PersistentDataType.STRING, OFF);
            p.sendMessage(msg("off"));
            return true;
        }
        Trail t = trails.get(id);
        if (t == null) {
            p.sendMessage(msg("unknown", Placeholder.unparsed("id", args[0])));
            return true;
        }
        if (!p.hasPermission(PERM_PREFIX + t.id())) {
            p.sendMessage(msg("not-owned"));
            return true;
        }
        p.getPersistentDataContainer().set(choiceKey, PersistentDataType.STRING, t.id());
        p.sendMessage(msg("selected", Placeholder.component("trail", trailName(t))));
        return true;
    }

    private void list(Player p) {
        List<Trail> mine = owned(p);
        if (mine.isEmpty()) {
            p.sendMessage(msg("none-owned"));
            return;
        }
        p.sendMessage(msg("list-header"));
        Trail active = activeTrail(p);
        Component line = Component.empty();
        boolean first = true;
        for (Trail t : mine) {
            if (!first) line = line.append(Component.text("  "));
            first = false;
            Component name = trailName(t)
                    .clickEvent(ClickEvent.runCommand("/boattrail " + t.id()))
                    .hoverEvent(HoverEvent.showText(Component.text("/boattrail " + t.id())));
            if (active != null && active.id().equals(t.id())) name = Component.text("» ").append(name);
            line = line.append(name);
        }
        line = line.append(Component.text("  "))
                .append(mm.deserialize("<dark_gray>[off]</dark_gray>")
                        .clickEvent(ClickEvent.runCommand("/boattrail off"))
                        .hoverEvent(HoverEvent.showText(Component.text("/boattrail off"))));
        p.sendMessage(line);
        p.sendMessage(msg("list-current", Placeholder.component("trail",
                active == null ? mm.deserialize("<dark_gray>off</dark_gray>") : trailName(active))));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1) return List.of();
        List<String> out = new ArrayList<>();
        if (sender instanceof Player p) {
            for (Trail t : owned(p)) out.add(t.id());
            out.add(OFF);
        }
        if (sender.hasPermission("boattrails.admin")) out.add("reload");
        String pre = args[0].toLowerCase(Locale.ROOT);
        out.removeIf(s -> !s.startsWith(pre));
        return out;
    }
}
