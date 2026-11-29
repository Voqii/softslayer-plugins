package dev.voqii.bedrockfishing;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Makes CustomFishing's minigame bars readable for Bedrock (Geyser/Floodgate) players.
 * Java draws the bars with custom fonts and negative spacing, which Bedrock can't do; for Bedrock players
 * only, the title/subtitle/actionbar packets are rewritten into rows of pre-drawn glyph tiles that the
 * Bedrock pack (SlayerShoals-Bedrock.mcpack, sent by Geyser) provides. Java players are never touched.
 */
public final class BedrockFishing extends JavaPlugin implements Listener {

    private Rewriter rewriter;
    private PacketHook hook;
    private Object floodgate;
    private Method isFloodgatePlayer;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        try (InputStream in = getResource("table.json")) {
            Table table = Table.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            rewriter = new Rewriter(table, loadOffsets());
        } catch (Exception e) {
            getLogger().severe("Could not load the glyph table: " + e);
            setEnabled(false);
            return;
        }
        try {
            Class<?> api = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            floodgate = api.getMethod("getInstance").invoke(null);
            isFloodgatePlayer = api.getMethod("isFloodgatePlayer", UUID.class);
        } catch (Throwable t) {
            getLogger().warning("Floodgate not found; treating players with Floodgate-style UUIDs as Bedrock.");
        }
        hook = new PacketHook(this, rewriter);
        int fps = getConfig().getInt("max-frames-per-second", 20);
        hook.minGapNanos = fps > 0 ? 1_000_000_000L / fps : 0;
        getServer().getPluginManager().registerEvents(this, this);
        for (Player p : Bukkit.getOnlinePlayers()) if (isBedrock(p)) hook.inject(p);
        getLogger().info("Loaded " + rewriter.table().tileCount() + " bar tiles for " + rewriter.table().bars.size()
                + " minigame bars, " + rewriter.offsetCount() + " offset characters.");
    }

    @Override
    public void onDisable() {
        if (hook != null) for (Player p : Bukkit.getOnlinePlayers()) hook.remove(p);
    }

    public boolean isBedrock(Player p) {
        if (getConfig().getStringList("treat-as-bedrock").contains(p.getName())) return true;
        if (isFloodgatePlayer != null) {
            try {
                return (boolean) isFloodgatePlayer.invoke(floodgate, p.getUniqueId());
            } catch (Throwable ignored) {
            }
        }
        return p.getUniqueId().getMostSignificantBits() == 0;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent e) {
        if (isBedrock(e.getPlayer())) hook.inject(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        hook.remove(e.getPlayer());
    }

    /** CustomFishing's offset characters (config.yml ... offset-characters), char -> pixels. */
    private Map<Integer, Integer> loadOffsets() {
        Map<Integer, Integer> map = new HashMap<>();
        File f = new File(getDataFolder().getParentFile(), "CustomFishing/config.yml");
        ConfigurationSection sec = null;
        if (f.isFile()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
            for (String k : y.getKeys(true)) {
                if (k.endsWith("offset-characters") && y.isConfigurationSection(k)) {
                    sec = y.getConfigurationSection(k);
                    break;
                }
            }
        }
        if (sec != null) {
            for (String k : sec.getKeys(false)) {
                if (k.equals("font")) continue;
                String v = sec.getString(k, "");
                try {
                    if (!v.isEmpty()) map.put(v.codePointAt(0), Integer.parseInt(k));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        if (map.isEmpty()) { // CustomFishing defaults: U+F811.. = +1..+128, U+F801.. = -1..-128
            getLogger().warning("CustomFishing config.yml offset-characters not found; using CustomFishing's defaults.");
            for (int i = 0; i < 8; i++) {
                map.put(0xF811 + i, 1 << i);
                map.put(0xF801 + i, -(1 << i));
            }
        }
        return map;
    }
}
