package dev.voqii.fishingbag;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.momirealms.customfishing.api.BukkitCustomFishingPlugin;
import net.momirealms.customfishing.api.event.CustomFishingReloadEvent;
import net.momirealms.customfishing.api.event.FishingResultEvent;
import net.momirealms.customfishing.api.mechanic.context.Context;
import net.momirealms.customfishing.api.mechanic.loot.Loot;
import net.momirealms.customfishing.api.storage.user.UserData;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.regex.Pattern;

public final class FishingBag extends JavaPlugin implements Listener {

    static final MiniMessage MM = MiniMessage.miniMessage();

    /** catches of fish that carry any of {@code groups} and (if set) any of {@code tiers} */
    record Req(Set<String> groups, Set<String> tiers, int catches, String label) {}
    record Cost(String scale, int amount, String name, Pattern match) {}
    record Rod(String id, String item, String name, List<String> description, List<Req> requires, List<Cost> cost, boolean comingSoon) {
        boolean vanilla() { return "vanilla".equalsIgnoreCase(item); }
    }
    enum State { UNLOCKED, READY, IN_PROGRESS, NEEDS_PREVIOUS, COMING_SOON }

    NamespacedKey rodKey;
    final LinkedHashMap<String, Rod> rods = new LinkedHashMap<>();
    Set<String> fishingWorlds = Set.of();
    int hotbarSlot = 8;
    boolean unbreakable = true;
    Component title;

    private File playersFile;
    private YamlConfiguration players;
    private boolean dirty;
    /** group -> loot ids that carry it; rebuilt when CustomFishing reloads */
    private Map<String, Set<String>> lootByGroup;

