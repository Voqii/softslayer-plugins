package com.spaceman.bookshelfs;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

/**
 * voqii: which written books in a locked / view-only shelf can be copied.
 *
 * A book is copyable when it has the lore line {@link #LORE}; the view-only screen checks for that line
 * (unchanged from upstream). Upstream only added the line at the LOCKED -> VIEW switch, and only to books
 * renamed "...&lt;copy&gt;". Here the same pass also runs whenever a key holder closes a LOCKED or VIEW shelf,
 * and with auto-copy on, every written book is made copyable unless it was marked uncopyable.
 *
 * Uncopyable books carry the hidden marker {@link #noCopyKey} (set by "&lt;uncopy&gt;", and on the first start
 * of this version for every book that was uncopyable under the old rules, so nothing changes by itself).
 */
public final class Copying {

    public static final String LORE = "Click to copy book";
    private static final String COPY = "<copy>";
    private static final String UNCOPY = "<uncopy>";

    static NamespacedKey noCopyKey;

    private Copying() {}

    static void init(Main plugin) {
        noCopyKey = new NamespacedKey(plugin, "nocopy");
    }

    public static boolean isCopyable(ItemStack is) {
        if (is == null || is.getType() != Material.WRITTEN_BOOK || !is.hasItemMeta()) {
            return false;
        }
        ItemMeta im = is.getItemMeta();
        return im.hasLore() && im.getLore().contains(LORE);
    }

    /** Runs the copy rules over a shelf; returns true when an item changed. */
    public static boolean apply(Inventory inv, boolean autoCopy) {
        if (inv == null) {
            return false;
        }
        boolean changed = false;
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack is = inv.getItem(i);
            if (is == null || is.getType() != Material.WRITTEN_BOOK) {
                continue;
            }
            ItemMeta im = is.getItemMeta();
            if (im == null) {
                continue;
            }
            boolean dirty = false;
            Boolean want = null; // null = leave as it is
            if (im.hasDisplayName()) {
                String name = im.getDisplayName();
                if (name.endsWith(COPY)) {
                    setName(im, name.substring(0, name.length() - COPY.length()));
                    want = true;
                    dirty = true;
                } else if (name.endsWith(UNCOPY)) {
                    setName(im, name.substring(0, name.length() - UNCOPY.length()));
                    want = false;
                    dirty = true;
                }
            }
            boolean marked = im.getPersistentDataContainer().has(noCopyKey, PersistentDataType.BYTE);
            if (want == null && autoCopy && !marked) {
                want = true;
            }
            if (want != null) {
                List<String> old = im.hasLore() ? im.getLore() : new ArrayList<>();
                List<String> lore = new ArrayList<>(old);
                lore.removeIf(LORE::equals); // also drops the doubled line upstream could leave
                if (want) {
                    lore.add(LORE);
                }
                if (!lore.equals(old)) {
                    im.setLore(lore.isEmpty() ? null : lore);
                    dirty = true;
                }
                if (want && marked) {
                    im.getPersistentDataContainer().remove(noCopyKey);
                    dirty = true;
                } else if (!want && !marked) {
                    im.getPersistentDataContainer().set(noCopyKey, PersistentDataType.BYTE, (byte) 1);
                    dirty = true;
                }
            }
            if (dirty) {
                ItemStack copy = is.clone();
                copy.setItemMeta(im);
                inv.setItem(i, copy);
                changed = true;
            }
        }
        return changed;
    }

    /** First start of this version: books that were not copyable stay that way. */
    static int markUncopyable(Inventory inv) {
        if (inv == null) {
            return 0;
        }
        int n = 0;
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack is = inv.getItem(i);
            if (is == null || is.getType() != Material.WRITTEN_BOOK || isCopyable(is)) {
                continue;
            }
            ItemMeta im = is.getItemMeta();
            if (im == null || im.getPersistentDataContainer().has(noCopyKey, PersistentDataType.BYTE)) {
                continue;
            }
            im.getPersistentDataContainer().set(noCopyKey, PersistentDataType.BYTE, (byte) 1);
            ItemStack copy = is.clone();
            copy.setItemMeta(im);
            inv.setItem(i, copy);
            n++;
        }
        return n;
    }

    private static void setName(ItemMeta im, String name) {
        // a name that was only the marker goes back to the book's own title
        im.setDisplayName(name.isEmpty() ? null : name);
    }
}
