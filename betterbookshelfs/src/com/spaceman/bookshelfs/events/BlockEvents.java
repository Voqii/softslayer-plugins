package com.spaceman.bookshelfs.events;

import com.spaceman.bookshelfs.Copying;
import com.spaceman.bookshelfs.Main;
import com.spaceman.bookshelfs.Pair;
import com.spaceman.bookshelfs.State;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

import static com.spaceman.bookshelfs.Main.*;

public class BlockEvents implements Listener {
    
    /*
     * voqii: permissions instead of keys. Upstream locked a shelf to the name of a tripwire hook, so anyone who
     * learned the name could make a key. Now:
     *  - betterbookshelfs.librarian: edit view-only shelves, and sneak + right-click with an empty hand to switch a
     *    shelf between open and view-only
     *  - betterbookshelfs.use (default true): open shelves for everyone, as before
     * Everyone else gets the view-only screen of a view-only shelf and can copy its books.
     */
    public static final String PERM_LIBRARIAN = "betterbookshelfs.librarian";
    public static final String PERM_USE = "betterbookshelfs.use";
    
    private static Pair<Inventory, Pair<State, String>> shelf(Location l) {
        return Main.inventories.getOrDefault(l, new Pair<>(null, new Pair<>(State.OPEN, null)));
    }
    
    private static boolean beingEdited(Location l) {
        return Main.viewers.values().stream().anyMatch(p -> p.getLeft().equals(l));
    }
    
    @EventHandler
    @SuppressWarnings("unused")
    public void Event(PlayerInteractEvent e) {
        if (!e.getAction().equals(Action.RIGHT_CLICK_BLOCK) || !Material.BOOKSHELF.equals(e.getClickedBlock().getType())
                || !EquipmentSlot.HAND.equals(e.getHand())) {
            return;
        }
        Player player = e.getPlayer();
        Location l = e.getClickedBlock().getLocation();
        boolean librarian = player.hasPermission(PERM_LIBRARIAN);
        
        if (player.isSneaking()) {
            // sneak + right-click with anything in hand stays vanilla (placing a block against the shelf)
            if (!librarian || !player.getInventory().getItemInMainHand().getType().isAir()) {
                return;
            }
            e.setCancelled(true);
            if (beingEdited(l)) {
                player.sendMessage(ChatColor.RED + "Can't change the state when somebody is looking in the bookshelf");
                return;
            }
            Pair<Inventory, Pair<State, String>> p = shelf(l);
            if (p.getRight().getLeft() == State.OPEN) {
                p.getRight().setLeft(State.VIEW);
                if (p.getRight().getRight() == null) {
                    // unused by this version; an older jar needs a lock to show VIEW shelves as view-only,
                    // and nobody can make a key for a random one
                    p.getRight().setRight(UUID.randomUUID().toString());
                }
                Copying.apply(p.getLeft(), Main.autoCopy);
                player.sendMessage(ChatColor.DARK_AQUA + "State has been set to " + ChatColor.BLUE + "VIEW"
                        + ChatColor.DARK_AQUA + ": everyone can read and copy, only librarians can change it");
            } else {
                p.getRight().setLeft(State.OPEN);
                p.getRight().setRight(null);
                player.sendMessage(ChatColor.DARK_AQUA + "State has been set to " + ChatColor.BLUE + "OPEN"
                        + ChatColor.DARK_AQUA + ": everyone can put books in and take them out");
            }
            player.playSound(player.getLocation(), Sound.BLOCK_CHEST_LOCKED, 1, 1);
            Main.inventories.put(l, p);
            Main.requestSave(l);
            return;
        }
        
        Pair<Inventory, Pair<State, String>> p = shelf(l);
        State state = p.getRight().getLeft();
        boolean edit = librarian || (state == State.OPEN && player.hasPermission(PERM_USE));
        if (!edit) {
            if (state == State.VIEW) {
                e.setCancelled(true);
                Inventory viewInv = Bukkit.createInventory(null, SHELF_SIZE, Main.NAME + " (view only)");
                if (p.getLeft() != null) {
                    viewInv.setContents(p.getLeft().getContents());
                }
                player.openInventory(viewInv);
            } else if (state == State.LOCKED) {
                player.sendMessage(ChatColor.RED + "This bookshelf has a lock");
                player.playSound(player.getLocation(), Sound.BLOCK_CHEST_LOCKED, 1, 1);
            }
            // OPEN without betterbookshelfs.use: it's just a bookshelf
            return;
        }
        if (beingEdited(l)) {
            player.sendMessage(ChatColor.RED + "Only 1 player can view a bookshelf");
            return;
        }
        e.setCancelled(true);
        Main.viewers.put(player.getUniqueId(), new Pair<>(l, p.getRight()));
        openBookshelf(player, l);
    }
    
