package com.voqii.slayercup.guild;

import com.voqii.slayercup.SlayerCup;
import net.sacredlabyrinth.phaed.simpleclans.Clan;
import net.sacredlabyrinth.phaed.simpleclans.events.DisbandClanEvent;
import net.sacredlabyrinth.phaed.simpleclans.events.PlayerJoinedClanEvent;
import net.sacredlabyrinth.phaed.simpleclans.events.PlayerKickedClanEvent;
import net.sacredlabyrinth.phaed.simpleclans.events.TagChangeEvent;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/** SimpleClans events. Registered only when SimpleClans is enabled. */
public final class GuildListener implements Listener {
    private final SlayerCup plugin;

    public GuildListener(SlayerCup plugin) {
        this.plugin = plugin;
    }

    /**
     * TagChangeEvent fires before SimpleClans validates and applies the new tag, so the rename is read back from the
     * clan one tick later; a rejected tag leaves the clan unchanged and nothing happens.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTagChange(TagChangeEvent e) {
        Clan clan = e.getClan();
        String oldTag = clan.getTag();
        Bukkit.getScheduler().runTask(plugin, () -> {
            String newTag = clan.getTag();
            String display = clan.getColorTag();
            plugin.service().renameGuild(oldTag, newTag, display == null || display.isEmpty() ? newTag : display);
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinedClanEvent e) {
        plugin.service().guildsChanged();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onKick(PlayerKickedClanEvent e) {
        plugin.service().guildsChanged();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDisband(DisbandClanEvent e) {
        plugin.service().guildsChanged();
    }
}
