package dev.voqii.fishingbag;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;

/**
 * Keeps instance rods inside the fishing world: no dropping, storing, trading, framing or bundling, and they are
 * taken away BEFORE any teleport out (so a shared Multiverse-Inventories group never carries one across),
 * on logout, and on respawn elsewhere. Coming back (world change, join, respawn) gives the selected rod again.
 */
public final class RodGuard implements Listener {

    private final FishingBag plugin;

    RodGuard(FishingBag plugin) { this.plugin = plugin; }

    private void deny(Player p) { p.sendActionBar(Component.text("Your rods stay with you in the fishing world.", NamedTextColor.RED)); }

    private static boolean isBundle(ItemStack it) { return it != null && it.getType().name().endsWith("BUNDLE"); }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        ItemStack cur = e.getCurrentItem(), cursor = e.getCursor();
        ItemStack hot = e.getHotbarButton() >= 0 ? p.getInventory().getItem(e.getHotbarButton()) : null;
        if (e.getClick() == ClickType.SWAP_OFFHAND) hot = p.getInventory().getItemInOffHand();
        boolean rodInvolved = plugin.isRod(cur) || plugin.isRod(cursor) || plugin.isRod(hot);
        if (!rodInvolved) return;
        if (e.getInventory().getHolder(false) instanceof BagGui) return; // our menu handles its own clicks
        // bundles: no putting the rod in one, no pulling it out into one
        if ((plugin.isRod(cursor) && isBundle(cur)) || (plugin.isRod(cur) && isBundle(cursor))) { e.setCancelled(true); deny(p); return; }
        if (e.getAction() == InventoryAction.DROP_ALL_SLOT || e.getAction() == InventoryAction.DROP_ONE_SLOT
                || e.getAction() == InventoryAction.DROP_ALL_CURSOR || e.getAction() == InventoryAction.DROP_ONE_CURSOR) {
            if (plugin.isRod(cur) || plugin.isRod(cursor)) { e.setCancelled(true); deny(p); }
            return;
        }
        InventoryView view = e.getView();
        Inventory top = view.getTopInventory();
        boolean onlyOwnInventory = top.getType() == InventoryType.CRAFTING; // player inventory screen (2x2 grid on top)
        Inventory clicked = e.getClickedInventory();
        if (onlyOwnInventory) {
            // the 2x2 crafting grid and its result slot are the "top" here
            if (clicked == top) { e.setCancelled(true); deny(p); }
            else if (e.isShiftClick() && plugin.isRod(cur)) { /* shift inside own inventory moves between hotbar/storage only */ }
            return;
        }
        // any other container is open: the rod may only move inside the player's own inventory
        if (clicked == top) { e.setCancelled(true); deny(p); return; }
        if (e.isShiftClick() && plugin.isRod(cur)) { e.setCancelled(true); deny(p); return; }
        if (e.getAction() == InventoryAction.COLLECT_TO_CURSOR) { e.setCancelled(true); }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        if (!plugin.isRod(e.getOldCursor())) return;
        int topSize = e.getView().getTopInventory().getSize();
        for (int raw : e.getRawSlots()) if (raw < topSize) { e.setCancelled(true); if (e.getWhoClicked() instanceof Player p) deny(p); return; }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (plugin.isRod(e.getItemDrop().getItemStack())) { e.setCancelled(true); deny(e.getPlayer()); }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFrame(PlayerInteractEntityEvent e) {
        ItemStack hand = e.getPlayer().getInventory().getItem(e.getHand());
        if (plugin.isRod(hand) && (e.getRightClicked() instanceof ItemFrame || e.getRightClicked() instanceof org.bukkit.entity.Allay)) { e.setCancelled(true); deny(e.getPlayer()); }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onStand(PlayerArmorStandManipulateEvent e) {
        if (plugin.isRod(e.getPlayerItem())) { e.setCancelled(true); deny(e.getPlayer()); }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent e) {
        e.getDrops().removeIf(plugin::isRod);
        e.getItemsToKeep().removeIf(plugin::isRod);
    }

    // ---------- worlds ----------

    /** before the teleport happens, so inventory-sharing plugins never see the rod in another world */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        if (e.getTo() == null || e.getTo().getWorld() == e.getFrom().getWorld()) return;
        if (!plugin.isFishingWorld(e.getTo().getWorld())) plugin.stripRods(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onWorldChange(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        if (!plugin.isFishingWorld(p.getWorld())) { plugin.stripRods(p); return; }
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline() && plugin.isFishingWorld(p.getWorld())) plugin.giveSelected(p); }, 5L);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) { plugin.stripRods(e.getPlayer()); }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        plugin.stripRods(p);
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline() && plugin.isFishingWorld(p.getWorld())) plugin.giveSelected(p); }, 40L);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) return;
            if (plugin.isFishingWorld(p.getWorld())) plugin.giveSelected(p); else plugin.stripRods(p);
        });
    }

    /** crafting with the rod (e.g. carrot on a stick) is blocked by the grid rule; this catches anything else */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCraft(PrepareItemCraftEvent e) {
        for (ItemStack it : e.getInventory().getMatrix()) if (plugin.isRod(it)) { e.getInventory().setResult(new ItemStack(Material.AIR)); return; }
    }
}
