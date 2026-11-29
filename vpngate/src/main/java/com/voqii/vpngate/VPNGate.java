package com.voqii.vpngate;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.GZIPInputStream;

/**
 * New accounts must join once from a non-VPN / non-hosting connection before they may use a VPN.
 * That first real-IP join lets LiteBans' IP bans and /alts see every alt account.
 */
public final class VPNGate extends JavaPlugin implements Listener, TabExecutor {

    private static final LegacyComponentSerializer AMP = LegacyComponentSerializer.legacyAmpersand();
    private static final String DB_NAME = "dbip-asn-lite.mmdb";
    private static final String BUNDLED_DB_MONTH = "2026-11";

    private volatile NetLookup net;
    private File dataFile;
    private YamlConfiguration data;
    private long installTime;
    private final Object lock = new Object();
    /** kick mode: accounts let through pre-login only so LiteBans can silent-kick them (uuid -> network) */
    private final Map<UUID, String> pendingKick = new java.util.concurrent.ConcurrentHashMap<>();
    private final Set<UUID> kicking = java.util.concurrent.ConcurrentHashMap.newKeySet();

    // ------------------------------------------------------------------ lifecycle
    @Override
    public void onEnable() {
        saveDefaultConfig();
        File db = new File(getDataFolder(), DB_NAME);
        if (!db.isFile()) {
            try (InputStream in = getResource(DB_NAME)) {
                if (in != null) Files.copy(in, db.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) { getLogger().warning("Could not unpack " + DB_NAME + ": " + e.getMessage()); }
        }
        dataFile = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
        if (data.getString("database-month") == null && db.isFile()) data.set("database-month", BUNDLED_DB_MONTH);
        if (!data.isLong("install-time") && !data.isInt("install-time")) {
            data.set("install-time", System.currentTimeMillis());
            saveData();
        }
        installTime = data.getLong("install-time");
        saveData();
        loadLookup();
        getServer().getPluginManager().registerEvents(this, this);
        Objects.requireNonNull(getCommand("vpngate")).setExecutor(this);
        if (getConfig().getBoolean("auto-update-database", true))
            Bukkit.getAsyncScheduler().runAtFixedRate(this, t -> updateDatabase(false), 1, 24 * 60, java.util.concurrent.TimeUnit.MINUTES);
        getLogger().info("VPNGate enabled. Players who first joined before "
                + new Date(installTime) + (getConfig().getBoolean("grandfather-existing-players", true) ? " are grandfathered." : " are NOT grandfathered."));
    }

    @Override
    public void onDisable() {
        try { if (net != null) net.close(); } catch (IOException ignored) { }
    }

    private void loadLookup() { loadLookup(true); }

    private void loadLookup(boolean reloadConfigFile) {
        if (reloadConfigFile) reloadConfig();
        FileConfiguration c = getConfig();
        Pattern kw = Pattern.compile(String.join("|", c.getStringList("vpn-network-keywords")), Pattern.CASE_INSENSITIVE);
        Set<String> vpnAsns = c.getStringList("vpn-asns").stream().map(s -> s.replaceAll("(?i)^AS", "").trim()).collect(Collectors.toSet());
        Set<String> allowAsns = c.getStringList("allow-asns").stream().map(s -> s.replaceAll("(?i)^AS", "").trim()).collect(Collectors.toSet());
        try {
            NetLookup n = new NetLookup(new File(getDataFolder(), DB_NAME), kw, vpnAsns, allowAsns,
                    c.getStringList("extra-vpn-ranges"), c.getStringList("allow-ranges"));
            NetLookup old = net; net = n;
            if (old != null) old.close();
            if (!n.hasDatabase()) getLogger().warning("No network database found - only extra-vpn-ranges will be blocked.");
        } catch (IOException e) {
            getLogger().severe("Could not open network database: " + e.getMessage());
        }
    }

    /** Monthly DB-IP Lite ASN refresh (free, CC BY 4.0). Keeps the current file if anything fails. */
    private void updateDatabase(boolean force) {
        File db = new File(getDataFolder(), DB_NAME);
        String month = LocalDate.now(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("yyyy-MM"));
        String have; synchronized (lock) { have = data.getString("database-month"); }
        if (!force && month.equals(have)) return;
        String url = "https://download.db-ip.com/free/dbip-asn-lite-" + month + ".mmdb.gz";
        File tmp = new File(getDataFolder(), DB_NAME + ".download");
        try {
            HttpURLConnection con = (HttpURLConnection) URI.create(url).toURL().openConnection();
            con.setConnectTimeout(15000); con.setReadTimeout(60000);
            con.setRequestProperty("User-Agent", "VPNGate/" + getPluginMeta().getVersion());
            if (con.getResponseCode() != 200) { getLogger().info("Database update not available yet (" + con.getResponseCode() + ")"); return; }
            try (InputStream in = new GZIPInputStream(con.getInputStream())) { Files.copy(in, tmp.toPath(), StandardCopyOption.REPLACE_EXISTING); }
            if (tmp.length() < 1_000_000) { tmp.delete(); return; }
            Files.move(tmp.toPath(), db.toPath(), StandardCopyOption.REPLACE_EXISTING);
            synchronized (lock) { data.set("database-month", month); }
            saveData();
            loadLookup(false);
            getLogger().info("Network database updated to " + month + ".");
        } catch (Exception e) {
            tmp.delete();
            getLogger().warning("Database update failed (keeping the current one): " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ data
    private void saveData() {
        String text;
        synchronized (lock) { text = data.saveToString(); }
        try { Files.writeString(dataFile.toPath(), text); } catch (IOException e) { getLogger().warning("Could not save data.yml: " + e.getMessage()); }
    }

    /** name -> uuid for every account that tried to join, so staff can look up accounts that were only ever blocked. */
    private void rememberName(String name, UUID id) {
        String k = "names." + name.toLowerCase(Locale.ROOT);
        boolean changed;
        synchronized (lock) { changed = !id.toString().equals(data.getString(k)); if (changed) data.set(k, id.toString()); }
        if (changed) saveData();
    }

    private boolean isVerified(UUID id) { synchronized (lock) { return data.isConfigurationSection("verified." + id); } }
    private boolean isAllowed(UUID id) { synchronized (lock) { return data.getStringList("allowed").contains(id.toString()); } }
    private boolean isRequired(UUID id) { synchronized (lock) { return data.getStringList("required").contains(id.toString()); } }

    private boolean isGrandfathered(UUID id) {
        if (!getConfig().getBoolean("grandfather-existing-players", true) || isRequired(id)) return false;
        OfflinePlayer op = Bukkit.getOfflinePlayer(id);
        long first = op.getFirstPlayed();
        return first > 0 && first < installTime;
    }

    private void addToList(String key, UUID id, boolean add) {
        synchronized (lock) {
            List<String> l = new ArrayList<>(data.getStringList(key));
            l.remove(id.toString());
            if (add) l.add(id.toString());
            data.set(key, l);
        }
    }

    private void markVerified(Player p, String ip, NetLookup.Verdict v) {
        String base = "verified." + p.getUniqueId();
        boolean changed;
        synchronized (lock) {
            boolean isNew = !data.isConfigurationSection(base);
            if (isNew) { data.set(base + ".since", System.currentTimeMillis()); data.set(base + ".first-ip", ip); data.set(base + ".first-network", v.network()); }
            data.set(base + ".name", p.getName());
            List<String> ips = new ArrayList<>(data.getStringList(base + ".real-ips"));
            changed = isNew || !ips.contains(ip);
            if (!ips.contains(ip)) { ips.add(ip); while (ips.size() > 25) ips.remove(0); data.set(base + ".real-ips", ips); }
        }
        if (changed) saveData();
    }

    private void logJoin(String name, UUID id, String ip, NetLookup.Verdict v, String result) {
        if (!getConfig().getBoolean("log-joins", true)) return;
        String line = String.join(",", ZonedDateTime.now(ZoneOffset.UTC).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME).substring(0, 19),
                name, id.toString(), ip, v.asn(), '"' + v.org().replace("\"", "'") + '"', v.vpn() ? "vpn" : "real", result) + "\n";
        synchronized (lock) {
            try { Files.writeString(new File(getDataFolder(), "joins.csv").toPath(), line,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND); } catch (IOException ignored) { }
        }
    }

    // ------------------------------------------------------------------ events
    @EventHandler(priority = EventPriority.HIGH)
    public void onPreLogin(AsyncPlayerPreLoginEvent e) {
        if (e.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) return;
        NetLookup n = net; if (n == null) return;
        InetAddress addr = e.getAddress();
        NetLookup.Verdict v = n.classify(addr);
        UUID id = e.getUniqueId(); String name = e.getName(); String ip = addr.getHostAddress();
        rememberName(name, id);
        if (!v.vpn()) { logJoin(name, id, ip, v, "allowed"); return; }
        String why;
        if (isVerified(id)) why = "verified";
        else if (isAllowed(id)) why = "allowed by staff";
        else if (isGrandfathered(id)) why = "grandfathered";
        else {
            boolean kickMode = "kick".equalsIgnoreCase(getConfig().getString("block-mode", "kick"));
            if (kickMode) pendingKick.put(id, v.network());
            else e.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, AMP.deserialize(getConfig().getString("kick-message", "")));
            logJoin(name, id, ip, v, "blocked");
            getLogger().info("Blocked " + name + " (unverified) from " + v.network());
            alert("&8[&cVPNGate&8] &f" + name + " &7was blocked: new account on a VPN/hosting network (&f" + v.network() + "&7).", "vpngate.notify");
            return;
        }
        logJoin(name, id, ip, v, "allowed-vpn (" + why + ")");
        if (getConfig().getBoolean("notify-vpn-joins", false))
            alert("&8[&eVPNGate&8] &f" + name + " &7joined through &f" + v.network() + " &7(" + why + ").", "vpngate.notify");
    }

    /** kick mode: silent LiteBans kick right after the join, so staff see it and it is in /history (like AcceptTheRules). */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoinBlocked(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (pendingKick.remove(p.getUniqueId()) == null) return;
        kicking.add(p.getUniqueId());
        String reason = getConfig().getString("kick-reason", "VPN detected - new accounts must join once without a VPN.")
                .replace("\n", " ").trim();
        String cmd = getConfig().getString("kick-command", "litebans:kick -s %player% %reason%")
                .replace("%player%", p.getName()).replace("%reason%", reason);
        p.getScheduler().runDelayed(this, t -> {
            boolean ok = false;
            try { ok = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd); }
            catch (Exception ex) { getLogger().warning("kick-command failed: " + ex.getMessage()); }
            if (!ok) getLogger().warning("kick-command '" + cmd + "' did not run - kicking directly instead.");
        }, null, 1L);
        // safety net: whatever happens with the command, they are never left on the server
        p.getScheduler().runDelayed(this, t -> {
            if (p.isOnline()) p.kick(AMP.deserialize(getConfig().getString("kick-message", "")));
        }, null, 40L);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJoinBlockedMessage(PlayerJoinEvent e) {
        if (kicking.contains(e.getPlayer().getUniqueId())) e.joinMessage(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onQuitBlocked(PlayerQuitEvent e) {
        if (kicking.remove(e.getPlayer().getUniqueId())) e.quitMessage(null);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (kicking.contains(p.getUniqueId())) return;
        if (p.getAddress() == null) return;
        InetAddress addr = p.getAddress().getAddress();
        NetLookup n = net; if (n == null) return;
        NetLookup.Verdict v = n.classify(addr);
        // only a join that actually got through (not stopped by LiteBans etc.) from a real connection counts
        if (!v.vpn() && !"local".equals(v.reason())) {
            boolean first = !isVerified(p.getUniqueId());
            Bukkit.getAsyncScheduler().runNow(this, t -> markVerified(p, addr.getHostAddress(), v));
            if (first && isRequired(p.getUniqueId())) { addToList("required", p.getUniqueId(), false); saveData(); }
        }
    }

    private void alert(String msg, String perm) {
        Component c = AMP.deserialize(msg);
        Bukkit.getGlobalRegionScheduler().execute(this, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) if (p.hasPermission(perm)) p.sendMessage(c);
        });
    }

    // ------------------------------------------------------------------ commands
    private void msg(CommandSender s, String m) { s.sendMessage(AMP.deserialize(m)); }

    @SuppressWarnings("deprecation")
    private OfflinePlayer resolve(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return online;
        OfflinePlayer op = Bukkit.getOfflinePlayerIfCached(name);
        if (op != null) return op;
        String id; synchronized (lock) { id = data.getString("names." + name.toLowerCase(Locale.ROOT)); }
        return id != null ? Bukkit.getOfflinePlayer(UUID.fromString(id)) : null;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (a.length == 0) {
            msg(s, "&6VPNGate &7- new accounts must join once without a VPN.");
            msg(s, "&e/" + label + " check <player> &7- verification status and real IPs seen");
            msg(s, "&e/" + label + " lookup <ip> &7- what network an IP belongs to");
            msg(s, "&e/" + label + " allow <player> &7- let this account use a VPN without verifying");
            msg(s, "&e/" + label + " require <player> &7- make this account verify again (removes grandfathering)");
            msg(s, "&e/" + label + " reload &7- reload config.yml");
            return true;
        }
        String sub = a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "reload" -> { loadLookup(); msg(s, "&aVPNGate config reloaded."); }
            case "updatedb" -> { Bukkit.getAsyncScheduler().runNow(this, t -> updateDatabase(true)); msg(s, "&7Checking for a database update..."); }
            case "lookup" -> {
                if (a.length < 2) { msg(s, "&cUsage: /" + label + " lookup <ip>"); return true; }
                try {
                    NetLookup.Verdict v = net.classify(InetAddress.getByName(a[1]));
                    msg(s, "&f" + a[1] + " &7-> &f" + v.network() + " &7: " + (v.vpn() ? "&cVPN/hosting" : "&areal connection") + " &8(" + v.reason() + ")");
                } catch (Exception ex) { msg(s, "&cNot a valid IP address."); }
            }
            case "check", "allow", "require" -> {
                if (a.length < 2) { msg(s, "&cUsage: /" + label + " " + sub + " <player>"); return true; }
                OfflinePlayer op = resolve(a[1]);
                if (op == null) { msg(s, "&cNo player called " + a[1] + " has joined this server."); return true; }
                UUID id = op.getUniqueId(); String name = op.getName() != null ? op.getName() : a[1];
                if (sub.equals("allow")) {
                    addToList("allowed", id, true); addToList("required", id, false); saveData();
                    msg(s, "&a" + name + " may now join through a VPN without verifying.");
                } else if (sub.equals("require")) {
                    synchronized (lock) { data.set("verified." + id, null); }
                    addToList("allowed", id, false); addToList("required", id, true); saveData();
                    msg(s, "&e" + name + " must now join once without a VPN. Their earlier verification and grandfathering were removed.");
                    Player p = op.getPlayer();
                    if (p != null && p.getAddress() != null && net.classify(p.getAddress().getAddress()).vpn())
                        msg(s, "&7They are online on a VPN right now; this applies from their next join.");
                } else {
                    String status;
                    if (isVerified(id)) status = "&averified";
                    else if (isAllowed(id)) status = "&ballowed by staff";
                    else if (isGrandfathered(id)) status = "&egrandfathered &7(joined before VPNGate, never verified)";
                    else status = "&cunverified &7(will be blocked on a VPN)";
                    msg(s, "&6" + name + "&7: " + status);
                    synchronized (lock) {
                        String b = "verified." + id;
                        if (data.isConfigurationSection(b)) {
                            msg(s, "&7First real join: &f" + new Date(data.getLong(b + ".since")) + " &7from &f" + data.getString(b + ".first-network"));
                            if (s.hasPermission("vpngate.seeips"))
                                msg(s, "&7Real IPs seen: &f" + String.join(", ", data.getStringList(b + ".real-ips")));
                        }
                    }
                }
            }
            default -> msg(s, "&cUnknown subcommand. Use /" + label + " for help.");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        if (a.length == 1) return filter(List.of("check", "lookup", "allow", "require", "reload", "updatedb"), a[0]);
        if (a.length == 2 && !a[0].equalsIgnoreCase("lookup"))
            return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), a[1]);
        return List.of();
    }

    private static List<String> filter(List<String> l, String pre) {
        return l.stream().filter(x -> x.toLowerCase(Locale.ROOT).startsWith(pre.toLowerCase(Locale.ROOT))).toList();
    }
}
