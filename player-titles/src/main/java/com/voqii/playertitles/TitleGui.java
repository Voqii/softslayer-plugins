package com.voqii.playertitles;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class TitleGui implements Listener {
    private static final int PER_PAGE = 45;
    private final PlayerTitles plugin;

    public TitleGui(PlayerTitles plugin) { this.plugin = plugin; }

    static class Holder implements InventoryHolder {
        final Map<Integer, String> slots = new HashMap<>();
        final int page;
        Inventory inv;
        Holder(int page) { this.page = page; }
        @Override public @NotNull Inventory getInventory() { return inv; }
    }

    private static Component plain(String s, NamedTextColor c) {
        return Component.text(s, c).decoration(TextDecoration.ITALIC, false);
    }

    public void open(Player p, int page) {
        List<Title> mine = new ArrayList<>(), locked = new ArrayList<>();
        for (Title t : plugin.definitions().values()) {
            if (plugin.store().has(p.getUniqueId(), t.id())) mine.add(t);
            else if (!t.hidden()) locked.add(t);
        }
        List<Title> all = new ArrayList<>(mine);
        all.addAll(locked);
        int pages = Math.max(1, (all.size() + PER_PAGE - 1) / PER_PAGE);
        page = Math.max(0, Math.min(page, pages - 1));

        Holder h = new Holder(page);
        Inventory inv = Bukkit.createInventory(h, 54, Component.text("Titles  " + mine.size() + "/" + plugin.definitions().size()));
        h.inv = inv;
        String wearing = plugin.store().equipped(p.getUniqueId());
        for (int i = 0; i < PER_PAGE; i++) {
            int idx = page * PER_PAGE + i;
            if (idx >= all.size()) break;
            Title t = all.get(idx);
            boolean has = plugin.store().has(p.getUniqueId(), t.id());
            ItemStack it = new ItemStack(has ? Material.NAME_TAG : Material.GRAY_DYE);
            ItemMeta m = it.getItemMeta();
            List<Component> lore = new ArrayList<>();
            if (has) {
                m.displayName(plugin.component(t.display()).decoration(TextDecoration.ITALIC, false));
            } else {
                m.displayName(plain(plugin.plain(t.display()), NamedTextColor.DARK_GRAY));
            }
            if (!t.description().isBlank()) lore.add(plain(t.description(), NamedTextColor.GRAY));
            if (t.unique()) lore.add(plain("One of a kind", NamedTextColor.LIGHT_PURPLE));
            if (!has && t.earnable()) {
                double v = plugin.earner().value(p, t);
                lore.add(plain("Progress: " + fmt(v) + " / " + fmt(t.atLeast()), NamedTextColor.AQUA));
            }
            lore.add(Component.empty());
            if (!has) {
                lore.add(plain("Locked", NamedTextColor.RED));
            } else if (t.id().equals(wearing)) {
                lore.add(plain("Equipped (click to remove)", NamedTextColor.GREEN));
                m.setEnchantmentGlintOverride(true);
            } else {
                lore.add(plain("Click to equip", NamedTextColor.YELLOW));
            }
            m.lore(lore);
            it.setItemMeta(m);
            inv.setItem(i, it);
            if (has) h.slots.put(i, t.id());
        }
        inv.setItem(49, button(Material.BARRIER, "Remove title", NamedTextColor.RED));
        if (page > 0) inv.setItem(45, button(Material.ARROW, "Previous page", NamedTextColor.WHITE));
        if (page < pages - 1) inv.setItem(53, button(Material.ARROW, "Next page", NamedTextColor.WHITE));
        p.openInventory(inv);
    }

    private static String fmt(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.format("%.1f", d);
    }

    private ItemStack button(Material mat, String name, NamedTextColor c) {
        ItemStack it = new ItemStack(mat);
        ItemMeta m = it.getItemMeta();
        m.displayName(plain(name, c));
        it.setItemMeta(m);
        return it;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory() || !(e.getWhoClicked() instanceof Player p)) return;
        int s = e.getRawSlot();
        if (s == 45 && h.page > 0) { open(p, h.page - 1); return; }
        if (s == 53 && e.getCurrentItem() != null) { open(p, h.page + 1); return; }
        if (s == 49) { plugin.unequip(p); open(p, h.page); return; }
        String id = h.slots.get(s);
        if (id == null) return;
        if (id.equals(plugin.store().equipped(p.getUniqueId()))) plugin.unequip(p);
        else plugin.equip(p, id);
        open(p, h.page);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }
}
