package com.spaceman.bookshelfs;

import com.spaceman.bookshelfs.events.BlockEvents;
import com.spaceman.bookshelfs.events.InventoryEvents;
import org.bukkit.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

import static com.spaceman.bookshelfs.events.BlockEvents.openBookshelf;

public class Main extends JavaPlugin {

    public static final int SHELF_SIZE = 18;//this number must be a multiple of 9, example: 2 rows * 9 = 18
    public static final String NAME = ChatColor.DARK_GRAY + "Book Shelf";
    //location of shelf, inventory of shelf, state of shelf, lock of shelf
    public static HashMap<Location, Pair<Inventory, Pair<State, String>>> inventories = new HashMap<>();
    //viewer UUID, location of shelf, state of shelf, lock of shelf
    public static HashMap<UUID, Pair<Location, Pair<State, String>>> viewers = new HashMap<>();

    /*
     * voqii changes, on top of upstream 1.14.4 (github.com/JasperBouwman/BetterBookShelfs cd25ff7, MIT):
     *  - voqii.2: permissions instead of tripwire-hook keys (see BlockEvents). betterbookshelfs.librarian edits any
     *    shelf and sneak-right-clicks with an empty hand to switch it between OPEN and VIEW (view-only, everyone can
     *    copy); betterbookshelfs.use (default true) puts books in and takes them out of OPEN shelves
     *  - copy rules run whenever a librarian closes a locked / view-only shelf, and with settings.auto-copy every
     *    written book there is copyable unless marked with <uncopy> (see Copying)
     *  - the shelves are saved a moment after every change, not only on a clean shutdown (a crash used to roll the
     *    shelves back while players kept what they took = dupe). Only changed shelves are serialized again; the
     *    file is written off the main thread through a temp file. Same file format as upstream.
     *  - a break another plugin cancelled (WorldGuard) no longer empties the shelf
     *  - a shelf locked before anyone opened it no longer throws; a shelf in a world that isn't loaded no longer
     *    breaks the shutdown save and is kept in the file
     */
    public static Main instance;
    public static boolean autoCopy = true;
    private long saveDelayTicks = 40;
    private boolean logSaveTime = false;

    private BukkitTask saveTask = null;
    private final Map<Location, String> cache = new HashMap<>(); // file text of each shelf, null = nothing to save
    private final Set<Location> dirty = new HashSet<>();
    private final List<String> unloaded = new ArrayList<>();      // file text of shelves in worlds that aren't loaded
    private long buildSeq = 0;                                     // main thread only
    private final Object writeLock = new Object();
    private long writtenSeq = 0;                                   // guarded by writeLock

    @Override
    public void onEnable() {

        instance = this;
        Copying.init(this);
        getConfig().addDefault("settings.auto-copy", true);
        getConfig().addDefault("settings.save-delay-ticks", 40);
        getConfig().addDefault("settings.log-save-time", false);
        getConfig().options().copyDefaults(true);
        autoCopy = getConfig().getBoolean("settings.auto-copy", true);
        saveDelayTicks = Math.max(1, getConfig().getLong("settings.save-delay-ticks", 40));
        logSaveTime = getConfig().getBoolean("settings.log-save-time", false);

        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(new BlockEvents(), this);
        pm.registerEvents(new InventoryEvents(), this);

        if (this.getConfig().contains("inv")) {
            for (String s : this.getConfig().getConfigurationSection("inv").getKeys(false)) {
                Location l = getLocation("inv." + s + ".l");
                if (l == null) {
                    // voqii: upstream put these under a null key, which broke the shutdown save
                    getLogger().warning("Shelf inv." + s + " is in a world that isn't loaded (" + getConfig().getString("inv." + s + ".l.world")
                            + "); it is kept in the file but can't be used until that world is loaded at startup");
                    YamlConfiguration y = new YamlConfiguration();
                    for (Map.Entry<String, Object> en : getConfig().getConfigurationSection("inv." + s).getValues(true).entrySet()) {
                        if (!(en.getValue() instanceof ConfigurationSection)) {
                            y.set(en.getKey(), en.getValue());
                        }
                    }
                    unloaded.add(y.saveToString());
                    continue;
                }
                Inventory i = getInventory("inv." + s + ".i");
                String lock = getLock("inv." + s + ".lock");
                State state = getState("inv." + s + ".state");
                inventories.put(l, new Pair<>(i, new Pair<>(state, lock)));
            }
        }
        this.getConfig().set("inv", null); // the shelves live in `inventories` and `cache` from here on

        // voqii: books that were not copyable under the old rules stay that way, so auto-copy changes nothing by itself
        boolean migrated = false;
        if (!getConfig().getBoolean("settings.migrated-nocopy", false)) {
            int n = 0;
            for (Pair<Inventory, Pair<State, String>> p : inventories.values()) {
                if (p.getRight().getLeft() != State.OPEN) {
                    n += Copying.markUncopyable(p.getLeft());
                }
            }
            getConfig().set("settings.migrated-nocopy", true);
            getLogger().info("First start of the voqii build: marked " + n + " uncopyable book(s) in locked/view-only shelves so they stay uncopyable");
            migrated = true;
        }

        long t0 = System.nanoTime();
        for (Location l : inventories.keySet()) {
            cache.put(l, shelfText(l));
        }
        getLogger().info("Loaded " + inventories.size() + " shelves in " + (System.nanoTime() - t0) / 1_000_000 + " ms; auto-copy "
                + (autoCopy ? "on" : "off") + ", saving " + saveDelayTicks + " ticks after a change");

        if (this.getConfig().contains("view")) {
            for (String uuid : this.getConfig().getConfigurationSection("view").getKeys(false)) {
                Player player = Bukkit.getPlayer(UUID.fromString(uuid));
                if (player != null && player.isOnline()) {
                    Location l = getLocation("view." + uuid + ".l");
                    String lock = getLock("view." + uuid + ".lock");
                    State state = getState("view." + uuid + ".state");
                    viewers.put(UUID.fromString(uuid), new Pair<>(l, new Pair<>(state, lock)));

                    openBookshelf(player, l);
                }
            }
        }
        this.getConfig().set("view", null);
        if (migrated) {
            writeNow(assemble(prepareFile(false)), buildSeq);
        }
    }