    public static void openBookshelf(Player player, Location location) {
        if (Main.inventories.containsKey(location)) {
            Pair<Inventory, Pair<State, String>> p = Main.inventories.get(location);
            if (p.getLeft() == null) { // voqii: shelf locked before anyone opened it
                p.setLeft(Bukkit.createInventory(null, SHELF_SIZE, Main.NAME));
            }
            player.openInventory(p.getLeft());
        } else {
            Inventory inv = Bukkit.createInventory(null, SHELF_SIZE, Main.NAME);
            player.openInventory(inv);
        }
    }
    
    @EventHandler(priority = EventPriority.HIGHEST)
    @SuppressWarnings("unused")
    public void event(BlockPlaceEvent e) {
        if (e.getBlockAgainst().getType().equals(Material.BOOKSHELF) && !e.getPlayer().isSneaking()) {
            e.setCancelled(true);
        }
    }
    
    // voqii: MONITOR + ignoreCancelled, so a break WorldGuard (or anything) blocked no longer empties the shelf
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    @SuppressWarnings("unused")
    public void event(BlockBreakEvent e) {
        if (e.getBlock().getType().equals(Material.BOOKSHELF)) {
            
            if (Main.inventories.containsKey(e.getBlock().getLocation())) {
                
                Location l = e.getBlock().getLocation();
                
                for (UUID uuid : viewers.keySet()) {
                    if (viewers.get(uuid).getLeft().equals(l)) {
                        Player viewer = Bukkit.getPlayer(uuid);
                        if (viewer != null) {
                            viewer.closeInventory();
                        }
                        viewers.remove(uuid);
                        break;
                    }
                }
                
//                if (Main.inventories.get(l).getRight().getRight() != null) {
//                    ItemMeta meta = e.getPlayer().getInventory().getItemInMainHand().getItemMeta();
//                    if (meta != null) {
//                        if (meta.hasDisplayName()) {
//                            String name = meta.getDisplayName();
//                            if (!Main.inventories.get(l).getRight().getRight().equals(name)) {
//                                return;
//                            }
//                        } else {
//                            return;
//                        }
//                    } else {
//                        return;
//                    }
//                }
                
                Inventory inv = Main.inventories.get(l).getLeft();
                Main.inventories.remove(l);
                Main.requestSave(l.clone());
                if (inv == null) {
                    return;
                }
                
                l.setY(l.getY() + 0.5);
                
                for (ItemStack is : inv.getContents()) {
                    if (is == null) {
                        continue;
                    }
                    e.getPlayer().getWorld().dropItemNaturally(l, is);
                }
            }
        }
    }
    
    @EventHandler(priority = EventPriority.HIGHEST)
    @SuppressWarnings("unused")
    public void extend(BlockPistonExtendEvent e) {
        for (Block b : e.getBlocks()) {
            if (b.getType().equals(Material.BOOKSHELF)) {
                e.setCancelled(true);
                return;
            }
        }
    }
    
    @EventHandler(priority = EventPriority.HIGHEST)
    @SuppressWarnings("unused")
    public void retract(BlockPistonRetractEvent e) {
        for (Block b : e.getBlocks()) {
            if (b.getType().equals(Material.BOOKSHELF)) {
                e.setCancelled(true);
                return;
            }
        }
    }
}
