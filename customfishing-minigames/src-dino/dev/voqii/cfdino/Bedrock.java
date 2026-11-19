package dev.voqii.cfdino;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.UUID;

/**
 * Bedrock (Geyser/Floodgate) players get the board drawn with fixed-width glyphs from the SoftSlayer Bedrock pack
 * (page U+E4xx, built by ~/bedrock-fish/glyphs.py). Asks BedrockFishing first (it has a test override), then
 * Floodgate, then falls back to Floodgate's UUID shape.
 */
final class Bedrock {
    private Bedrock() {
    }

    static final int PAGE = 0xE400;
    /** 16px tiles (4 board px each); sprites are 2 tiles. Slot = SPRITE + sprite*4 + part*2 + (ground row ? 1 : 0). */
    static final int AIR = 32, GROUND = 33, SPRITE = 34, TILE_PX = 4;
    static final int S_RUNNER = 0, S_DUCK = 1, S_CACTUS = 2, S_BIRD = 3, S_HIGH = 4, S_CLOUD = 5, S_RUNNER_HIT = 6, S_DUCK_HIT = 7;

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
