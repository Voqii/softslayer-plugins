package com.voqii.playertitles;

import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.ArrayList;
import java.util.List;

/** Grants titles whose "earn" placeholder has reached its number. Checked on join and every check-interval-seconds. */
public class TitleEarner implements Listener {
    private final PlayerTitles plugin;
    private final boolean papi;

    public TitleEarner(PlayerTitles plugin) {
        this.plugin = plugin;
        this.papi = Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI");
    }

    void start() {
        if (!papi) return;
        long ticks = Math.max(10, plugin.getConfig().getInt("check-interval-seconds", 60)) * 20L;
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            // spread the players over the interval so a big server never parses everything in one tick
            List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
            for (int i = 0; i < players.size(); i++) {
                Player p = players.get(i);
                Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) check(p); }, 1L + (i * (ticks / 2)) / Math.max(1, players.size()));
            }
        }, ticks, ticks);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (!papi) return;
        // wait a little: other plugins (TimingSystem, mcMMO, ...) load the player's data on join
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (e.getPlayer().isOnline()) check(e.getPlayer()); }, 100L);
    }

    /** @return how many titles were newly granted */
    int check(Player p) {
        if (!papi) return 0;
        int granted = 0;
        for (Title t : new ArrayList<>(plugin.definitions().values())) {
            if (!t.earnable() || plugin.store().has(p.getUniqueId(), t.id())) continue;
            if (value(p, t) >= t.atLeast() && plugin.grant(p.getUniqueId(), t.id()) == 0) granted++;
        }
        return granted;
    }

    /** The player's current number for this title's placeholder (0 if it is not a number). */
    double value(Player p, Title t) {
        if (!papi || t.earn() == null) return 0;
        String raw = PlaceholderAPI.setPlaceholders(p, t.earn()).replace(",", "").trim();
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
