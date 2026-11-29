package com.voqii.playertitles;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

public final class PlayerTitles extends JavaPlugin implements TabExecutor {

    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,32}");
    private static final LegacyComponentSerializer AMP = LegacyComponentSerializer.builder().character('&').hexColors().build();
    private static final LegacyComponentSerializer SECTION = LegacyComponentSerializer.builder().character('§').hexColors().useUnusualXRepeatedCharacterHexFormat().build();

    private final Map<String, Title> titles = new LinkedHashMap<>();
    private TitleStore store;
    private TitleGui gui;
    private TitleEarner earner;
    private NametagLine nametag;
    private File titlesFile;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        titlesFile = new File(getDataFolder(), "titles.yml");
        if (!titlesFile.exists()) saveResource("titles.yml", false);
        loadTitles();
        try {
            store = new TitleStore(new File(getDataFolder(), "titles.db"), getLogger());
        } catch (Exception e) {
            getLogger().severe("Could not open titles.db: " + e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        earner = new TitleEarner(this);
        gui = new TitleGui(this);
        getServer().getPluginManager().registerEvents(gui, this);
        getServer().getPluginManager().registerEvents(new SetupCommands(this), this);
        getServer().getPluginManager().registerEvents(earner, this);
        earner.start();
        nametag = new NametagLine(this);
        getServer().getPluginManager().registerEvents(nametag, this);
        nametag.start();
        var cmd = getCommand("titles");
        cmd.setExecutor(this);
        cmd.setTabCompleter(this);
        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            new TitleExpansion(this).register();
            getLogger().info("Registered %titles_...% placeholders");
        } else {
            getLogger().warning("PlaceholderAPI not found: the %titles_title% placeholder is not available");
        }
    }

    @Override
    public void onDisable() {
        if (nametag != null) nametag.stop();
        if (store != null) store.close();
    }

    // ---- API for the rest of the plugin ----

    TitleStore store() { return store; }
    Map<String, Title> definitions() { return titles; }

    Title equippedTitle(UUID id) {
        String t = store.equipped(id);
        return t == null ? null : titles.get(t);
    }

    List<Title> ownedTitles(UUID id) {
        List<Title> out = new ArrayList<>();
        for (Title t : titles.values()) if (store.has(id, t.id())) out.add(t);
        return out;
    }

    Component component(String text) { return AMP.deserialize(text); }
    String legacy(String text) { return SECTION.serialize(AMP.deserialize(text)); }
    String plain(String text) { return PlainTextComponentSerializer.plainText().serialize(AMP.deserialize(text)); }

    TitleEarner earner() { return earner; }

    void equip(Player p, String id) {
        Title t = titles.get(id);
        if (t == null || !store.has(p.getUniqueId(), id)) {
            p.sendMessage(Component.text("You don't have that title.", NamedTextColor.RED));
            return;
        }
        store.equip(p.getUniqueId(), id);
        p.sendMessage(Component.text("Title: ", NamedTextColor.GRAY).append(component(t.display())));
    }

    void unequip(Player p) {
        store.unequip(p.getUniqueId());
        p.sendMessage(Component.text("Title removed.", NamedTextColor.GRAY));
    }

    /** Result: 0 given, 1 already had it, 2 unknown title. Takes a unique title from its previous holder. */
    int grant(UUID who, String id) {
        Title t = titles.get(id);
        if (t == null) return 2;
        if (t.unique()) {
            for (UUID other : store.holders(id)) {
                if (!other.equals(who)) store.revoke(other, id);
            }
        }
        if (!store.give(who, id)) return 1;
        Player online = Bukkit.getPlayer(who);
        if (online != null) {
            if (getConfig().getBoolean("notify-on-unlock", true)) {
                online.sendMessage(Component.text("Title unlocked: ", NamedTextColor.GOLD).append(component(t.display()))
                        .append(Component.text("  (/titles)", NamedTextColor.GRAY)));
            }
            if (getConfig().getBoolean("auto-equip-first", true) && store.equipped(who) == null) store.equip(who, id);
        }
        return 0;
    }

    // ---- titles.yml ----

    private void loadTitles() {
        titles.clear();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(titlesFile);
        ConfigurationSection sec = y.getConfigurationSection("titles");
        if (sec == null) return;
        for (String id : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(id);
            if (s == null || !ID.matcher(id).matches()) {
                getLogger().warning("titles.yml: skipping '" + id + "' (ids are lowercase letters, numbers and _)");
                continue;
            }
            String earn = s.getString("earn.placeholder");
            if (earn != null && earn.isBlank()) earn = null;
            titles.put(id, new Title(id, s.getString("display", id), s.getString("description", ""), s.getBoolean("unique"), s.getBoolean("hidden"), earn, s.getDouble("earn.at-least", 1)));
        }
    }

    private boolean saveTitles() {
        YamlConfiguration y = new YamlConfiguration();
        y.options().setHeader(List.of("Titles. Edit here (then /titles reload) or in game with /titles create|display|describe|unique|hidden|delete.",
                "display: & colour codes and &#rrggbb hex. unique: one holder at a time. hidden: not listed until owned.",
                "earn: placeholder (a PlaceholderAPI number, e.g. %tsx_player_medals_total%) + at-least: granted automatically once it reaches that number."));
        for (Title t : titles.values()) {
            String b = "titles." + t.id();
            y.set(b + ".display", t.display());
            if (!t.description().isBlank()) y.set(b + ".description", t.description());
            if (t.unique()) y.set(b + ".unique", true);
            if (t.hidden()) y.set(b + ".hidden", true);
            if (t.earn() != null) {
                y.set(b + ".earn.placeholder", t.earn());
                y.set(b + ".earn.at-least", t.atLeast());
            }
        }
        if (titles.isEmpty()) y.createSection("titles");
        try {
            y.save(titlesFile);
            return true;
        } catch (IOException e) {
            getLogger().warning("Could not write titles.yml: " + e.getMessage());
            return false;
        }
    }

    // ---- commands ----

    private static Component msg(String s, NamedTextColor c) { return Component.text(s, c); }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] a) {
        String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
        boolean admin = sender.hasPermission("playertitles.admin");
        switch (sub) {
            case "", "menu" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                if (!p.hasPermission("playertitles.use")) { p.sendMessage(msg("No permission.", NamedTextColor.RED)); return true; }
                gui.open(p, 0);
            }
            case "equip" -> {
                if (!(sender instanceof Player p) || !p.hasPermission("playertitles.use")) return true;
                if (a.length < 2) { p.sendMessage(msg("Usage: /titles equip <title>", NamedTextColor.RED)); return true; }
                equip(p, a[1].toLowerCase(Locale.ROOT));
            }
            case "clear", "unequip", "remove" -> {
                if (sender instanceof Player p && p.hasPermission("playertitles.use")) unequip(p);
            }
            case "nametags", "hide", "overhead" -> {
                if (!(sender instanceof Player p) || !p.hasPermission("playertitles.use")) return true;
                if (!nametag.enabled()) { p.sendMessage(msg("Titles above heads are turned off on this server.", NamedTextColor.RED)); return true; }
                boolean on = a.length > 1 ? a[1].equalsIgnoreCase("on") : !nametag.sees(p);
                nametag.setSees(p, on);
                p.sendMessage(msg(on ? "You now see other players' titles above their heads. /titles hide to turn it off." : "Other players' titles are hidden above their heads. /titles hide to show them again.", on ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
            }
            case "show", "flex" -> {
                if (!(sender instanceof Player p) || !p.hasPermission("playertitles.use")) return true;
                show(p);
            }
            case "list" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                List<Title> mine = ownedTitles(p.getUniqueId());
                p.sendMessage(msg("Your titles (" + mine.size() + "/" + titles.size() + "):", NamedTextColor.GOLD));
                for (Title t : mine) p.sendMessage(Component.text(" - " + t.id() + "  ", NamedTextColor.GRAY).append(component(t.display())));
            }
            default -> {
                if (!admin) { sender.sendMessage(msg("Unknown subcommand. Try /titles", NamedTextColor.RED)); return true; }
                adminCommand(sender, sub, a);
            }
        }
        return true;
    }

    private final Map<UUID, Long> showedAt = new java.util.concurrent.ConcurrentHashMap<>();

    /** /titles show: announce the equipped title to everyone; hover shows how it is earned. */
    private void show(Player p) {
        Title t = equippedTitle(p.getUniqueId());
        if (t == null) { p.sendMessage(msg("You aren't wearing a title. Pick one with /titles.", NamedTextColor.RED)); return; }
        long cooldown = getConfig().getLong("show-cooldown-seconds", 30) * 1000L, now = System.currentTimeMillis();
        Long last = showedAt.get(p.getUniqueId());
        if (last != null && now - last < cooldown && !p.hasPermission("playertitles.admin")) {
            p.sendMessage(msg("Wait " + ((cooldown - (now - last)) / 1000 + 1) + "s before showing it off again.", NamedTextColor.RED));
            return;
        }
        showedAt.put(p.getUniqueId(), now);
        Component hover = component(t.display());
        if (!t.description().isBlank()) hover = hover.append(Component.newline()).append(Component.text(t.description(), NamedTextColor.GRAY));
        if (t.unique()) hover = hover.append(Component.newline()).append(Component.text("One of a kind", NamedTextColor.LIGHT_PURPLE));
        hover = hover.append(Component.newline()).append(Component.text(store.holders(t.id()).size() + " player(s) own it", NamedTextColor.DARK_GRAY));
        Component line = Component.text(p.getName(), NamedTextColor.YELLOW)
                .append(Component.text(" is showing off the title ", NamedTextColor.GRAY))
                .append(component(t.display()).hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(hover)));
        Bukkit.getServer().sendMessage(line);
    }

    private void adminCommand(CommandSender s, String sub, String[] a) {
        switch (sub) {
            case "create" -> {
                if (a.length < 3) { s.sendMessage(msg("Usage: /titles create <id> <display text>", NamedTextColor.RED)); return; }
                String id = a[1].toLowerCase(Locale.ROOT);
                if (!ID.matcher(id).matches()) { s.sendMessage(msg("id: lowercase letters, numbers and _ only (max 32).", NamedTextColor.RED)); return; }
                if (titles.containsKey(id)) { s.sendMessage(msg("That id exists. Use /titles display " + id + " <text>.", NamedTextColor.RED)); return; }
                titles.put(id, new Title(id, join(a, 2), "", false, false, null, 1));
                if (saveTitles()) s.sendMessage(msg("Created ", NamedTextColor.GREEN).append(component(titles.get(id).display())).append(msg(" (" + id + ")", NamedTextColor.GRAY)));
            }
            case "delete" -> {
                Title t = need(s, a, 1);
                if (t == null) return;
                titles.remove(t.id());
                store.purge(t.id());
                saveTitles();
                s.sendMessage(msg("Deleted " + t.id() + " and removed it from every player.", NamedTextColor.GREEN));
            }
            case "display", "describe", "unique", "hidden" -> {
                Title t = need(s, a, 1);
                if (t == null) return;
                if (a.length < 3) { s.sendMessage(msg("Usage: /titles " + sub + " <id> <value>", NamedTextColor.RED)); return; }
                String v = join(a, 2);
                Title n = switch (sub) {
                    case "display" -> t.withDisplay(v);
                    case "describe" -> t.withDescription(v);
                    case "unique" -> t.withUnique(Boolean.parseBoolean(v));
                    default -> t.withHidden(Boolean.parseBoolean(v));
                };
                titles.put(t.id(), n);
                if (saveTitles()) s.sendMessage(msg("Updated " + t.id() + ".", NamedTextColor.GREEN));
            }
            case "give", "revoke" -> {
                if (a.length < 3) { s.sendMessage(msg("Usage: /titles " + sub + " <player> <id>", NamedTextColor.RED)); return; }
                OfflinePlayer op = Bukkit.getPlayerExact(a[1]);
                if (op == null) op = Bukkit.getOfflinePlayerIfCached(a[1]);
                if (op == null) { s.sendMessage(msg("Never seen a player called " + a[1] + ".", NamedTextColor.RED)); return; }
                String id = a[2].toLowerCase(Locale.ROOT);
                if (sub.equals("give")) {
                    int r = grant(op.getUniqueId(), id);
                    s.sendMessage(r == 2 ? msg("No title '" + id + "'. /titles all", NamedTextColor.RED)
                            : r == 1 ? msg(op.getName() + " already has it.", NamedTextColor.YELLOW)
                            : msg("Gave " + id + " to " + op.getName() + ".", NamedTextColor.GREEN));
                } else {
                    s.sendMessage(store.revoke(op.getUniqueId(), id) ? msg("Took " + id + " from " + op.getName() + ".", NamedTextColor.GREEN)
                            : msg(op.getName() + " doesn't have it.", NamedTextColor.YELLOW));
                }
            }
            case "earn" -> {
                Title t = need(s, a, 1);
                if (t == null) return;
                if (a.length == 3 && a[2].equalsIgnoreCase("off")) {
                    titles.put(t.id(), t.withEarn(null, 1));
                    if (saveTitles()) s.sendMessage(msg(t.id() + " is no longer earned automatically.", NamedTextColor.GREEN));
                    return;
                }
                if (a.length < 4) { s.sendMessage(msg("Usage: /titles earn <id> <%placeholder%> <at-least>   (or: /titles earn <id> off)", NamedTextColor.RED)); return; }
                double min;
                try { min = Double.parseDouble(a[3]); } catch (NumberFormatException e) { s.sendMessage(msg("at-least must be a number.", NamedTextColor.RED)); return; }
                if (!a[2].contains("%")) { s.sendMessage(msg("The placeholder needs % signs, e.g. %tsx_player_medals_total%", NamedTextColor.RED)); return; }
                titles.put(t.id(), t.withEarn(a[2], min));
                if (saveTitles()) s.sendMessage(msg(t.id() + " is now earned at " + a[2] + " >= " + a[3] + (t.unique() ? " (ignored while the title is unique)" : "") + ". Checked every "
                        + getConfig().getInt("check-interval-seconds", 60) + "s and on join.", NamedTextColor.GREEN));
            }
            case "check" -> {
                OfflinePlayer op = a.length > 1 ? Bukkit.getPlayerExact(a[1]) : (s instanceof Player pl ? pl : null);
                if (!(op instanceof Player target)) { s.sendMessage(msg("Usage: /titles check <online player>", NamedTextColor.RED)); return; }
                int n = earner.check(target);
                s.sendMessage(msg("Checked " + target.getName() + ": " + n + " new title(s).", NamedTextColor.GREEN));
            }
            case "who" -> {
                Title t = need(s, a, 1);
                if (t == null) return;
                List<String> names = new ArrayList<>();
                for (UUID u : store.holders(t.id())) { OfflinePlayer o = Bukkit.getOfflinePlayer(u); names.add(o.getName() != null ? o.getName() : u.toString()); }
                s.sendMessage(msg(t.id() + " held by " + names.size() + ": " + String.join(", ", names), NamedTextColor.GOLD));
            }
            case "all" -> {
                s.sendMessage(msg("Titles (" + titles.size() + "):", NamedTextColor.GOLD));
                for (Title t : titles.values()) s.sendMessage(Component.text(" " + t.id() + (t.unique() ? " [unique]" : "") + (t.hidden() ? " [hidden]" : "") + "  ", NamedTextColor.GRAY)
                        .append(component(t.display())));
            }
            case "reload" -> { reloadConfig(); loadTitles(); nametag.restart(); s.sendMessage(msg("Reloaded " + titles.size() + " titles.", NamedTextColor.GREEN)); }
            default -> s.sendMessage(msg("Admin: create, delete, display, describe, unique, hidden, earn, check, give, revoke, who, all, reload", NamedTextColor.GRAY));
        }
    }

    private Title need(CommandSender s, String[] a, int i) {
        if (a.length <= i) { s.sendMessage(msg("Which title? /titles all", NamedTextColor.RED)); return null; }
        Title t = titles.get(a[i].toLowerCase(Locale.ROOT));
        if (t == null) s.sendMessage(msg("No title '" + a[i] + "'. /titles all", NamedTextColor.RED));
        return t;
    }

    private static String join(String[] a, int from) {
        return String.join(" ", java.util.Arrays.copyOfRange(a, from, a.length));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command c, String alias, String[] a) {
        boolean admin = sender.hasPermission("playertitles.admin");
        List<String> out = new ArrayList<>();
        if (a.length == 1) {
            out.addAll(List.of("equip", "clear", "list", "show", "hide"));
            if (admin) out.addAll(List.of("create", "delete", "display", "describe", "unique", "hidden", "earn", "check", "give", "revoke", "who", "all", "reload"));
        } else if (a.length == 2) {
            switch (a[0].toLowerCase(Locale.ROOT)) {
                case "nametags", "hide", "overhead" -> out.addAll(List.of("on", "off"));
                case "equip" -> { if (sender instanceof Player p) ownedTitles(p.getUniqueId()).forEach(t -> out.add(t.id())); }
                case "check", "give", "revoke" -> { if (admin) Bukkit.getOnlinePlayers().forEach(p -> out.add(p.getName())); }
                case "delete", "display", "describe", "unique", "hidden", "earn", "who" -> { if (admin) out.addAll(titles.keySet()); }
                default -> { }
            }
        } else if (a.length == 3 && admin) {
            switch (a[0].toLowerCase(Locale.ROOT)) {
                case "give", "revoke" -> out.addAll(titles.keySet());
                case "unique", "hidden" -> out.addAll(List.of("true", "false"));
                default -> { }
            }
        }
        String last = a[a.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(last));
        return out;
    }
}
