package dev.voqii.fishingbag;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.momirealms.customfishing.api.BukkitCustomFishingPlugin;
import net.momirealms.customfishing.api.mechanic.MechanicType;
import net.momirealms.customfishing.api.storage.user.UserData;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

/** 6-row menu: tabs on the top row, 45 content slots. Fish / Tackle Box are live views of the CustomFishing bag. */
public final class BagGui implements InventoryHolder, Listener {

    enum Tab { FISH, TACKLE, RODS }

    private static final int TAB_FISH = 2, TAB_TACKLE = 4, TAB_RODS = 6, PREV = 0, NEXT = 8, PER_PAGE = 45;
    /** the progression reads left to right, then on the next row */
    private static final int[] ROD_SLOTS = {19, 21, 23, 25, 37, 39, 41, 43};
    private static final Material TACKLE_ICON = Optional.ofNullable(Material.matchMaterial("COPPER_CHEST")).orElse(Material.CHEST);

    private final FishingBag plugin;
    private Inventory inv;
    private Tab tab;
    private int page;
    /** gui slot -> bag slot (Fish / Tackle Box) or rod id (Rods) */
    private final Map<Integer, Integer> bagSlots = new HashMap<>();
    private final Map<Integer, String> rodSlots = new HashMap<>();

    BagGui(FishingBag plugin) { this.plugin = plugin; }  // listener instance

    private BagGui(FishingBag plugin, Tab tab, int page) { this.plugin = plugin; this.tab = tab; this.page = page; }

    @Override public Inventory getInventory() { return inv; }

    static void open(FishingBag plugin, Player p, Tab tab, int page) {
        BagGui g = new BagGui(plugin, tab, page);
        g.inv = Bukkit.createInventory(g, 54, plugin.title);
        g.render(p);
        p.openInventory(g.inv);
    }

    // ---------- bag access ----------

    static Inventory bag(Player p) {
        Optional<UserData> ud = BukkitCustomFishingPlugin.getInstance().getStorageManager().getOnlineUser(p.getUniqueId());
        return ud.map(u -> u.holder().getInventory()).orElse(null);
    }

    static List<MechanicType> types(ItemStack it) {
        if (it == null || it.getType() == Material.AIR) return List.of();
        String id = BukkitCustomFishingPlugin.getInstance().getItemManager().getItemID(it);
        List<MechanicType> t = id == null ? null : MechanicType.getTypeByID(id);
        return t == null ? List.of() : t;
    }

    /** which tab a bag item shows under; null = not a fishing item */
    static Tab tabOf(ItemStack it) {
        List<MechanicType> t = types(it);
        if (t.contains(MechanicType.LOOT)) return Tab.FISH;
        if (t.contains(MechanicType.BAIT) || t.contains(MechanicType.HOOK) || t.contains(MechanicType.UTIL) || t.contains(MechanicType.ROD)) return Tab.TACKLE;
        if (it != null && it.getType() == Material.FISHING_ROD) return Tab.TACKLE;
        return null;
    }

    // ---------- drawing ----------

