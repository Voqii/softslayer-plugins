package com.voqii.boostpads;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.vehicle.VehicleExitEvent;
import org.bukkit.event.vehicle.VehicleMoveEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

public final class BoostPads extends JavaPlugin implements Listener {

    private Material padBlock;
    private int searchDepth;
    private double multiplier, minSpeed, maxSpeed;
    private boolean useFacing;
    private int cooldownTicks, resendTicks;
    private boolean debug;

    /** Per-boat state, keyed by boat UUID. */
    private static final class State {
        double lastSpeed;      // horizontal blocks/tick from the last real move packet
        int lastBoostTick = -1000;
        double boostFrom, boostTarget;
        int reportUntil = -1;  // debug: keep reporting measured speed until this tick
        boolean inRegionPad;   // region pads fire once on entry, not every tick inside
        BukkitTask resend;
    }

    private final Map<UUID, State> states = new HashMap<>();
    private boolean worldGuard;

    @Override
    public void onLoad() {
        if (getServer().getPluginManager().getPlugin("WorldGuard") != null) {
            try {
                WGHook.register(getLogger());
                worldGuard = WGHook.ready();
            } catch (Throwable t) {
                getLogger().warning("WorldGuard found but the hook failed, region pads are off: " + t);
            }
        }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadSettings();
        DriverPush.init(getLogger());
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info(worldGuard
                ? "WorldGuard region pads ready: /rg flag <region> boost-pad allow"
                : "WorldGuard not found, only block pads are active");
    }

    @Override
    public void onDisable() {
        states.values().forEach(s -> { if (s.resend != null) s.resend.cancel(); });
        states.clear();
    }

    private void loadSettings() {
        reloadConfig();
        var c = getConfig();
        Material m = Material.matchMaterial(c.getString("pad-block", "OBSIDIAN"));
        if (m == null || !m.isBlock()) {
            getLogger().warning("pad-block '" + c.getString("pad-block") + "' is not a block, using OBSIDIAN");
            m = Material.OBSIDIAN;
        }
        padBlock = m;
        searchDepth = Math.max(1, c.getInt("search-depth", 2));
        multiplier = c.getDouble("multiplier", 1.5);
        minSpeed = c.getDouble("min-speed", 1.0);
        maxSpeed = Math.max(minSpeed, c.getDouble("max-speed", 4.0));
        useFacing = "facing".equalsIgnoreCase(c.getString("direction", "motion"));
        cooldownTicks = Math.max(0, c.getInt("cooldown-ticks", 10));
        resendTicks = Math.max(0, c.getInt("resend-ticks", 0));
        debug = c.getBoolean("debug", false);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onMove(VehicleMoveEvent e) {
        if (!(e.getVehicle() instanceof Boat boat)) return;
        Player driver = driver(boat);
        if (driver == null) return;

        Location from = e.getFrom(), to = e.getTo();
        double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
        double speed = Math.sqrt(dx * dx + dz * dz);
        int now = Bukkit.getCurrentTick();

        State s = states.computeIfAbsent(boat.getUniqueId(), k -> new State());
        if (speed > 0.0001) s.lastSpeed = speed;

        if (debug && now <= s.reportUntil) {
            driver.sendActionBar(Component.text(String.format(Locale.ROOT,
                    "BOOST %.2f -> %.2f b/t  |  measured %.2f", s.boostFrom, s.boostTarget, speed),
                    NamedTextColor.GOLD));
        }

        // Region pads: fire once when the boat enters the region.
        double mult = multiplier, min = minSpeed, max = maxSpeed;
        boolean fire = false;
        if (worldGuard) {
            WGHook.RegionPad rp = WGHook.query(to, driver);
            boolean entering = rp != null && !s.inRegionPad;
            s.inRegionPad = rp != null;
            if (entering) {
                fire = true;
                if (rp.multiplier() != null) mult = rp.multiplier();
                if (rp.minSpeed() != null) min = rp.minSpeed();
                if (rp.maxSpeed() != null) max = rp.maxSpeed();
            }
        }
        if (!fire && onPad(to)) fire = true;
        if (!fire) return;
        if (now - s.lastBoostTick < cooldownTicks) return;
        if (!driver.hasPermission("boostpads.use")) return;

        Vector dir;
        if (!useFacing && speed > 0.05) {
            dir = new Vector(dx, 0, dz).normalize();
        } else {
            dir = to.getDirection().setY(0);
            if (dir.lengthSquared() < 1e-6) return;
            dir.normalize();
        }

        double base = Math.max(s.lastSpeed, speed);
        double target = Math.min(Math.max(min, max), Math.max(min, base * mult));
        Vector vel = dir.multiply(target);

        DriverPush.push(boat, driver, vel);
        s.lastBoostTick = now;
        s.boostFrom = base;
        s.boostTarget = target;
        s.reportUntil = now + 20;

        if (s.resend != null) s.resend.cancel();
        if (resendTicks > 0) {
            final int[] left = {resendTicks};
            s.resend = Bukkit.getScheduler().runTaskTimer(this, () -> {
                Player d = driver(boat);
                if (left[0]-- <= 0 || !boat.isValid() || d == null) {
                    if (s.resend != null) s.resend.cancel();
                    return;
                }
                DriverPush.push(boat, d, vel);
            }, 1L, 1L);
        }
        if (debug) {
            getLogger().info(String.format(Locale.ROOT, "boost %s %.2f -> %.2f b/t at %d %d %d",
                    driver.getName(), base, target, to.getBlockX(), to.getBlockY(), to.getBlockZ()));
        }
    }

    private boolean onPad(Location loc) {
        Block b = loc.getBlock();
        for (int i = 1; i <= searchDepth; i++) {
            if (b.getRelative(0, -i, 0).getType() == padBlock) return true;
        }
        return false;
    }

    private static Player driver(Boat boat) {
        var p = boat.getPassengers();
        if (p.isEmpty()) return null;
        Entity first = p.get(0);
        return first instanceof Player pl ? pl : null;
    }

    @EventHandler
    public void onExit(VehicleExitEvent e) {
        if (e.getVehicle() instanceof Boat) forget(e.getVehicle().getUniqueId());
    }

    @EventHandler
    public void onDestroy(VehicleDestroyEvent e) {
        forget(e.getVehicle().getUniqueId());
    }

    private void forget(UUID id) {
        State s = states.remove(id);
        if (s != null && s.resend != null) s.resend.cancel();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "";
        switch (sub) {
            case "reload" -> {
                loadSettings();
                sender.sendMessage(Component.text(String.format(Locale.ROOT,
                        "BoostPads reloaded: pad %s, x%.2f, min %.2f, max %.2f b/t, %s, cooldown %d, resend %d",
                        padBlock, multiplier, minSpeed, maxSpeed, useFacing ? "facing" : "motion",
                        cooldownTicks, resendTicks), NamedTextColor.GREEN));
            }
            case "debug" -> {
                debug = !debug;
                sender.sendMessage(Component.text("BoostPads debug " + (debug ? "ON" : "OFF"), NamedTextColor.YELLOW));
            }
            default -> sender.sendMessage(Component.text("/boostpads <reload|debug>", NamedTextColor.GRAY));
        }
        return true;
    }
}
