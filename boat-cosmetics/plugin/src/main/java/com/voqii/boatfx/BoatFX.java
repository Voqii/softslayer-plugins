package com.voqii.boatfx;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Prototype: puts the jet engine on the boat a player is driving, locked to the boat with no lag.
 * <p>
 * How: an invisible, AI-less villager rides in the back seat holding the engine item. The driver's own client
 * turns every mob passenger with the boat each frame (AbstractBoat.clampRotation), unlike item_display
 * passengers, which only turn when the server says so (a round trip late). A villager holds items in its
 * crossed arms, which never animate, so the item stays fixed to the boat. The pack's
 * {@code boats:jet_engine_mount} model places the engine through its GROUND transform (what that layer uses).
 */
public final class BoatFX extends JavaPlugin implements Listener {

    private NamespacedKey tag;
    /** driver UUID -> the engine carrier on their boat */
    private final Map<UUID, Villager> active = new HashMap<>();

    @Override
    public void onEnable() {
        tag = new NamespacedKey(this, "carrier");
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().runTaskTimer(this, this::tick, 5L, 5L);
    }

    @Override
    public void onDisable() {
        active.values().forEach(Entity::remove);
        active.clear();
    }

    /** Cleans up carriers whose driver left the boat some way the events missed. */
    private void tick() {
        Iterator<Map.Entry<UUID, Villager>> it = active.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Villager> e = it.next();
            Villager v = e.getValue();
            Player p = getServer().getPlayer(e.getKey());
            Entity boat = v.getVehicle();
            if (p == null || !v.isValid() || boat == null || !boat.isValid() || p.getVehicle() != boat) {
                v.remove();
                it.remove();
            }
        }
    }

    private boolean attach(Player p) {
        if (!(p.getVehicle() instanceof Boat boat)) {
            p.sendMessage(Component.text("Get in a boat first.", NamedTextColor.RED));
            return false;
        }
        detach(p);
        if (boat.getPassengers().size() >= 2) {
            p.sendMessage(Component.text("The boat is full (the engine takes the back seat).", NamedTextColor.RED));
            return false;
        }
        ItemStack item = new ItemStack(Material.STICK);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(NamespacedKey.fromString(getConfig().getString("model", "boats:jet_engine_mount")));
        item.setItemMeta(meta);
        Villager v = boat.getWorld().spawn(boat.getLocation(), Villager.class, c -> {
            c.setAI(false);
            c.setSilent(true);
            c.setInvulnerable(true);
            c.setInvisible(true);
            c.setPersistent(false);
            c.setCollidable(false);
            c.setCanPickupItems(false);
            c.setAdult();
            c.getEquipment().setItemInMainHand(item);
            c.getEquipment().setItemInMainHandDropChance(0f);
            c.getPersistentDataContainer().set(tag, PersistentDataType.BYTE, (byte) 1);
            c.setRotation(boat.getLocation().getYaw(), 0f);
        });
        boat.addPassenger(v);              // after the driver, so the driver stays in control
        active.put(p.getUniqueId(), v);
        return true;
    }

    private void detach(Player p) {
        Villager v = active.remove(p.getUniqueId());
        if (v != null) v.remove();
    }

    private boolean isCarrier(Entity e) {
        return e instanceof Villager && e.getPersistentDataContainer().has(tag);
    }

    @EventHandler
    public void onDismount(EntityDismountEvent e) {
        if (e.getEntity() instanceof Player p) detach(p);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        detach(e.getPlayer());
    }

    @EventHandler
    public void onBoatBreak(VehicleDestroyEvent e) {
        active.values().removeIf(v -> {
            if (v.getVehicle() == e.getVehicle()) { v.remove(); return true; }
            return false;
        });
    }

    /** Nobody gets to trade with or poke the carrier. */
    @EventHandler
    public void onInteract(PlayerInteractEntityEvent e) {
        if (isCarrier(e.getRightClicked())) e.setCancelled(true);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String sub = args.length > 0 ? args[0].toLowerCase() : "jet";
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Players only.");
            return true;
        }
        switch (sub) {
            case "jet" -> {
                if (attach(p)) msg(p, "Jet engine on.");
            }
            case "off" -> {
                detach(p);
                msg(p, "Off.");
            }
            default -> msg(p, "/boatfx <jet|off>");
        }
        return true;
    }

    private void msg(CommandSender s, String text) {
        s.sendMessage(Component.text("[BoatFX] " + text, NamedTextColor.AQUA));
    }
}
