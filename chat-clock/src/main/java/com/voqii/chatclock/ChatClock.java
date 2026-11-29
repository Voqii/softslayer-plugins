package com.voqii.chatclock;

import io.papermc.paper.event.player.AsyncChatEvent;
import io.papermc.paper.chat.ChatRenderer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Puts a "sent at" hover on every chat line, rendered per viewer: UTC by default, or the timezone the
 * viewer picked with /clock. Named zones come from Java's tz database, so DST switches happen by themselves.
 * The hover sits on the whole line, so parts with their own hover (InteractiveChat names, [item]) keep theirs.
 */
public final class ChatClock extends JavaPlugin implements Listener {

    private record Preset(String label, String zone) {}

    /** /clock key -> label + tz id. Order = order shown in /clock. */
    private static final Map<String, Preset> PRESETS = new LinkedHashMap<>();
    static {
        p("hawaii", "Hawaii", "Pacific/Honolulu");
        p("alaska", "Alaska", "America/Anchorage");
        p("pacific", "Pacific", "America/Los_Angeles");
        p("mountain", "Mountain", "America/Denver");
        p("arizona", "Arizona", "America/Phoenix");
        p("saskatchewan", "Saskatchewan", "America/Regina");
        p("central", "Central", "America/Chicago");
        p("mexico", "Mexico City", "America/Mexico_City");
        p("eastern", "Eastern", "America/New_York");
        p("atlantic", "Atlantic", "America/Halifax");
        p("newfoundland", "Newfoundland", "America/St_Johns");
        p("brazil", "Brazil", "America/Sao_Paulo");
        p("argentina", "Argentina", "America/Argentina/Buenos_Aires");
        p("uk", "UK", "Europe/London");
        p("ireland", "Ireland", "Europe/Dublin");
        p("portugal", "Portugal", "Europe/Lisbon");
        p("central-europe", "Central Europe", "Europe/Berlin");
        p("eastern-europe", "Eastern Europe", "Europe/Helsinki");
        p("turkey", "Turkey", "Europe/Istanbul");
        p("moscow", "Moscow", "Europe/Moscow");
        p("south-africa", "South Africa", "Africa/Johannesburg");
        p("egypt", "Egypt", "Africa/Cairo");
        p("nigeria", "Nigeria", "Africa/Lagos");
        p("dubai", "Dubai", "Asia/Dubai");
        p("pakistan", "Pakistan", "Asia/Karachi");
        p("india", "India", "Asia/Kolkata");
        p("bangladesh", "Bangladesh", "Asia/Dhaka");
        p("thailand", "Thailand", "Asia/Bangkok");
        p("vietnam", "Vietnam", "Asia/Ho_Chi_Minh");
        p("indonesia", "Western Indonesia", "Asia/Jakarta");
        p("philippines", "Philippines", "Asia/Manila");
        p("singapore", "Singapore", "Asia/Singapore");
        p("china", "China", "Asia/Shanghai");
        p("korea", "Korea", "Asia/Seoul");
        p("japan", "Japan", "Asia/Tokyo");
        p("perth", "Perth", "Australia/Perth");
        p("adelaide", "Adelaide", "Australia/Adelaide");
        p("brisbane", "Brisbane", "Australia/Brisbane");
        p("sydney", "Sydney", "Australia/Sydney");
        p("new-zealand", "New Zealand", "Pacific/Auckland");
    }
    private static void p(String key, String label, String zone) { PRESETS.put(key, new Preset(label, zone)); }

    private static final LegacyComponentSerializer AMP = LegacyComponentSerializer.legacyAmpersand();

    private NamespacedKey zoneKey, h24Key;
    private DateTimeFormatter fmt12, fmt24;
    private boolean default24;
    private List<String> hover;

    @Override
    public void onEnable() {
        zoneKey = new NamespacedKey(this, "zone");
        h24Key = new NamespacedKey(this, "h24");
        saveDefaultConfig();
        loadSettings();
        getServer().getPluginManager().registerEvents(this, this);
    }

