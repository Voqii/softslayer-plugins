package com.voqii.timingplaceholders;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import me.makkuusen.timing.system.api.events.HeatFinishEvent;
import me.makkuusen.timing.system.api.events.TimeTrialFinishEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class TimingPlaceholders extends JavaPlugin implements Listener, TabCompleter {

    private Stats stats;
    private Registry registry;
    private Expansion expansion;

    private String none, yes, no;
    private DateTimeFormatter dateFormat;
    private long cacheMs, dbRefreshMs;
    private boolean includeClosed;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadSettings();
        stats = new Stats(this);
        registry = new Registry(this, stats);
        expansion = new Expansion();
        expansion.register();
        getServer().getPluginManager().registerEvents(this, this);
        for (Player p : Bukkit.getOnlinePlayers()) stats.dbTotals(p.getUniqueId());
        getLogger().info("Registered %tsx_...% with " + registry.defs.size() + " placeholders.");
    }

    @Override
    public void onDisable() {
        if (expansion != null) expansion.unregister();
    }

    private void loadSettings() {
        reloadConfig();
        var c = getConfig();
        none = c.getString("none", "-");
        yes = c.getString("yes", "Yes");
        no = c.getString("no", "No");
        String tz = c.getString("timezone", "system");
        ZoneId zone;
        try {
            zone = tz == null || tz.equalsIgnoreCase("system") ? ZoneId.systemDefault() : ZoneId.of(tz);
        } catch (Exception e) {
            getLogger().warning("Unknown timezone '" + tz + "', using the server's.");
            zone = ZoneId.systemDefault();
        }
        try {
            dateFormat = DateTimeFormatter.ofPattern(c.getString("date-format", "yyyy-MM-dd")).withZone(zone);
        } catch (IllegalArgumentException e) {
            getLogger().warning("Bad date-format, using yyyy-MM-dd: " + e.getMessage());
            dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(zone);
        }
        cacheMs = Math.max(0, c.getLong("cache-ms", 10_000));
        dbRefreshMs = Math.max(5_000, c.getLong("db-refresh-ms", 60_000));
        includeClosed = c.getBoolean("include-closed-tracks", false);
    }

    String none() { return none; }
    String yes() { return yes; }
    String no() { return no; }
    long cacheMs() { return cacheMs; }
    long dbRefreshMs() { return dbRefreshMs; }
    boolean includeClosed() { return includeClosed; }

    String formatDate(long unixSeconds) {
        return dateFormat.format(Instant.ofEpochSecond(unixSeconds));
    }

    // ------------------------------------------------------------------ cache invalidation

    @EventHandler(priority = EventPriority.MONITOR)
    public void onFinish(TimeTrialFinishEvent e) {
        stats.trackChanged(e.getTimeTrial().getTrack().getId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        // warm the DB-backed totals so the first scoreboard refresh already has them
        stats.dbTotals(e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onHeatFinish(HeatFinishEvent e) {
        stats.racesChanged();
    }

    // ------------------------------------------------------------------ PlaceholderAPI

    private final class Expansion extends PlaceholderExpansion {
        @Override
        public @NotNull String getIdentifier() {
            return "tsx";
        }

        @Override
        public @NotNull String getAuthor() {
            return "voqii";
        }

        @Override
        public @NotNull String getVersion() {
            return getPluginMeta().getVersion();
        }

        @Override
        public boolean persist() {
            return true;
        }

        @Override
        public String onRequest(OfflinePlayer player, @NotNull String params) {
            return registry.resolve(player, params);
        }
    }

    // ------------------------------------------------------------------ /tsx

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, String @NotNull [] args) {
        if (args.length == 0) {
            sender.sendMessage(Component.text("/tsx test <placeholder> [player]  |  /tsx list [group]  |  /tsx reload", NamedTextColor.GRAY));
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "reload" -> {
                loadSettings();
                stats.clearAll();
                sender.sendMessage(Component.text("TimingPlaceholders reloaded.", NamedTextColor.GREEN));
            }
            case "test" -> {
                if (args.length < 2) {
                    sender.sendMessage(Component.text("/tsx test <placeholder> [player]   e.g. /tsx test player_pb:mytrack", NamedTextColor.GRAY));
                    return true;
                }
                String p = args[1].replace("%", "");
                if (p.toLowerCase(Locale.ROOT).startsWith("tsx_")) p = p.substring(4);
                OfflinePlayer target = sender instanceof Player pl ? pl : null;
                if (args.length >= 3) target = Bukkit.getOfflinePlayer(args[2]);
                String out = registry.resolve(target, p);
                sender.sendMessage(Component.text("%tsx_" + p + "% ", NamedTextColor.GRAY)
                        .append(Component.text("= ", NamedTextColor.DARK_GRAY))
                        .append(out == null ? Component.text("(unknown placeholder)", NamedTextColor.RED)
                                : Component.text(out, NamedTextColor.WHITE)));
            }
            case "list" -> {
                Map<String, List<Registry.Def>> byGroup = new LinkedHashMap<>();
                for (Registry.Def d : registry.defs.values()) {
                    if (d.key().endsWith("_raw") || d.key().endsWith("_seconds")) continue;
                    byGroup.computeIfAbsent(d.group(), k -> new ArrayList<>()).add(d);
                }
                String want = args.length >= 2 ? String.join(" ", List.of(args).subList(1, args.length)).toLowerCase(Locale.ROOT) : null;
                for (var e : byGroup.entrySet()) {
                    if (want != null && !e.getKey().toLowerCase(Locale.ROOT).contains(want)) {
                        continue;
                    }
                    if (want == null) {
                        sender.sendMessage(Component.text(e.getKey() + " (" + e.getValue().size() + ")  /tsx list " + e.getKey().toLowerCase(Locale.ROOT), NamedTextColor.GOLD));
                        continue;
                    }
                    sender.sendMessage(Component.text("— " + e.getKey() + " —", NamedTextColor.GOLD));
                    for (Registry.Def d : e.getValue()) {
                        String arg = switch (d.args()) {
                            case NONE -> "";
                            case TRACK -> ":<track>";
                            case TRACK_N -> ":<track>:<n>";
                        };
                        String extra = registry.defs.containsKey(d.key() + "_seconds") ? " (+_raw, _seconds)"
                                : registry.defs.containsKey(d.key() + "_raw") ? " (+_raw)" : "";
                        sender.sendMessage(Component.text(" %tsx_" + d.key() + arg + "%", NamedTextColor.YELLOW)
                                .append(Component.text(extra + "  " + d.desc(), NamedTextColor.GRAY)));
                    }
                }
            }
            default -> sender.sendMessage(Component.text("/tsx test <placeholder> [player]  |  /tsx list [group]  |  /tsx reload", NamedTextColor.GRAY));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, String @NotNull [] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("test", "list", "reload")) if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("test")) {
            for (String k : registry.defs.keySet()) if (k.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(k);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("list")) {
            for (Registry.Def d : registry.defs.values()) {
                String g = d.group().toLowerCase(Locale.ROOT);
                if (g.startsWith(args[1].toLowerCase(Locale.ROOT)) && !out.contains(g)) out.add(g);
            }
        }
        return out;
    }
}
