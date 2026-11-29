package com.voqii.slayercup.cmd;

import com.voqii.slayercup.CupState;
import com.voqii.slayercup.SlayerCup;
import com.voqii.slayercup.core.FeaturedTrack;
import com.voqii.slayercup.core.MergeReport;
import com.voqii.slayercup.core.RunRecord;
import com.voqii.slayercup.core.Source;
import com.voqii.slayercup.store.Rows;
import com.voqii.slayercup.ui.ClientCaps;
import com.voqii.slayercup.week.WeekManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** /cup debug: testing only. Needs {@code debug.enabled: true} AND {@code slayercup.debug}. */
final class DebugCommands {
    private static final Pattern REL = Pattern.compile("^([+-])(\\d+)([dhm])$");

    private final SlayerCup plugin;

    DebugCommands(SlayerCup plugin) {
        this.plugin = plugin;
    }

    private static void say(CommandSender s, String text) {
        s.sendMessage(Component.text(text, NamedTextColor.GRAY));
    }

    void run(CommandSender sender, String[] a) {
        if (a.length == 0) {
            say(sender, "/cup debug clock show|+<n>(d|h|m)|-<n>(d|h|m)|set <ISO-local-datetime>|reset");
            say(sender, "/cup debug tick | inject <track> <count> [drivers] | perf | client <player> <auto|bedrock|old|java> | close-partial | state");
            return;
        }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "clock" -> clock(sender, a);
            case "tick" -> {
                plugin.weeks().tick();
                say(sender, "tick done: " + state());
            }
            case "inject" -> inject(sender, a);
            case "perf" -> perf(sender);
            case "client" -> {
                if (a.length < 3) {
                    say(sender, "/cup debug client <player> <auto|bedrock|old|java>");
                    return;
                }
                Player p = Bukkit.getPlayerExact(a[1]);
                if (p == null) {
                    say(sender, "not online: " + a[1]);
                    return;
                }
                ClientCaps.Override o;
                try {
                    o = ClientCaps.Override.valueOf(a[2].toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    say(sender, "mode must be auto, bedrock, old or java");
                    return;
                }
                plugin.caps().override(p.getUniqueId(), o);
                say(sender, "client " + p.getName() + " = " + o + " (dialogs: " + plugin.caps().useDialog(p) + ")");
            }
            case "close-partial" -> {
                if (!plugin.weeks().runClose("forced", true, out -> say(sender, "close-partial: week " + out.closed().weekId()
                        + " status=" + out.closed().status() + " (results written, stopped)"), false)) {
                    say(sender, "a close is already running");
                }
            }
            case "state" -> say(sender, state());
            default -> say(sender, "unknown debug command " + a[0]);
        }
    }

    private String state() {
        CupState s = plugin.state();
        if (!s.hasWeek()) return "no week";
        var w = s.week;
        List<String> tracks = new ArrayList<>();
        for (FeaturedTrack t : s.tracks) tracks.add(t.commandName());
        return "week_id=" + w.weekId() + " status=" + w.status() + (s.closing ? "(closing)" : "") + " attempt=" + w.attempt()
                + " calendar_index=" + w.calendarIndex() + " season=" + w.season() + " week_in_season=" + w.weekInSeason()
                + " label=" + w.label() + " start=" + Instant.ofEpochSecond(w.startsAt()) + " freeze="
                + (w.freezeAt() == null ? "none" : Instant.ofEpochSecond(w.freezeAt())) + " end=" + Instant.ofEpochSecond(w.endsAt())
                + " frozen=" + s.frozen + " snapshot=" + s.snapshot.size() + " tracks=[" + String.join(",", tracks) + "]"
                + " track_ids=" + s.featured + " bests=" + s.bests.size() + " voids=" + s.bests.voidKeys().size()
                + " pending_notices=" + s.pendingNotices.size() + " clock_offset_s=" + plugin.clock().offsetSeconds()
                + " now=" + plugin.clock().now();
    }

    private void clock(CommandSender sender, String[] a) {
        String op = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "show";
        long offset = plugin.clock().offsetSeconds();
        ZoneId zone = plugin.cfg().zone;
        Matcher m = REL.matcher(op);
        if (op.equals("show")) {
            say(sender, "now=" + plugin.clock().now() + " (" + plugin.clock().now().atZone(zone).toLocalDateTime() + " " + zone
                    + ") offset_s=" + offset);
            return;
        } else if (op.equals("reset")) {
            offset = 0;
        } else if (op.equals("set")) {
            if (a.length < 3) {
                say(sender, "/cup debug clock set <ISO-local-datetime, e.g. 2026-11-14T00:01>");
                return;
            }
            try {
                Instant target = LocalDateTime.parse(a[2]).atZone(zone).toInstant();
                offset = target.getEpochSecond() - Instant.now().getEpochSecond();
            } catch (RuntimeException e) {
                say(sender, "bad datetime: " + a[2]);
                return;
            }
        } else if (m.matches()) {
            long n = Long.parseLong(m.group(2)) * switch (m.group(3)) {
                case "d" -> 86400L;
                case "h" -> 3600L;
                default -> 60L;
            };
            offset += m.group(1).equals("+") ? n : -n;
        } else {
            say(sender, "/cup debug clock show|+<n>(d|h|m)|-<n>(d|h|m)|set <ISO>|reset");
            return;
        }
        plugin.clock().setOffsetSeconds(offset);
        String v = Long.toString(offset);
        plugin.state().meta.put("clock_offset_s", v);
        plugin.store().submit(c -> Rows.setMeta(c, "clock_offset_s", v));
        say(sender, "clock offset_s=" + offset + " now=" + plugin.clock().now() + " ("
                + plugin.clock().now().atZone(zone).toLocalDateTime() + " " + zone + ")");
    }

