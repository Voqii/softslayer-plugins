package com.voqii.slayercup.config;

import com.voqii.slayercup.store.RulesJson;
import com.voqii.slayercup.week.WeekCloser;
import org.bukkit.configuration.ConfigurationSection;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Parsed, validated config.yml. {@link #parse} never throws: a bad key falls back to its default and adds an
 * error that names the key ({@link ConfigValidator}).
 */
public final class CupConfig {

    public record PoolEntry(String track, boolean easy) {
    }

    // week
    public ZoneId zone = ZoneId.of("America/New_York");
    public DayOfWeek resetDay = DayOfWeek.MONDAY;
    public LocalTime resetTime = LocalTime.MIDNIGHT;
    public DayOfWeek freezeDay = DayOfWeek.SATURDAY;
    public LocalTime freezeTime = LocalTime.MIDNIGHT;
    // season
    public int seasonLength = 4;
    public LocalDate anchor; // null = auto
    // tracks
    public boolean manualMode = false;
    public int trackCount = 3;
    public List<String> manual = List.of();
    public List<PoolEntry> pool = List.of();
    public boolean requireEasy = true;
    public boolean avoidRepeat = true;
    public boolean requireOpen = true;
    public long seed = 1977;
    // scoring
    public int[] points = {25, 18, 15, 12, 10, 8, 6, 4, 2, 1};
    public int finisherPoint = 1;
    public int guildTopDrivers = 3;
    public long minTimeMs = 5000;
    public Map<String, Long> trackMinTimeMs = Map.of();
    // guilds
    public boolean guildsEnabled = true;
    public int minMembershipHours = 24;
    public int minPlaytimeHours = 1;
    public boolean requireVerified = false;
    public Set<String> excludedPlayers = Set.of(); // lower-case names or uuid strings
    // backfill
    public int startupWaitSeconds = 30;
    public int reconcileAfterSeconds = 300;
    public boolean honorTsDeletions = false;
    // announce
    public boolean announceP1 = true;
    public int p1CooldownSeconds = 30;
    public boolean announceGuildLead = true;
    public int guildLeadCooldownSeconds = 120;
    public boolean announceDriversLead = true;
    public int driversLeadCooldownSeconds = 120;
    public List<Integer> closingReminders = List.of(60, 10);
    public boolean announceNewWeek = true;
    public boolean joinReminder = true;
    public boolean announceResults = true;
    // passed
    public boolean passedEnabled = true;
    public int passedMaxPosition = 10;
    public int passedCooldownSeconds = 300;
    public int passedJoinDelaySeconds = 5;
    public int passedMaxOnJoin = 3;
    // ui
    public boolean chatOnly = false;
    public int dialogTop = 15;
    public int chatPageSize = 10;
    // rewards
    public boolean rewardsEnabled = true;
    public boolean allowEconomy = false;
    public Set<String> economyBlocklist = Set.of("eco", "economy", "money", "pay", "give", "essentials:eco",
            "essentials:give", "cmi", "points");
    public WeekCloser.RewardSpec weeklyRewards = WeekCloser.RewardSpec.none();
    public WeekCloser.RewardSpec seasonRewards = WeekCloser.RewardSpec.none();
    // discord
    public boolean discordEnabled = false;
    public String webhookUrl = "";
    public boolean discordPostNewWeek = false;
    public String discordUsername = "Slayer Cup";
    public boolean allowInsecureHttp = false;
    // podium (S2, not built in 1.0.0) / awards (S3)
    public boolean podiumEnabled = false;
    public boolean mostImproved = false;
    // debug
    public boolean debug = false;

    public record Parsed(CupConfig config, List<String> errors, List<String> warnings) {
    }

    public RulesJson rules() {
        return new RulesJson(points.clone(), finisherPoint, guildTopDrivers, minTimeMs, trackMinTimeMs);
    }

    public boolean isExcluded(java.util.UUID uuid, String name) {
        return excludedPlayers.contains(uuid.toString())
                || (name != null && excludedPlayers.contains(name.toLowerCase(Locale.ROOT)));
    }

    // ------------------------------------------------------------------ parsing

    public static Parsed parse(ConfigurationSection c) {
        CupConfig k = new CupConfig();
        List<String> err = new ArrayList<>();
        List<String> warn = new ArrayList<>();

        String tz = c.getString("week.timezone", "America/New_York");
        try {
            k.zone = ZoneId.of(tz);
        } catch (Exception e) {
            err.add("week.timezone: '" + tz + "' is not a valid time zone");
        }
        k.resetDay = day(c, "week.reset-day", k.resetDay, err);
        k.resetTime = time(c, "week.reset-time", k.resetTime, err);
        k.freezeDay = day(c, "week.freeze-day", k.freezeDay, err);
        k.freezeTime = time(c, "week.freeze-time", k.freezeTime, err);

        k.seasonLength = c.getInt("season.length-weeks", 4);
        if (k.seasonLength < 1) {
            err.add("season.length-weeks: must be at least 1");
            k.seasonLength = 4;
        }
        String anchor = c.getString("season.anchor", "auto");
        if (anchor != null && !anchor.equalsIgnoreCase("auto")) {
            try {
                LocalDate d = LocalDate.parse(anchor.trim());
                if (d.getDayOfWeek() != k.resetDay) {
                    err.add("season.anchor: " + d + " is a " + d.getDayOfWeek() + ", not the reset-day " + k.resetDay);
                } else {
                    k.anchor = d;
                }
            } catch (DateTimeParseException e) {
                err.add("season.anchor: '" + anchor + "' is not auto or YYYY-MM-DD");
            }
        }

        String mode = c.getString("tracks.mode", "rotate").toLowerCase(Locale.ROOT);
        if (!mode.equals("rotate") && !mode.equals("manual")) {
            err.add("tracks.mode: must be rotate or manual");
        } else {
            k.manualMode = mode.equals("manual");
        }
        k.trackCount = c.getInt("tracks.count", 3);
        if (k.trackCount < 1 || k.trackCount > 5) {
            err.add("tracks.count: must be 1-5");
            k.trackCount = 3;
        }
        k.manual = List.copyOf(c.getStringList("tracks.manual"));
        List<PoolEntry> pool = new ArrayList<>();
        List<?> rawPool = c.getList("tracks.pool", List.of());
        for (int i = 0; i < rawPool.size(); i++) {
            Object o = rawPool.get(i);
            if (o instanceof Map<?, ?> m && m.get("track") != null) {
                pool.add(new PoolEntry(String.valueOf(m.get("track")), Boolean.parseBoolean(String.valueOf(m.get("easy")))));
            } else if (o instanceof String s) {
                pool.add(new PoolEntry(s, false));
            } else {
                err.add("tracks.pool." + i + ": expected { track: <name>, easy: true|false }");
            }
        }
        k.pool = List.copyOf(pool);
        k.requireEasy = c.getBoolean("tracks.require-easy", true);
        k.avoidRepeat = c.getBoolean("tracks.avoid-repeat", true);
        k.requireOpen = c.getBoolean("tracks.require-open", true);
        k.seed = c.getLong("tracks.seed", 1977);

        List<Integer> pts = c.getIntegerList("scoring.points");
        if (!c.isSet("scoring.points")) {
            pts = List.of(25, 18, 15, 12, 10, 8, 6, 4, 2, 1);
        }
        if (pts.isEmpty() || pts.stream().anyMatch(p -> p < 0 || p > 1000)) {
            err.add("scoring.points: must be a non-empty list of values 0-1000");
        } else {
            k.points = pts.stream().mapToInt(Integer::intValue).toArray();
        }
        k.finisherPoint = c.getInt("scoring.finisher-point", 1);
        if (k.finisherPoint < 0 || k.finisherPoint > 1000) {
            err.add("scoring.finisher-point: must be 0-1000");
            k.finisherPoint = 1;
        }
        k.guildTopDrivers = c.getInt("scoring.guild-top-drivers", 3);
        if (k.guildTopDrivers < 1) {
            err.add("scoring.guild-top-drivers: must be at least 1");
            k.guildTopDrivers = 3;
        }
        k.minTimeMs = c.getLong("scoring.min-time-ms", 5000);
        if (k.minTimeMs < 0) {
            err.add("scoring.min-time-ms: must be >= 0");
            k.minTimeMs = 5000;
        }
        Map<String, Long> tmin = new LinkedHashMap<>();
        ConfigurationSection ts = c.getConfigurationSection("scoring.track-min-time-ms");
        if (ts != null) {
            for (String key : ts.getKeys(false)) {
                long v = ts.getLong(key, -1);
                if (v < 0) {
                    err.add("scoring.track-min-time-ms." + key + ": must be a number of ms >= 0");
                } else {
                    tmin.put(key.toLowerCase(Locale.ROOT), v);
                }
            }
        }
        k.trackMinTimeMs = Map.copyOf(tmin);

        k.guildsEnabled = c.getBoolean("guilds.enabled", true);
        k.minMembershipHours = nonNeg(c, "guilds.min-membership-hours", 24, err);
        k.minPlaytimeHours = nonNeg(c, "guilds.min-playtime-hours", 1, err);
        k.requireVerified = c.getBoolean("guilds.require-verified", false);
        Set<String> ex = new LinkedHashSet<>();
        for (String s : c.getStringList("excluded-players")) {
            ex.add(s.trim().toLowerCase(Locale.ROOT));
        }
        k.excludedPlayers = Set.copyOf(ex);

        k.startupWaitSeconds = nonNeg(c, "backfill.startup-wait-seconds", 30, err);
        k.reconcileAfterSeconds = nonNeg(c, "backfill.reconcile-after-seconds", 300, err);
        k.honorTsDeletions = c.getBoolean("reconcile.honor-ts-deletions", false);

        k.announceP1 = c.getBoolean("announce.p1", true);
        k.p1CooldownSeconds = nonNeg(c, "announce.p1-cooldown-seconds", 30, err);
        k.announceGuildLead = c.getBoolean("announce.guild-lead", true);
        k.guildLeadCooldownSeconds = nonNeg(c, "announce.guild-lead-cooldown-seconds", 120, err);
        k.announceDriversLead = c.getBoolean("announce.drivers-lead", true);
        k.driversLeadCooldownSeconds = nonNeg(c, "announce.drivers-lead-cooldown-seconds", 120, err);
        List<Integer> rem = c.isSet("announce.closing-reminders-minutes")
                ? c.getIntegerList("announce.closing-reminders-minutes") : List.of(60, 10);
        if (rem.stream().anyMatch(m -> m <= 0)) {
            err.add("announce.closing-reminders-minutes: values must be > 0");
        } else {
            k.closingReminders = rem.stream().sorted(java.util.Comparator.reverseOrder()).toList();
        }
        k.announceNewWeek = c.getBoolean("announce.new-week", true);
        k.joinReminder = c.getBoolean("announce.join-reminder", true);
        k.announceResults = c.getBoolean("announce.results", true);

        k.passedEnabled = c.getBoolean("passed.enabled", true);
        k.passedMaxPosition = nonNeg(c, "passed.max-position", 10, err);
        k.passedCooldownSeconds = nonNeg(c, "passed.cooldown-seconds", 300, err);
        k.passedJoinDelaySeconds = nonNeg(c, "passed.join-delay-seconds", 5, err);
        k.passedMaxOnJoin = nonNeg(c, "passed.max-on-join", 3, err);

        String ui = c.getString("ui.mode", "auto").toLowerCase(Locale.ROOT);
        if (!ui.equals("auto") && !ui.equals("chat")) {
            err.add("ui.mode: must be auto or chat");
        } else {
            k.chatOnly = ui.equals("chat");
        }
        k.dialogTop = Math.max(1, c.getInt("ui.dialog-top", 15));
        k.chatPageSize = Math.max(1, c.getInt("ui.chat-page-size", 10));

        k.rewardsEnabled = c.getBoolean("rewards.enabled", true);
        k.allowEconomy = c.getBoolean("rewards.allow-economy", false);
        if (c.isSet("rewards.economy-blocklist")) {
            Set<String> bl = new LinkedHashSet<>();
            for (String s : c.getStringList("rewards.economy-blocklist")) bl.add(s.toLowerCase(Locale.ROOT));
            k.economyBlocklist = Set.copyOf(bl);
        }
        k.weeklyRewards = rewards(c, "rewards.weekly", k, err, warn);
        k.seasonRewards = rewards(c, "rewards.season", k, err, warn);

        k.discordEnabled = c.getBoolean("discord.enabled", false);
        k.webhookUrl = c.getString("discord.webhook-url", "");
        k.discordPostNewWeek = c.getBoolean("discord.post-new-week", false);
        k.discordUsername = c.getString("discord.username", "Slayer Cup");
        k.allowInsecureHttp = c.getBoolean("discord.allow-insecure-http", false);
        if (k.discordEnabled) {
            String u = k.webhookUrl == null ? "" : k.webhookUrl.trim();
            boolean ok = u.startsWith("https://") || (k.allowInsecureHttp && u.startsWith("http://"));
            if (!ok) {
                err.add("discord.webhook-url: must start with https:// (or http:// with allow-insecure-http)");
                k.discordEnabled = false;
            }
        }
        k.podiumEnabled = c.getBoolean("podium.enabled", false);
        k.mostImproved = c.getBoolean("awards.most-improved", false);
        k.debug = c.getBoolean("debug.enabled", false);
        return new Parsed(k, List.copyOf(err), List.copyOf(warn));
    }

    private static int nonNeg(ConfigurationSection c, String key, int def, List<String> err) {
        if (c.isSet(key) && !(c.isInt(key) || c.isLong(key))) {
            err.add(key + ": must be a whole number");
            return def;
        }
        int v = c.getInt(key, def);
        if (v < 0) {
            err.add(key + ": must be >= 0");
            return def;
        }
        return v;
    }

    private static DayOfWeek day(ConfigurationSection c, String key, DayOfWeek def, List<String> err) {
        String s = c.getString(key, def.name());
        try {
            return DayOfWeek.valueOf(s.trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            err.add(key + ": '" + s + "' is not a day of the week");
            return def;
        }
    }

    private static LocalTime time(ConfigurationSection c, String key, LocalTime def, List<String> err) {
        String s = c.getString(key, def.toString());
        if (s == null || !s.trim().matches("\\d{2}:\\d{2}")) {
            err.add(key + ": '" + s + "' is not HH:mm");
            return def;
        }
        try {
            return LocalTime.parse(s.trim());
        } catch (DateTimeParseException e) {
            err.add(key + ": '" + s + "' is not HH:mm");
            return def;
        }
    }

    private static WeekCloser.RewardSpec rewards(ConfigurationSection c, String base, CupConfig k,
                                                List<String> err, List<String> warn) {
        Map<Integer, List<String>> drivers = placements(c, base + ".drivers", k, err, warn);
        Map<Integer, List<String>> cons = placements(c, base + ".constructors", k, err, warn);
        String scope = c.getString(base + ".constructors.scope", "drivers").toLowerCase(Locale.ROOT);
        if (!scope.equals("drivers") && !scope.equals("members")) {
            err.add(base + ".constructors.scope: must be drivers or members");
            scope = "drivers";
        }
        return new WeekCloser.RewardSpec(drivers, cons, scope);
    }

    private static Map<Integer, List<String>> placements(ConfigurationSection c, String base, CupConfig k,
                                                        List<String> err, List<String> warn) {
        Map<Integer, List<String>> out = new LinkedHashMap<>();
        ConfigurationSection s = c.getConfigurationSection(base);
        if (s == null) {
            return out;
        }
        for (String key : s.getKeys(false)) {
            if (key.equals("scope")) {
                continue;
            }
            int pos;
            try {
                pos = Integer.parseInt(key);
            } catch (NumberFormatException e) {
                err.add(base + "." + key + ": placement keys must be numbers (1, 2, 3, ...)");
                continue;
            }
            List<String> cmds = new ArrayList<>();
            for (String cmd : s.getStringList(key)) {
                String first = cmd.trim().replaceFirst("^/", "").split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
                if (!k.allowEconomy && k.economyBlocklist.contains(first)) {
                    err.add(base + "." + key + ": '" + cmd + "' looks like an economy/item command and rewards are "
                            + "cosmetic only (rewards.allow-economy: false); removed");
                    continue;
                }
                cmds.add(cmd.trim().replaceFirst("^/", ""));
            }
            if (!cmds.isEmpty()) {
                out.put(pos, List.copyOf(cmds));
            }
        }
        return out;
    }
}
