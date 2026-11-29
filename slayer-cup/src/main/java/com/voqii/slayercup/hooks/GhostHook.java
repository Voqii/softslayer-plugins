package com.voqii.slayercup.hooks;

import org.bukkit.Bukkit;

/** TimingGhost (our /ttghost plugin) is optional: passed notices offer "Race the ghost" only when it's enabled. */
public final class GhostHook {
    private GhostHook() {
    }

    public static boolean isAvailable() {
        return Bukkit.getPluginManager().isPluginEnabled("TimingGhost");
    }
}