    /** voqii: a shelf changed; it is saved a moment from now (several changes in a row give one save). */
    public static void requestSave(Location l) {
        Main m = instance;
        if (m == null) {
            return;
        }
        if (l != null) {
            m.dirty.add(l);
        }
        if (!m.isEnabled() || m.saveTask != null) {
            return;
        }
        m.saveTask = Bukkit.getScheduler().runTaskLater(m, () -> {
            m.saveTask = null;
            List<String> parts = m.prepareFile(false);
            long seq = m.buildSeq;
            Bukkit.getScheduler().runTaskAsynchronously(m, () -> m.writeNow(assemble(parts), seq));
        }, m.saveDelayTicks);
    }

    @Override
    public void onDisable() {
        if (saveTask != null) {
            saveTask.cancel();
            saveTask = null;
        }

        this.getConfig().set("view", null);

        // voqii: loop over a copy, because closing a view removes it from viewers
        for (UUID u : new ArrayList<>(viewers.keySet())) {
            if (!viewers.containsKey(u)) {
                continue;
            }
            saveLocation(getConfig(), "view." + u + ".l", viewers.get(u).getLeft());
            saveLock(getConfig(), "view." + u + ".lock", viewers.get(u).getRight().getRight());
            saveState(getConfig(), "view." + u + ".state", viewers.get(u).getRight().getLeft());
            Player player = Bukkit.getPlayer(u);
            if (player != null && player.isOnline()) {
                player.closeInventory();
            }
        }

        // closing the views above put their shelves back into inventories
        writeNow(assemble(prepareFile(true)), buildSeq);
        instance = null;
    }

    /** The file text of one shelf (relative keys i/lock/state/l), or null when there is nothing to keep. */
    private String shelfText(Location l) {
        Pair<Inventory, Pair<State, String>> p = inventories.get(l);
        if (p == null) {
            return null;
        }
        YamlConfiguration y = new YamlConfiguration();
        boolean saveL = false;
        if (!isEmpty(p.getLeft())) {
            y.set("i.content", p.getLeft().getContents());
            saveL = true;
        }
        if (p.getRight().getRight() != null) {
            saveLock(y, "lock", p.getRight().getRight());
            saveL = true;
        }
        if (p.getRight().getLeft() != State.OPEN) {
            saveState(y, "state", p.getRight().getLeft());
            saveL = true;
        }
        if (!saveL) {
            return null;
        }
        saveLocation(y, "l", l);
        return y.saveToString();
    }