    private void inject(CommandSender sender, String[] a) {
        if (a.length < 3) {
            say(sender, "/cup debug inject <track> <count> [drivers]");
            return;
        }
        FeaturedTrack t = null;
        for (FeaturedTrack f : plugin.state().tracks) {
            if (f.commandName().equalsIgnoreCase(a[1]) || Integer.toString(f.slot()).equals(a[1])) t = f;
        }
        if (t == null) {
            say(sender, a[1] + " isn't a featured track");
            return;
        }
        int count, drivers;
        try {
            count = Integer.parseInt(a[2]);
            drivers = a.length > 3 ? Integer.parseInt(a[3]) : Math.min(count, 200);
        } catch (NumberFormatException e) {
            say(sender, "count and drivers must be numbers");
            return;
        }
        drivers = Math.max(1, drivers);
        Random rnd = new Random(1977L * 31 + t.trackId());
        int improved = 0;
        long now = plugin.clock().now().getEpochSecond();
        for (int i = 0; i < count; i++) {
            int d = i % drivers + 1;
            UUID uuid = UUID.nameUUIDFromBytes(("cupsynth" + d).getBytes(StandardCharsets.UTF_8));
            String name = String.format("Synth%03d", d);
            long ms = 55_000 + rnd.nextInt(20_001);
            RunRecord r = new RunRecord(t.trackId(), uuid, name, ms, now, null, null, null, Source.INJECT);
            long t0 = System.nanoTime();
            var res = plugin.service().accept(r, null);
            plugin.perfInject().record(System.nanoTime() - t0);
            if (res == com.voqii.slayercup.core.OfferResult.IMPROVED) improved++;
        }
        say(sender, "injected " + count + " runs for " + drivers + " synthetic drivers on " + t.commandName() + " (" + improved + " improved)");
    }

    private void perf(CommandSender sender) {
        say(sender, "LIVE: " + plugin.perfLive().summary());
        say(sender, "  of which guild attribution: " + plugin.perfAttr().summary());
        say(sender, "  of which UI (action bar, broadcasts, notices): " + plugin.perfUi().summary());
        say(sender, "INJECT: " + plugin.perfInject().summary());
        say(sender, "db_queue=" + plugin.store().queueDepth() + " reward_queue=" + plugin.rewards().queued());
        MergeReport b = plugin.service().lastBackfill();
        say(sender, "last_backfill(" + plugin.service().lastBackfillCause() + ")=" + (b == null ? "none" : b));
        int repeating = 0, oneShot = 0;
        List<String> lines = new ArrayList<>();
        for (BukkitTask task : Bukkit.getScheduler().getPendingTasks()) {
            if (task.getOwner() != plugin) continue;
            long period = period(task);
            if (task.getTaskId() == plugin.weeks().clockTaskId() && period <= 0) period = WeekManager.CLOCK_PERIOD_TICKS;
            if (period > 0) repeating++;
            else oneShot++;
            lines.add("  task id=" + task.getTaskId() + " sync=" + task.isSync() + " period=" + (period > 0 ? period : "one-shot"));
        }
        say(sender, "pending tasks owned by SlayerCup: " + repeating + " repeating, " + oneShot + " one-shot");
        lines.forEach(l -> say(sender, l));
    }

    /** CraftTask exposes getPeriod() publicly; read it reflectively (no server internals at compile time). */
    private static long period(BukkitTask task) {
        try {
            var m = task.getClass().getMethod("getPeriod");
            return ((Number) m.invoke(task)).longValue();
        } catch (ReflectiveOperationException | RuntimeException e) {
            return -1;
        }
    }

    List<String> complete(String[] a) {
        if (a.length <= 1) return List.of("clock", "tick", "inject", "perf", "client", "close-partial", "state");
        return switch (a[0].toLowerCase(Locale.ROOT)) {
            case "clock" -> a.length == 2 ? List.of("show", "+1d", "+1h", "-1h", "set", "reset") : List.of();
            case "inject" -> a.length == 2 ? plugin.state().tracks.stream().map(FeaturedTrack::commandName).toList() : List.of();
            case "client" -> a.length == 2 ? Bukkit.getOnlinePlayers().stream().map(Player::getName).toList()
                    : a.length == 3 ? List.of("auto", "bedrock", "old", "java") : List.of();
            default -> List.of();
        };
    }
}