    @Override
    public void onEnable() {
        rodKey = new NamespacedKey(this, "rod");
        saveDefaultConfig();
        loadSettings();
        playersFile = new File(getDataFolder(), "players.yml");
        players = YamlConfiguration.loadConfiguration(playersFile);
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getPluginManager().registerEvents(new BagGui(this), this);
        Bukkit.getPluginManager().registerEvents(new RodGuard(this), this);
        // every 5s: nobody outside a fishing world keeps a rod; inside one, a rod that broke or went missing comes back
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!isFishingWorld(p.getWorld())) stripRods(p);
                else if (selected(p) != null && !hasInstance(p) && !(p.getOpenInventory().getTopInventory().getHolder(false) instanceof BagGui)) giveSelected(p);
            }
            if (dirty) savePlayers();
        }, 100L, 100L);
    }

    @Override
    public void onDisable() { if (dirty) savePlayers(); }

    void loadSettings() {
        reloadConfig();
        var c = getConfig();
        fishingWorlds = new HashSet<>(c.getStringList("fishing-worlds"));
        hotbarSlot = Math.max(1, Math.min(9, c.getInt("hotbar-slot", 9))) - 1;
        unbreakable = c.getBoolean("unbreakable-rods", true);
        title = MM.deserialize(c.getString("title", "<dark_aqua>Fishing Bag"));
        Map<String, Set<String>> areas = new HashMap<>();
        ConfigurationSection as = c.getConfigurationSection("areas");
        if (as != null) for (String a : as.getKeys(false)) areas.put(a, new HashSet<>(as.getStringList(a)));
        rods.clear();
        ConfigurationSection rs = c.getConfigurationSection("rods");
        if (rs != null) for (String id : rs.getKeys(false)) {
            ConfigurationSection r = rs.getConfigurationSection(id);
            if (r == null) continue;
            List<Req> reqs = new ArrayList<>();
            for (Map<?, ?> m : r.getMapList("requires")) {
                String area = String.valueOf(m.get("area"));
                Set<String> groups = areas.containsKey(area) ? areas.get(area) : new HashSet<>(Set.of(area));
                Set<String> tiers = new HashSet<>();
                if (m.get("tiers") instanceof List<?> l) for (Object o : l) tiers.add(String.valueOf(o));
                int n = m.get("catches") instanceof Number num ? num.intValue() : 0;
                String label = m.get("label") != null ? String.valueOf(m.get("label")) : cap(area) + " fish";
                reqs.add(new Req(groups, tiers, n, label));
            }
            List<Cost> cost = new ArrayList<>();
            for (Map<?, ?> m : r.getMapList("cost")) {
                String scale = String.valueOf(m.get("scale"));
                int n = m.get("amount") instanceof Number num ? num.intValue() : 1;
                String name = m.get("name") != null ? String.valueOf(m.get("name")) : scale;
                // the scale items are vanilla items with custom_data={silver_scale:1}
                cost.add(new Cost(scale, n, name, Pattern.compile("[{,]\\s*\"?" + Pattern.quote(scale) + "\"?\\s*:")));
            }
            String node = "fishingbag.rod." + id;   // default-false so ops don't get every rod for free
            if (Bukkit.getPluginManager().getPermission(node) == null)
                Bukkit.getPluginManager().addPermission(new org.bukkit.permissions.Permission(node, org.bukkit.permissions.PermissionDefault.FALSE));
            rods.put(id, new Rod(id, r.getString("item", "vanilla"), r.getString("name"), r.getStringList("description"), reqs, cost, r.getBoolean("coming-soon")));
        }
        lootByGroup = null;
    }

    private static String cap(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    boolean isFishingWorld(World w) { return w != null && fishingWorlds.contains(w.getName()); }

    // ---------- progress ----------

    private Map<String, Set<String>> lootByGroup() {
        if (lootByGroup == null) {
            Map<String, Set<String>> m = new HashMap<>();
            for (Loot loot : BukkitCustomFishingPlugin.getInstance().getLootManager().getRegisteredLoots()) {
                String[] gs = loot.lootGroup();
                if (gs != null) for (String g : gs) m.computeIfAbsent(g, k -> new HashSet<>()).add(loot.id());
            }
            lootByGroup = m;
        }
        return lootByGroup;
    }

    int progress(Player p, Req r) {
        Optional<UserData> ud = BukkitCustomFishingPlugin.getInstance().getStorageManager().getOnlineUser(p.getUniqueId());
        if (ud.isEmpty()) return 0;
        Set<String> ids = new HashSet<>();
        for (String g : r.groups()) ids.addAll(lootByGroup().getOrDefault(g, Set.of()));
        if (!r.tiers().isEmpty()) {
            Set<String> tierIds = new HashSet<>();
            for (String t : r.tiers()) tierIds.addAll(lootByGroup().getOrDefault(t, Set.of()));
            ids.retainAll(tierIds);
        }
        int n = 0;
        for (String id : ids) n += ud.get().statistics().getAmount(id);
        return n;
    }

    boolean requirementsMet(Player p, Rod r) {
        for (Req q : r.requires()) if (progress(p, q) < q.catches()) return false;
        return true;
    }

    private List<String> unlockedList(UUID u) { return players.getStringList(u + ".unlocked"); }

    boolean isUnlocked(Player p, Rod r) {
        if (r.comingSoon()) return false;
        if (p.hasPermission("fishingbag.rod." + r.id())) return true;
        if (r.requires().isEmpty() && r.cost().isEmpty()) return true;   // the starter rod
        return unlockedList(p.getUniqueId()).contains(r.id());
    }

    Rod previous(Rod r) {
        Rod prev = null;
        for (Rod x : rods.values()) { if (x == r) return prev; if (!x.comingSoon()) prev = x; }
        return null;
    }

    State state(Player p, Rod r) {
        if (r.comingSoon()) return State.COMING_SOON;
        if (isUnlocked(p, r)) return State.UNLOCKED;
        Rod prev = previous(r);
        if (prev != null && !isUnlocked(p, prev)) return State.NEEDS_PREVIOUS;
        if (!requirementsMet(p, r)) return State.IN_PROGRESS;
        if (r.cost().isEmpty()) { markUnlocked(p.getUniqueId(), r.id()); return State.UNLOCKED; }
        return State.READY;
    }

    void markUnlocked(UUID u, String id) {
        List<String> l = new ArrayList<>(unlockedList(u));
        if (!l.contains(id)) { l.add(id); players.set(u + ".unlocked", l); dirty = true; }
    }

    // ---------- scales (cost) ----------

    boolean isScale(ItemStack it, Cost c) {
        if (it == null || it.getType() == Material.AIR || !it.hasItemMeta()) return false;
        return c.match().matcher(it.getItemMeta().getAsComponentString()).find();
    }

    int countScales(Player p, Cost c) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) if (isScale(it, c)) n += it.getAmount();
        return n;
    }

    /** takes every cost from the inventory, all or nothing. returns the first missing cost, or null when paid */
    Cost pay(Player p, Rod r) {
        for (Cost c : r.cost()) if (countScales(p, c) < c.amount()) return c;
        Inventory inv = p.getInventory();
        for (Cost c : r.cost()) {
            int left = c.amount();
            for (int i = 0; i < inv.getSize() && left > 0; i++) {
                ItemStack it = inv.getItem(i);
                if (!isScale(it, c)) continue;
                int take = Math.min(left, it.getAmount());
                it.setAmount(it.getAmount() - take);
                inv.setItem(i, it.getAmount() <= 0 ? null : it);
                left -= take;
            }
        }
        return null;
    }

    @EventHandler
    public void onCfReload(CustomFishingReloadEvent e) { lootByGroup = null; }

    /** tells the player once when a rod becomes unlockable (or unlocks by itself) */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCatch(FishingResultEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!p.isOnline()) return;
            List<String> told = new ArrayList<>(players.getStringList(p.getUniqueId() + ".told"));
            for (Rod r : rods.values()) {
                if (r.requires().isEmpty() || told.contains(r.id())) continue;
                State s = state(p, r);
                if (s != State.UNLOCKED && s != State.READY) continue;
                told.add(r.id());
                Component msg = Component.text("Fishing bag: ", NamedTextColor.DARK_AQUA).append(displayName(p, r));
                msg = s == State.UNLOCKED ? msg.append(Component.text(" unlocked! Equip it from /fishingbag rods.", NamedTextColor.GRAY))
                        : msg.append(Component.text(" is ready to unlock. Open /fishingbag rods.", NamedTextColor.GRAY));
                p.sendMessage(msg);
                p.playSound(p.getLocation(), "minecraft:ui.toast.challenge_complete", 0.8f, 1f);
            }
            players.set(p.getUniqueId() + ".told", told);
            dirty = true;
        }, 2L);
    }

    // ---------- selection + instance rods ----------

    String selected(Player p) { return players.getString(p.getUniqueId() + ".selected"); }

    void setSelected(Player p, String id) { players.set(p.getUniqueId() + ".selected", id); dirty = true; }

    void savePlayers() {
        try { players.save(playersFile); dirty = false; } catch (IOException ex) { getLogger().warning("Could not save players.yml: " + ex.getMessage()); }
    }

    boolean isRod(ItemStack it) {
        if (it == null || it.getType() == Material.AIR || !it.hasItemMeta()) return false;
        return it.getItemMeta().getPersistentDataContainer().has(rodKey, PersistentDataType.STRING);
    }

    String rodId(ItemStack it) {
        return isRod(it) ? it.getItemMeta().getPersistentDataContainer().get(rodKey, PersistentDataType.STRING) : null;
    }

    Component displayName(Player p, Rod r) {
        if (r.name() != null) return MM.deserialize(r.name()).decoration(TextDecoration.ITALIC, false);
        ItemStack it = buildRaw(p, r);
        Component n = it == null ? null : it.getItemMeta().displayName();
        return n != null ? n : Component.text(r.id());
    }

    /** the rod item without our tag (also used for the menu icon) */
    ItemStack buildRaw(Player p, Rod r) {
        if (r.comingSoon()) return new ItemStack(Material.FISHING_ROD);
        if (r.vanilla()) {
            ItemStack it = new ItemStack(Material.FISHING_ROD);
            ItemMeta m = it.getItemMeta();
            if (r.name() != null) m.displayName(MM.deserialize(r.name()).decoration(TextDecoration.ITALIC, false));
            it.setItemMeta(m);
            return it;
        }
        try {
            return BukkitCustomFishingPlugin.getInstance().getItemManager().buildInternal(Context.player(p), r.item());
        } catch (Exception ex) {
            getLogger().warning("Rod '" + r.id() + "': CustomFishing has no item '" + r.item() + "'");
            return null;
        }
    }

    ItemStack buildInstance(Player p, Rod r) {
        ItemStack it = buildRaw(p, r);
        if (it == null) return null;
        ItemMeta m = it.getItemMeta();
        m.getPersistentDataContainer().set(rodKey, PersistentDataType.STRING, r.id());
        if (unbreakable) { m.setUnbreakable(true); m.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_UNBREAKABLE); }
        List<Component> lore = m.lore() == null ? new ArrayList<>() : new ArrayList<>(m.lore());
        lore.add(Component.empty());
        lore.add(Component.text("From your fishing bag: stays in the fishing world", NamedTextColor.DARK_AQUA).decoration(TextDecoration.ITALIC, false));
        m.lore(lore);
        it.setItemMeta(m);
        return it;
    }

    boolean hasInstance(Player p) {
        for (ItemStack it : p.getInventory().getContents()) if (isRod(it)) return true;
        return isRod(p.getItemOnCursor());
    }

    /** removes every bag rod the player carries anywhere; returns how many */
    int stripRods(Player p) {
        int n = 0;
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) if (isRod(inv.getItem(i))) { inv.setItem(i, null); n++; }
        if (isRod(p.getItemOnCursor())) { p.setItemOnCursor(null); n++; }
        Inventory ec = p.getEnderChest();
        for (int i = 0; i < ec.getSize(); i++) if (isRod(ec.getItem(i))) { ec.setItem(i, null); n++; }
        return n;
    }

    /** puts the selected rod in the hotbar if the player is in a fishing world and doesn't already have it */
    String giveSelected(Player p) {
        if (!isFishingWorld(p.getWorld())) return "You can only use your bag rods in the fishing world.";
        String sel = selected(p);
        Rod r = sel == null ? null : rods.get(sel);
        if (r == null) return null;
        if (!isUnlocked(p, r)) { setSelected(p, null); return null; }
        for (ItemStack it : p.getInventory().getContents()) if (r.id().equals(rodId(it))) return null;
        stripRods(p);
        ItemStack rod = buildInstance(p, r);
        if (rod == null) return "That rod is not set up correctly, tell staff.";
        var inv = p.getInventory();
        int slot = -1;
        if (inv.getItem(hotbarSlot) == null || inv.getItem(hotbarSlot).getType() == Material.AIR) slot = hotbarSlot;
        else for (int i = 0; i < 9; i++) if (inv.getItem(i) == null || inv.getItem(i).getType() == Material.AIR) { slot = i; break; }
        if (slot < 0) slot = inv.firstEmpty();
        if (slot < 0) return "Your inventory is full. Make room for the rod.";
        inv.setItem(slot, rod);
        return null;
    }

    // ---------- commands ----------

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] args) {
        if (cmd.getName().equals("fishingbagadmin")) return admin(s, args);
        if (!(s instanceof Player p)) { s.sendMessage("Players only."); return true; }
        BagGui.open(this, p, BagGui.Tab.TACKLE, 0);   // /tacklebox
        return true;
    }

    private boolean admin(CommandSender s, String[] a) {
        if (a.length == 1 && a[0].equalsIgnoreCase("reload")) {
            loadSettings();
            s.sendMessage(Component.text("FishingBag reloaded: " + rods.size() + " rods.", NamedTextColor.GREEN));
            return true;
        }
        if (a.length >= 2 && (a[0].equalsIgnoreCase("unlock") || a[0].equalsIgnoreCase("reset") || a[0].equalsIgnoreCase("info"))) {
            OfflinePlayer t = Bukkit.getOfflinePlayerIfCached(a[1]);
            if (t == null) { s.sendMessage(Component.text("Unknown player " + a[1], NamedTextColor.RED)); return true; }
            UUID u = t.getUniqueId();
            switch (a[0].toLowerCase(Locale.ROOT)) {
                case "unlock" -> {
                    if (a.length < 3 || !rods.containsKey(a[2])) { s.sendMessage(Component.text("Rods: " + rods.keySet(), NamedTextColor.RED)); return true; }
                    markUnlocked(u, a[2]);
                    s.sendMessage(Component.text("Unlocked " + a[2] + " for " + a[1] + ".", NamedTextColor.GREEN));
                }
                case "reset" -> {
                    if (a.length >= 3) {
                        List<String> l = new ArrayList<>(unlockedList(u)); l.remove(a[2]); players.set(u + ".unlocked", l);
                        List<String> told = new ArrayList<>(players.getStringList(u + ".told")); told.remove(a[2]); players.set(u + ".told", told);
                        if (a[2].equals(players.getString(u + ".selected"))) players.set(u + ".selected", null);
                    } else players.set(u.toString(), null);
                    dirty = true;
                    if (t.getPlayer() != null && !isFishingWorld(t.getPlayer().getWorld())) stripRods(t.getPlayer());
                    s.sendMessage(Component.text("Reset " + (a.length >= 3 ? a[2] : "all rods") + " for " + a[1] + ".", NamedTextColor.GREEN));
                }
                default -> s.sendMessage(Component.text(a[1] + ": unlocked " + unlockedList(u) + ", selected " + players.getString(u + ".selected"), NamedTextColor.GRAY));
            }
            return true;
        }
        s.sendMessage(Component.text("/fbadmin reload | unlock <player> <rod> | reset <player> [rod] | info <player>", NamedTextColor.GRAY));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        if (!cmd.getName().equals("fishingbagadmin")) return List.of();
        if (a.length == 1) return List.of("reload", "unlock", "reset", "info");
        if (a.length == 2) return null;
        if (a.length == 3) return new ArrayList<>(rods.keySet());
        return List.of();
    }

    /** /fishingbag [fish|tacklebox|rods] opens our bag; CustomFishing's own /fishingbag takes no arguments, so nothing is lost */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onBagCommand(PlayerCommandPreprocessEvent e) {
        String[] m = e.getMessage().trim().toLowerCase(Locale.ROOT).split("\\s+");
        if (!m[0].equals("/fishingbag") && !m[0].equals("/customfishing:fishingbag")) return;
        e.setCancelled(true);
        BagGui.Tab tab = BagGui.Tab.FISH;
        if (m.length > 1) switch (m[1]) {
            case "tacklebox", "tackle", "bait", "tb" -> tab = BagGui.Tab.TACKLE;
            case "rods", "rod" -> tab = BagGui.Tab.RODS;
            default -> {}
        }
        BagGui.open(this, e.getPlayer(), tab, 0);
    }
}