    private void loadSettings() {
        reloadConfig();
        fmt12 = pattern("format-12h", "EEE MMM d, h:mm a");
        fmt24 = pattern("format-24h", "EEE MMM d, HH:mm");
        default24 = getConfig().getBoolean("default-24h", false);
        hover = getConfig().getStringList("hover");
        if (hover.isEmpty()) hover = List.of("&7Sent &f{time} &7{zone}");
    }

    private DateTimeFormatter pattern(String path, String def) {
        String s = getConfig().getString(path, def);
        try {
            return DateTimeFormatter.ofPattern(s, Locale.ENGLISH);
        } catch (IllegalArgumentException e) {
            getLogger().warning(path + " '" + s + "' is not a valid pattern, using " + def);
            return DateTimeFormatter.ofPattern(def, Locale.ENGLISH);
        }
    }

    // ---- chat --------------------------------------------------------------------------------------

    /** MONITOR so we wrap whatever renderer the chat plugin (EssentialsChat etc.) settled on. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        Instant sent = Instant.now();
        ChatRenderer inner = e.renderer();
        e.renderer((source, displayName, message, viewer) -> {
            Component line = inner.render(source, displayName, message, viewer);
            if (!(viewer instanceof Player p)) return line;
            return Component.text().append(line).hoverEvent(HoverEvent.showText(hoverFor(p, sent))).build();
        });
    }

    private Component hoverFor(Player viewer, Instant sent) {
        ZoneId zone = zoneOf(viewer);
        ZonedDateTime t = sent.atZone(zone);
        String time = (is24(viewer) ? fmt24 : fmt12).format(t);
        String name = zoneName(zone, t);
        TextComponent.Builder b = Component.text();
        for (int i = 0; i < hover.size(); i++) {
            if (i > 0) b.append(Component.newline());
            b.append(AMP.deserialize(hover.get(i).replace("{time}", time).replace("{zone}", name)));
        }
        return b.build();
    }

    // ---- per-player settings (kept in the player's own data file) ----------------------------------

    private ZoneId zoneOf(Player p) {
        String id = p.getPersistentDataContainer().get(zoneKey, PersistentDataType.STRING);
        if (id == null) return ZoneOffset.UTC;
        try {
            return ZoneId.of(id);
        } catch (DateTimeException ex) {
            return ZoneOffset.UTC;
        }
    }

    private boolean is24(Player p) {
        Byte b = p.getPersistentDataContainer().get(h24Key, PersistentDataType.BYTE);
        return b == null ? default24 : b == 1;
    }

    /** "Saskatchewan time" for presets, "UTC", or the raw id/offset for anything else. */
    private static String zoneName(ZoneId zone, ZonedDateTime at) {
        if (zone.equals(ZoneOffset.UTC)) return "UTC";
        for (Preset pr : PRESETS.values()) if (pr.zone.equals(zone.getId())) return pr.label + " time";
        if (zone instanceof ZoneOffset) return "UTC" + zone.getId();
        return zone.getId() + " (UTC" + at.getOffset().getId().replace("Z", "") + ")";
    }

    /** Preset key, tz id (America/Regina, any case), or a fixed offset (-6, +5:30, UTC-6). */
    private static ZoneId parse(String in) {
        String s = in.trim();
        Preset pr = PRESETS.get(s.toLowerCase(Locale.ROOT));
        if (pr != null) return ZoneId.of(pr.zone);
        if (s.equalsIgnoreCase("utc") || s.equalsIgnoreCase("gmt")) return ZoneOffset.UTC;
        for (String id : ZoneId.getAvailableZoneIds()) if (id.equalsIgnoreCase(s)) return ZoneId.of(id);
        String off = s.replaceFirst("(?i)^(utc|gmt)", "");
        if (off.matches("[+-]\\d{1,2}(:?\\d{2})?")) {
            String sign = off.substring(0, 1), rest = off.substring(1).replace(":", "");
            String hh = rest.length() <= 2 ? rest : rest.substring(0, rest.length() - 2);
            String mm = rest.length() <= 2 ? "00" : rest.substring(rest.length() - 2);
            try {
                return ZoneOffset.of(sign + (hh.length() == 1 ? "0" + hh : hh) + ":" + mm);
            } catch (DateTimeException ex) {
                return null;
            }
        }
        return null;
    }

