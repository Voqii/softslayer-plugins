package com.voqii.slayercup.hooks;

import com.voqii.slayercup.SlayerCup;

/** The only entry point into PlaceholderAPI code; touched only when PlaceholderAPI is enabled. */
public final class PapiHook {
    private PapiHook() {
    }

    public static boolean register(SlayerCup plugin) {
        return new CupExpansion(plugin).register();
    }
}
