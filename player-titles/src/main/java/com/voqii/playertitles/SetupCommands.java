package com.voqii.playertitles;

import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.ServerLoadEvent;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;

/**
 * One-shot console commands from plugins/PlayerTitles/setup-commands.txt, run once after the server has finished
 * starting. The file is renamed first, so it can never run twice. Every line is logged as a WARNING.
 */
public class SetupCommands implements Listener {
    private final PlayerTitles plugin;

    public SetupCommands(PlayerTitles plugin) { this.plugin = plugin; }

    @EventHandler
    public void onServerLoad(ServerLoadEvent event) {
        if (event.getType() != ServerLoadEvent.LoadType.STARTUP) return;
        File file = new File(plugin.getDataFolder(), "setup-commands.txt");
        if (!file.isFile()) return;
        File done = new File(plugin.getDataFolder(), "setup-commands.txt.done-" + System.currentTimeMillis());
        try {
            List<String> lines = Files.readAllLines(file.toPath());
            Files.move(file.toPath(), done.toPath(), StandardCopyOption.ATOMIC_MOVE);
            plugin.getLogger().warning("Running one-time setup commands from setup-commands.txt (renamed to " + done.getName() + ")");
            for (String raw : lines) {
                String line = raw.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                if (line.startsWith("/")) line = line.substring(1);
                plugin.getLogger().warning("setup command: " + line);
                if (!Bukkit.dispatchCommand(Bukkit.getConsoleSender(), line)) {
                    plugin.getLogger().warning("  -> not accepted by the server (unknown command?)");
                }
            }
        } catch (Exception e) {
            plugin.getLogger().warning("setup-commands.txt not run: " + e);
        }
    }
}
