package com.voqii.playertitles;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;

/** %titles_title% %titles_title_plain% %titles_title_or_empty% (blank when none, for TAB) %titles_id% %titles_has_title% %titles_count% %titles_total% */
public class TitleExpansion extends PlaceholderExpansion {
    private final PlayerTitles plugin;

    public TitleExpansion(PlayerTitles plugin) { this.plugin = plugin; }

    @Override public @NotNull String getIdentifier() { return "titles"; }
    @Override public @NotNull String getAuthor() { return "voqii"; }
    @Override public @NotNull String getVersion() { return plugin.getPluginMeta().getVersion(); }
    @Override public boolean persist() { return true; }

    @Override
    public String onRequest(OfflinePlayer player, @NotNull String params) {
        if (player == null) return "";
        Title t = plugin.equippedTitle(player.getUniqueId());
        return switch (params.toLowerCase()) {
            case "title" -> t != null ? plugin.legacy(t.display()) : plugin.legacy(plugin.getConfig().getString("none-text", "&7None"));
            case "title_or_empty" -> t != null ? plugin.legacy(t.display()) : "";
            case "title_plain" -> t != null ? plugin.plain(t.display()) : "";
            case "id" -> t != null ? t.id() : "";
            case "has_title" -> String.valueOf(t != null);
            case "count" -> String.valueOf(plugin.ownedTitles(player.getUniqueId()).size());
            case "total" -> String.valueOf(plugin.definitions().size());
            default -> null;
        };
    }
}