    private static ItemStack icon(Material m, Component name, List<Component> lore, boolean glow) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(name.decoration(TextDecoration.ITALIC, false));
        meta.lore(lore.stream().map(c -> c.decoration(TextDecoration.ITALIC, false)).toList());
        if (glow) meta.setEnchantmentGlintOverride(true);
        meta.addItemFlags(ItemFlag.values());
        it.setItemMeta(meta);
        return it;
    }

    private static Component t(String s, NamedTextColor c) { return Component.text(s, c); }

    private void render(Player p) {
        inv.clear(); bagSlots.clear(); rodSlots.clear();
        ItemStack pane = icon(Material.BLACK_STAINED_GLASS_PANE, Component.text(" "), List.of(), false);
        for (int i = 0; i < 9; i++) inv.setItem(i, pane);
        inv.setItem(TAB_FISH, icon(Material.COD, t("Fish", NamedTextColor.AQUA).decorate(TextDecoration.BOLD), List.of(t("Your catches.", NamedTextColor.GRAY)), tab == Tab.FISH));
        inv.setItem(TAB_TACKLE, icon(TACKLE_ICON, t("Tackle Box", NamedTextColor.GREEN).decorate(TextDecoration.BOLD),
                List.of(t("Bait, lures, hooks and spare gear.", NamedTextColor.GRAY), t("Bait in here is used automatically.", NamedTextColor.GRAY)), tab == Tab.TACKLE));
        inv.setItem(TAB_RODS, icon(Material.FISHING_ROD, t("Rods", NamedTextColor.GOLD).decorate(TextDecoration.BOLD),
                List.of(t("Unlock better rods as you fish.", NamedTextColor.GRAY)), tab == Tab.RODS));
        if (tab == Tab.RODS) renderRods(p); else renderBag(p);
    }

    private void renderBag(Player p) {
        Inventory bag = bag(p);
        if (bag == null) { inv.setItem(31, icon(Material.BARRIER, t("Your bag is still loading, try again.", NamedTextColor.RED), List.of(), false)); return; }
        List<Integer> shown = new ArrayList<>();
        for (int i = 0; i < bag.getSize(); i++) if (tabOf(bag.getItem(i)) == tab) shown.add(i);
        int pages = Math.max(1, (shown.size() + PER_PAGE - 1) / PER_PAGE);
        page = Math.min(page, pages - 1);
        for (int k = 0; k < PER_PAGE && page * PER_PAGE + k < shown.size(); k++) {
            int b = shown.get(page * PER_PAGE + k);
            inv.setItem(9 + k, bag.getItem(b).clone());
            bagSlots.put(9 + k, b);
        }
        long free = Arrays.stream(bag.getStorageContents()).filter(i -> i == null || i.getType() == Material.AIR).count();
        if (shown.isEmpty()) inv.setItem(31, icon(Material.LIGHT_GRAY_STAINED_GLASS_PANE,
                t(tab == Tab.FISH ? "No fish in your bag." : "Your tackle box is empty.", NamedTextColor.GRAY),
                List.of(t("Shift-click items in your inventory to store them.", NamedTextColor.DARK_GRAY)), false));
        if (page > 0) inv.setItem(PREV, icon(Material.ARROW, t("Previous page", NamedTextColor.YELLOW), List.of(), false));
        if (page < pages - 1) inv.setItem(NEXT, icon(Material.ARROW, t("Next page", NamedTextColor.YELLOW), List.of(), false));
        int tabSlot = tab == Tab.FISH ? TAB_FISH : TAB_TACKLE;
        ItemStack info = inv.getItem(tabSlot).clone();
        ItemMeta m = info.getItemMeta();
        List<Component> lore = new ArrayList<>(m.lore());
        lore.add(Component.empty());
        lore.add(t("Bag space free: " + free + " of " + bag.getSize(), NamedTextColor.DARK_AQUA).decoration(TextDecoration.ITALIC, false));
        lore.add(t("Click an item to take it out.", NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false));
        m.lore(lore); info.setItemMeta(m);
        inv.setItem(tabSlot, info);
    }

    private void renderRods(Player p) {
        boolean inWorld = plugin.isFishingWorld(p.getWorld());
        String sel = plugin.selected(p);
        int k = 0;
        for (FishingBag.Rod r : plugin.rods.values()) {
            if (k >= ROD_SLOTS.length) break;
            int slot = ROD_SLOTS[k++];
            if (k < ROD_SLOTS.length && k % 4 != 0 && k < plugin.rods.size())   // arrow to the next rod in the row
                inv.setItem(slot + 1, icon(Material.LIGHT_GRAY_STAINED_GLASS_PANE, Component.text(" "), List.of(), false));
            FishingBag.State st = plugin.state(p, r);
            List<Component> lore = new ArrayList<>();
            if (st == FishingBag.State.COMING_SOON) {
                for (String d : r.description()) lore.add(FishingBag.MM.deserialize(d));
                if (lore.isEmpty()) lore.add(t("Coming soon.", NamedTextColor.DARK_GRAY));
                inv.setItem(slot, icon(Material.GRAY_DYE, r.name() == null ? t("???", NamedTextColor.GRAY) : FishingBag.MM.deserialize(r.name()), lore, false));
                continue;
            }
            ItemStack it = plugin.buildRaw(p, r);
            if (it == null) continue;
            ItemMeta m = it.getItemMeta();
            m.displayName(plugin.displayName(p, r));
            for (String d : r.description()) lore.add(FishingBag.MM.deserialize(d));
            lore.add(Component.empty());
            boolean equipped = r.id().equals(sel) && plugin.hasInstance(p);
            switch (st) {
                case NEEDS_PREVIOUS -> {
                    lore.add(t("LOCKED", NamedTextColor.RED).decorate(TextDecoration.BOLD));
                    lore.add(t("Unlock ", NamedTextColor.GRAY).append(plugin.displayName(p, plugin.previous(r))).append(t(" first.", NamedTextColor.GRAY)));
                    requirementLines(p, r, lore);
                }
                case IN_PROGRESS -> {
                    lore.add(t("LOCKED", NamedTextColor.RED).decorate(TextDecoration.BOLD));
                    requirementLines(p, r, lore);
                    costLines(p, r, lore);
                }
                case READY -> {
                    lore.add(t("READY TO UNLOCK", NamedTextColor.YELLOW).decorate(TextDecoration.BOLD));
                    costLines(p, r, lore);
                    lore.add(t("Click to unlock.", NamedTextColor.YELLOW));
                }
                default -> {
                    if (equipped) {
                        lore.add(t("EQUIPPED", NamedTextColor.GREEN).decorate(TextDecoration.BOLD));
                        lore.add(t("Click to put it away.", NamedTextColor.GRAY));
                        m.setEnchantmentGlintOverride(true);
                    } else if (!inWorld) {
                        lore.add(t("Unlocked", NamedTextColor.GREEN));
                        lore.add(t("Only usable in the fishing world.", NamedTextColor.GRAY));
                    } else {
                        lore.add(t("Unlocked", NamedTextColor.GREEN));
                        lore.add(t("Click to equip.", NamedTextColor.YELLOW));
                    }
                }
            }
            m.lore(lore.stream().map(c -> c.decoration(TextDecoration.ITALIC, false)).toList());
            m.addItemFlags(ItemFlag.values());
            it.setItemMeta(m);
            if (st == FishingBag.State.NEEDS_PREVIOUS || st == FishingBag.State.IN_PROGRESS) it.setType(Material.GRAY_DYE);
            inv.setItem(slot, it);
            rodSlots.put(slot, r.id());
        }
        inv.setItem(49, icon(Material.BOOK, t("How rods work", NamedTextColor.GOLD), List.of(
                t("Each rod unlocks the next one.", NamedTextColor.GRAY),
                t("Catch fish to fill the bars, then", NamedTextColor.GRAY),
                t("pay the scales to unlock it for good.", NamedTextColor.GRAY),
                Component.empty(),
                t("Equipped rods live in your hotbar", NamedTextColor.GRAY),
                t("while you're in the fishing world.", NamedTextColor.GRAY),
                t("They can't be dropped or stored, and", NamedTextColor.GRAY),
                t("they stay behind when you leave.", NamedTextColor.GRAY)), false));
    }

    private void requirementLines(Player p, FishingBag.Rod r, List<Component> lore) {
        for (FishingBag.Req q : r.requires()) {
            int have = plugin.progress(p, q);
            boolean done = have >= q.catches();
            lore.add(t((done ? "✔ " : "") + "Catch " + q.catches() + " " + q.label(), done ? NamedTextColor.GREEN : NamedTextColor.GRAY));
            lore.add(bar(have, q.catches()).append(t("  " + Math.min(have, q.catches()) + " / " + q.catches(), NamedTextColor.GRAY)));
        }
    }

    private void costLines(Player p, FishingBag.Rod r, List<Component> lore) {
        if (r.cost().isEmpty()) return;
        lore.add(t("Cost:", NamedTextColor.GOLD));
        for (FishingBag.Cost c : r.cost()) {
            int have = plugin.countScales(p, c);
            lore.add(t("  " + c.amount() + " " + c.name() + "  (you have " + have + ")", have >= c.amount() ? NamedTextColor.GREEN : NamedTextColor.RED));
        }
    }

    private static Component bar(int have, int need) {
        int filled = need <= 0 ? 10 : Math.min(10, have * 10 / need);
        return Component.text("|".repeat(filled), NamedTextColor.GREEN).append(Component.text("|".repeat(10 - filled), NamedTextColor.DARK_GRAY));
    }

    // ---------- clicks ----------

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder(false) instanceof BagGui g)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        int raw = e.getRawSlot();
        if (raw >= 54) { // player's own inventory: shift-click stores into the bag
            if (e.getClick() == ClickType.SHIFT_LEFT || e.getClick() == ClickType.SHIFT_RIGHT) g.store(p, e.getSlot());
            return;
        }
        if (raw == TAB_FISH) { g.tab = Tab.FISH; g.page = 0; }
        else if (raw == TAB_TACKLE) { g.tab = Tab.TACKLE; g.page = 0; }
        else if (raw == TAB_RODS) { g.tab = Tab.RODS; g.page = 0; }
        else if (raw == PREV && g.page > 0) g.page--;
        else if (raw == NEXT) g.page++;
        else if (g.tab == Tab.RODS && g.rodSlots.containsKey(raw)) g.clickRod(p, g.rodSlots.get(raw));
        else if (g.bagSlots.containsKey(raw)) g.take(p, g.bagSlots.get(raw));
        else return;
        p.playSound(p.getLocation(), "minecraft:ui.button.click", 0.4f, 1.2f);
        g.render(p);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder(false) instanceof BagGui) e.setCancelled(true);
    }

    private void take(Player p, int bagSlot) {
        Inventory bag = bag(p);
        if (bag == null) return;
        ItemStack it = bag.getItem(bagSlot);
        if (it == null || tabOf(it) != tab) return;
        Map<Integer, ItemStack> left = p.getInventory().addItem(it.clone());
        bag.setItem(bagSlot, left.isEmpty() ? null : left.get(0));
        if (!left.isEmpty()) p.sendMessage(t("Your inventory is full.", NamedTextColor.RED));
    }

    private void store(Player p, int playerSlot) {
        ItemStack it = p.getInventory().getItem(playerSlot);
        if (it == null || it.getType() == Material.AIR) return;
        if (plugin.isRod(it)) { p.sendMessage(t("Your bag rods can't be stored. Put it away from the Rods tab.", NamedTextColor.RED)); return; }
        if (tabOf(it) == null) { p.sendMessage(t("Only fish, bait and fishing gear go in the fishing bag.", NamedTextColor.RED)); return; }
        Inventory bag = bag(p);
        if (bag == null) return;
        Map<Integer, ItemStack> left = bag.addItem(it.clone());
        p.getInventory().setItem(playerSlot, left.isEmpty() ? null : left.get(0));
        if (!left.isEmpty()) p.sendMessage(t("Your fishing bag is full.", NamedTextColor.RED));
        p.playSound(p.getLocation(), "minecraft:item.armor.equip_leather", 0.6f, 1f);
        render(p);
    }

    private void clickRod(Player p, String id) {
        FishingBag.Rod r = plugin.rods.get(id);
        if (r == null) return;
        FishingBag.State st = plugin.state(p, r);
        if (st == FishingBag.State.READY) {
            FishingBag.Cost missing = plugin.pay(p, r);
            if (missing != null) { p.sendMessage(t("You need " + missing.amount() + " " + missing.name() + " in your inventory.", NamedTextColor.RED)); return; }
            plugin.markUnlocked(p.getUniqueId(), r.id());
            plugin.savePlayers();
            p.sendMessage(t("Unlocked ", NamedTextColor.GREEN).append(plugin.displayName(p, r)).append(t("!", NamedTextColor.GREEN)));
            p.playSound(p.getLocation(), "minecraft:ui.toast.challenge_complete", 0.8f, 1f);
            return;
        }
        if (st != FishingBag.State.UNLOCKED) { p.sendMessage(t("That rod is still locked.", NamedTextColor.RED)); return; }
        if (id.equals(plugin.selected(p)) && plugin.hasInstance(p)) {
            plugin.stripRods(p);
            plugin.setSelected(p, null);
            p.sendMessage(t("Rod put away.", NamedTextColor.GRAY));
            return;
        }
        if (!plugin.isFishingWorld(p.getWorld())) { p.sendMessage(t("You can only use your bag rods in the fishing world.", NamedTextColor.RED)); return; }
        String prev = plugin.selected(p);
        plugin.setSelected(p, id);
        plugin.stripRods(p);
        String err = plugin.giveSelected(p);
        if (err != null) { plugin.setSelected(p, prev); p.sendMessage(t(err, NamedTextColor.RED)); return; }
        p.sendMessage(t("Equipped ", NamedTextColor.GRAY).append(plugin.displayName(p, r)).append(t(".", NamedTextColor.GRAY)));
    }
}