    // ---- /clock ------------------------------------------------------------------------------------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("reload") && sender.hasPermission("chatclock.admin")) {
            loadSettings();
            sender.sendMessage(Component.text("ChatClock reloaded.", NamedTextColor.GREEN));
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Players only.");
            return true;
        }
        PersistentDataContainer pdc = p.getPersistentDataContainer();
        if (args.length == 0) {
            showMenu(p);
            return true;
        }
        String arg = String.join(" ", args);
        if (arg.equalsIgnoreCase("12h") || arg.equalsIgnoreCase("24h")) {
            pdc.set(h24Key, PersistentDataType.BYTE, (byte) (arg.equalsIgnoreCase("24h") ? 1 : 0));
            confirm(p);
            return true;
        }
        ZoneId z = parse(arg);
        if (z == null) {
            p.sendMessage(Component.text("Unknown timezone '" + arg + "'. Try /clock for the list, a zone like America/Regina, or an offset like -6.", NamedTextColor.RED));
            return true;
        }
        if (z.equals(ZoneOffset.UTC)) pdc.remove(zoneKey); else pdc.set(zoneKey, PersistentDataType.STRING, z.getId());
        confirm(p);
        if (z instanceof ZoneOffset && !z.equals(ZoneOffset.UTC))
            p.sendMessage(Component.text("Fixed offsets don't follow daylight saving. Pick a named zone if yours changes.", NamedTextColor.GRAY));
        return true;
    }

    private void confirm(Player p) {
        ZonedDateTime now = ZonedDateTime.now(zoneOf(p));
        p.sendMessage(Component.text("Chat times now show in ", NamedTextColor.AQUA)
                .append(Component.text(zoneName(zoneOf(p), now), NamedTextColor.WHITE))
                .append(Component.text(". It's " + (is24(p) ? fmt24 : fmt12).format(now) + ".", NamedTextColor.AQUA)));
    }

    private void showMenu(Player p) {
        ZonedDateTime now = ZonedDateTime.now(zoneOf(p));
        p.sendMessage(Component.text("Your chat clock: ", NamedTextColor.AQUA)
                .append(Component.text(zoneName(zoneOf(p), now) + ", " + (is24(p) ? fmt24 : fmt12).format(now), NamedTextColor.WHITE)));
        TextComponent.Builder list = Component.text().append(Component.text("Pick one: ", NamedTextColor.GRAY));
        list.append(option("UTC", "utc", ZoneOffset.UTC, p));
        for (Map.Entry<String, Preset> e : PRESETS.entrySet())
            list.append(Component.text(" · ", NamedTextColor.DARK_GRAY)).append(option(e.getValue().label, e.getKey(), ZoneId.of(e.getValue().zone), p));
        p.sendMessage(list.build());
        p.sendMessage(Component.text("Or /clock <zone id or offset>, and /clock 12h | 24h", NamedTextColor.DARK_GRAY));
    }

    private Component option(String label, String key, ZoneId zone, Player p) {
        String nowThere = (is24(p) ? fmt24 : fmt12).format(ZonedDateTime.now(zone));
        boolean mine = zoneOf(p).equals(zone);
        return Component.text(label, mine ? NamedTextColor.GREEN : NamedTextColor.YELLOW)
                .hoverEvent(HoverEvent.showText(Component.text("Now there: " + nowThere)))
                .clickEvent(ClickEvent.runCommand("/clock " + key));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (args.length != 1) return List.of();
        String pre = args[0].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String k : PRESETS.keySet()) if (k.startsWith(pre)) out.add(k);
        for (String k : List.of("utc", "12h", "24h")) if (k.startsWith(pre)) out.add(k);
        if (pre.length() >= 2 && pre.contains("/") || pre.length() >= 3 && out.isEmpty())
            for (String id : ZoneId.getAvailableZoneIds()) if (id.toLowerCase(Locale.ROOT).startsWith(pre)) out.add(id);
        return out.size() > 60 ? out.subList(0, 60) : out;
    }
}
