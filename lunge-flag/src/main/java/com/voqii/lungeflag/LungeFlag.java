package com.voqii.lungeflag;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.flags.Flag;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.flags.registry.FlagConflictException;
import com.sk89q.worldguard.protection.flags.registry.FlagRegistry;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class LungeFlag extends JavaPlugin implements Listener {
    private static StateFlag FLAG;
    private NamespacedKey key;
    private Enchantment lunge;
    private Component message;
    private final Map<UUID, Long> lastMsg = new HashMap<>();
    /** last region verdict per player; moves only rescan the inventory when it flips */
    private final Map<UUID, Boolean> lastDenied = new HashMap<>();
    /** players with a check already queued for next tick (value = needs a full inventory scan) */
    private final Map<UUID, Boolean> pending = new HashMap<>();

    @Override
    public void onLoad() {
        FlagRegistry reg = WorldGuard.getInstance().getFlagRegistry();
        try {
            StateFlag f = new StateFlag("lunge", true);
            reg.register(f);
            FLAG = f;
        } catch (FlagConflictException | IllegalStateException e) {
            Flag<?> existing = reg.get("lunge");
            if (existing instanceof StateFlag sf) FLAG = sf;
            else getLogger().severe("Another plugin already registered a non-state flag called 'lunge': " + e.getMessage());
        }
    }

    @Override
    public void onEnable() {
        if (FLAG == null) { getServer().getPluginManager().disablePlugin(this); return; }
        lunge = RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT).get(NamespacedKey.minecraft("lunge"));
        if (lunge == null) { getLogger().severe("This server has no minecraft:lunge enchantment - disabling."); getServer().getPluginManager().disablePlugin(this); return; }
        key = new NamespacedKey(this, "lunge_level");
        saveDefaultConfig();
        String m = getConfig().getString("message", "");
        message = (m == null || m.isEmpty()) ? null : LegacyComponentSerializer.legacyAmpersand().deserialize(m);
        getServer().getPluginManager().registerEvents(this, this);
        long every = Math.max(1, getConfig().getLong("sweep-ticks", 10));
        Bukkit.getScheduler().runTaskTimer(this, () -> { for (Player p : Bukkit.getOnlinePlayers()) apply(p, true); }, every, every);
        getLogger().info("WorldGuard flag 'lunge' ready. Deny it with: /rg flag <region> lunge deny");
    }

    @Override
    public void onDisable() {
        if (key == null) return;
        for (Player p : Bukkit.getOnlinePlayers()) fix(p, false);   // hand everyone's Lunge back
    }

    private boolean denied(Player p) {
        if (p.hasPermission("lungeflag.bypass")) return false;
        StateFlag.State st = WorldGuard.getInstance().getPlatform().getRegionContainer().createQuery()
                .queryState(BukkitAdapter.adapt(p.getLocation()), WorldGuardPlugin.inst().wrapPlayer(p), FLAG);
        return st == StateFlag.State.DENY;
    }

    /** full = rescan the inventory even if the region verdict didn't change (inventory contents may have) */
    private void apply(Player p, boolean full) {
        if (!p.isOnline()) return;
        boolean deny = denied(p);
        Boolean prev = lastDenied.put(p.getUniqueId(), deny);
        if (!full && prev != null && prev == deny) return;
        if (fix(p, deny) && message != null) {
            long now = System.currentTimeMillis();
            Long last = lastMsg.get(p.getUniqueId());
            if (last == null || now - last > 5000) { p.sendActionBar(message); lastMsg.put(p.getUniqueId(), now); }
        }
    }

    /** strip (deny=true) or restore (deny=false) Lunge on everything the player carries. Returns true if anything got stripped. */
    private boolean fix(Player p, boolean deny) {
        PlayerInventory inv = p.getInventory();
        boolean stripped = false;
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            ItemStack out = deny ? strip(it) : restore(it);
            if (out != null) { inv.setItem(i, out); stripped |= deny; }
        }
        ItemStack cur = p.getItemOnCursor();
        ItemStack out = deny ? strip(cur) : restore(cur);
        if (out != null) { p.setItemOnCursor(out); stripped |= deny; }
        return stripped;
    }

    private ItemStack strip(ItemStack it) {
        if (it == null || it.isEmpty() || !it.containsEnchantment(lunge)) return null;
        ItemStack c = it.clone();
        ItemMeta m = c.getItemMeta();
        PersistentDataContainer pdc = m.getPersistentDataContainer();
        int lvl = Math.max(m.getEnchantLevel(lunge), pdc.getOrDefault(key, PersistentDataType.INTEGER, 0));
        m.removeEnchant(lunge);
        pdc.set(key, PersistentDataType.INTEGER, lvl);
        c.setItemMeta(m);
        return c;
    }

    private ItemStack restore(ItemStack it) {
        if (it == null || it.isEmpty() || !it.getPersistentDataContainer().has(key)) return null;
        Integer lvl = it.getPersistentDataContainer().get(key, PersistentDataType.INTEGER);
        if (lvl == null) return null;
        ItemStack c = it.clone();
        ItemMeta m = c.getItemMeta();
        m.getPersistentDataContainer().remove(key);
        if (lvl > 0) m.addEnchant(lunge, Math.max(lvl, m.getEnchantLevel(lunge)), true);
        c.setItemMeta(m);
        return c;
    }

    /** queue one check for next tick, however many events fire this tick */
    private void soon(Player p, boolean full) {
        UUID id = p.getUniqueId();
        Boolean q = pending.get(id);
        if (q != null) { if (full && !q) pending.put(id, true); return; }
        pending.put(id, full);
        Bukkit.getScheduler().runTask(this, () -> { Boolean f = pending.remove(id); apply(p, f != null && f); });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        var f = e.getFrom(); var t = e.getTo();
        if (f.getBlockX() != t.getBlockX() || f.getBlockY() != t.getBlockY() || f.getBlockZ() != t.getBlockZ()) soon(e.getPlayer(), false);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onTp(PlayerTeleportEvent e) { soon(e.getPlayer(), false); }
    @EventHandler public void onWorld(PlayerChangedWorldEvent e) { soon(e.getPlayer(), false); }
    @EventHandler public void onJoin(PlayerJoinEvent e) { apply(e.getPlayer(), true); }
    @EventHandler public void onRespawn(PlayerRespawnEvent e) { soon(e.getPlayer(), true); }
    @EventHandler public void onQuit(PlayerQuitEvent e) { UUID id = e.getPlayer().getUniqueId(); lastMsg.remove(id); lastDenied.remove(id); pending.remove(id); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onPickup(EntityPickupItemEvent e) { if (e.getEntity() instanceof Player p) soon(p, true); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onClick(InventoryClickEvent e) { if (e.getWhoClicked() instanceof Player p) soon(p, true); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onDrag(InventoryDragEvent e) { if (e.getWhoClicked() instanceof Player p) soon(p, true); }
    @EventHandler public void onClose(InventoryCloseEvent e) { if (e.getPlayer() instanceof Player p) soon(p, true); }
}
