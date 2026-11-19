package dev.voqii.cfddr;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.UUID;

/**
 * Bedrock (Geyser/Floodgate) players get the track drawn with fixed-width glyphs from the SoftSlayer Bedrock pack
 * (page U+E4xx, built by ~/bedrock-fish/glyphs.py). Asks BedrockFishing first (it has a test override), then
 * Floodgate, then falls back to Floodgate's UUID shape.
 */
final class Bedrock {
    private Bedrock() {
    }

    static final int PAGE = 0xE400;
    static final int DOT = 0, ARROW = 1, FLASH = 5, TARGET_EMPTY = 9, OPEN = 10, CLOSE = 14;

    static boolean is(Player p) {
        Plugin bf = Bukkit.getPluginManager().getPlugin("BedrockFishing");
        if (bf != null && bf.isEnabled()) {
            try {
                return (boolean) bf.getClass().getMethod("isBedrock", Player.class).invoke(bf, p);
            } catch (ReflectiveOperationException ignored) {
            }
        }
        try {
            Class<?> api = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            Object inst = api.getMethod("getInstance").invoke(null);
            return (boolean) api.getMethod("isFloodgatePlayer", UUID.class).invoke(inst, p.getUniqueId());
        } catch (Throwable ignored) {
        }
        return p.getUniqueId().getMostSignificantBits() == 0;
    }

    static char glyph(int slot) {
        return (char) (PAGE + slot);
    }
}