    /**
     * Main thread: brings the cache up to date (only shelves that changed are serialized again) and returns the
     * pieces of config.yml: the settings (and on shutdown the views), then each shelf's text in order. On shutdown a
     * shelf whose block is gone drops its items and is left out, as upstream did; otherwise nothing in the world is
     * touched. The pieces are immutable strings, so {@link #assemble} can run on any thread.
     */
    private List<String> prepareFile(boolean shutdown) {
        long t0 = System.nanoTime();
        buildSeq++;
        int redone = dirty.size();
        for (Location l : dirty) {
            if (inventories.containsKey(l)) {
                cache.put(l, shelfText(l));
            } else {
                cache.remove(l);
            }
        }
        dirty.clear();
        
        List<String> parts = new ArrayList<>(inventories.size() + unloaded.size() + 1);
        String head = getConfig().saveToString();
        parts.add(head.trim().equals("{}") ? "" : head);
        for (Location l : inventories.keySet()) {
            if (shutdown && l.getWorld() != null && !l.getWorld().getBlockAt(l).getType().equals(Material.BOOKSHELF)) {
                Inventory shelf = inventories.get(l).getLeft();
                if (shelf != null) {
                    Location drop = l.clone().add(0, 0.5, 0);
                    for (ItemStack is : shelf.getContents()) {
                        if (is != null) {
                            l.getWorld().dropItemNaturally(drop, is);
                        }
                    }
                }
                continue;
            }
            String text = cache.get(l);
            if (text != null) {
                parts.add(text);
            }
        }
        parts.addAll(unloaded);
        long us = (System.nanoTime() - t0) / 1_000;
        if (logSaveTime || us > 20_000) {
            getLogger().info("Bookshelf save: " + (us / 1000.0) + " ms on the main thread (" + redone + " changed shelves, "
                    + inventories.size() + " total)");
        }
        return parts;
    }
    
    /** Joins the pieces from {@link #prepareFile} into config.yml text (shelves under inv.0, inv.1, ...). */
    private static String assemble(List<String> parts) {
        StringBuilder sb = new StringBuilder(parts.get(0));
        if (parts.size() > 1) {
            sb.append("inv:\n");
            for (int i = 1; i < parts.size(); i++) {
                appendShelf(sb, i - 1, parts.get(i));
            }
        }
        return sb.toString();
    }
    
    private static void appendShelf(StringBuilder sb, int i, String text) {
        if (text.endsWith("\n")) {
            text = text.substring(0, text.length() - 1);
        }
        sb.append("  '").append(i).append("':\n");
        for (String line : text.split("\n", -1)) {
            if (!line.isEmpty()) {
                sb.append("    ").append(line);
            }
            sb.append('\n');
        }
    }
    
    /** Writes config.yml through a temp file, so a failed write (full disk) leaves the old file whole. */
    private void writeNow(String data, long seq) {
        synchronized (writeLock) {
            if (seq <= writtenSeq) {
                return; // a newer save is already on disk
            }
            File target = new File(getDataFolder(), "config.yml");
            File tmp = new File(getDataFolder(), "config.yml.tmp");
            try {
                getDataFolder().mkdirs();
                try (FileOutputStream out = new FileOutputStream(tmp)) {
                    out.write(data.getBytes(StandardCharsets.UTF_8));
                    out.getFD().sync();
                }
                try {
                    Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (IOException atomicFailed) {
                    Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
                writtenSeq = seq;
            } catch (IOException ex) {
                getLogger().log(Level.SEVERE, "Could not save the bookshelves to " + target + " (the previous file is kept)", ex);
            }
        }
    }

    private boolean isEmpty(Inventory inventory) {
        if (inventory == null) {
            return true;
        }
        for (ItemStack is : inventory.getContents()) {
            if (is != null) {
                return false;
            }
        }
        return true;
    }

    private Inventory getInventory(String path) {
        Inventory inv = Bukkit.createInventory(null, 18, NAME);

        if (!getConfig().contains(path)) {
            return inv;
        }

        List<?> content = getConfig().getList(path + ".content");
        if (content != null) {
            for (int i = 0; i < content.size(); i++) {
                Object o = content.get(i);
                if (o != null) {
                    if (o instanceof ItemStack) {
                        ItemStack item = (ItemStack) o;
                        inv.setItem(i, item);
                    }
                }
            }
        }
        return inv;
    }

    private String getLock(String path) {
        if (!getConfig().contains(path)) {
            return null;
        }
        return getConfig().getString(path);
    }

    private static void saveLock(ConfigurationSection c, String path, String lock) {
        c.set(path, lock);
    }

    private State getState(String path) {
        if (!getConfig().contains(path)) {
            return State.OPEN;
        }
        return State.valueOf(getConfig().getString(path));
    }

    private static void saveState(ConfigurationSection c, String path, State state) {
        c.set(path, state.name());
    }

    private static void saveLocation(ConfigurationSection c, String path, Location location) {
        c.set(path + ".world", location.getWorld().getName());
        c.set(path + ".x", location.getX());
        c.set(path + ".y", location.getY());
        c.set(path + ".z", location.getZ());
    }

    private Location getLocation(String path) {

        if (!getConfig().contains(path)) {
            return null;
        }
        World world = Bukkit.getWorld(Objects.requireNonNull(getConfig().getString(path + ".world")));
        if (world == null) {
            return null;
        }
        double x = getConfig().getDouble(path + ".x");
        double y = getConfig().getDouble(path + ".y");
        double z = getConfig().getDouble(path + ".z");

        return new Location(world, x, y, z);
    }
}
