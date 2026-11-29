package com.voqii.slayercup.cmd;

import com.voqii.slayercup.CupState;
import com.voqii.slayercup.SlayerCup;
import com.voqii.slayercup.core.FeaturedTrack;
import com.voqii.slayercup.core.MergeReport;
import com.voqii.slayercup.core.TimeFormat;
import com.voqii.slayercup.hooks.GhostHook;
import com.voqii.slayercup.store.Rows;
import com.voqii.slayercup.store.TrackRow;
import com.voqii.slayercup.store.WeekRow;
import com.voqii.slayercup.ts.TsBridge;
import com.voqii.slayercup.ts.TsTrack;
import com.voqii.slayercup.ui.ChatViews;
import com.voqii.slayercup.ui.CupDialogs;
import com.voqii.slayercup.ui.Messages;
import com.voqii.slayercup.week.TrackPicker;
import com.voqii.slayercup.week.WeekManager;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.voqii.slayercup.ui.Messages.u;

/** /cup (aliases /slayercup, /scup). */
public final class CupCommand implements TabExecutor {
    public static final String USE = "slayercup.use", ADMIN = "slayercup.admin", DEBUG = "slayercup.debug";
    private static final DateTimeFormatter AUDIT = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss", Locale.ENGLISH);

    private static final List<String> PLAYER_SUBS = List.of("drivers", "guilds", "track", "tracks", "season", "me",
            "history", "race", "notify", "help");
    private static final List<String> ADMIN_SUBS = List.of("close", "recompute", "reload", "void", "unvoid", "audit", "rewards");

    private final SlayerCup plugin;
    private final DebugCommands debug;

    public CupCommand(SlayerCup plugin) {
        this.plugin = plugin;
        this.debug = new DebugCommands(plugin);
    }

    private Messages msg() {
        return plugin.messages();
    }

    private CupState s() {
        return plugin.state();
    }

    private static void send(CommandSender to, List<Component> lines) {
        for (Component l : lines) to.sendMessage(l);
    }

    /** The server console and rcon count as having every permission (slayercup.debug defaults to false otherwise). */
    static boolean console(CommandSender s) {
        return s instanceof org.bukkit.command.ConsoleCommandSender || s instanceof org.bukkit.command.RemoteConsoleCommandSender;
    }

    static boolean has(CommandSender s, String p) {
        return console(s) || s.hasPermission(p);
    }

    /**
     * Delivers a DB read to the sender. Players get it asynchronously; the console and rcon wait (briefly) for it,
     * because an rcon reply only carries what's sent while the command runs.
     */
    private <T> void reply(CommandSender sender, java.util.concurrent.CompletableFuture<T> f, java.util.function.Consumer<T> then) {
        if (console(sender)) {
            try {
                then.accept(f.get(3, java.util.concurrent.TimeUnit.SECONDS));
            } catch (Exception e) {
                sender.sendMessage(Component.text("Database read failed: " + e));
            }
            return;
        }
        f.thenAccept(v -> Bukkit.getScheduler().runTask(plugin, () -> then.accept(v)));
    }

    private boolean perm(CommandSender s, String p) {
        if (has(s, p)) return true;
        s.sendMessage(msg().get("no-permission"));
        return false;
    }

    private void usage(CommandSender s, String u) {
        s.sendMessage(msg().get("usage", u("usage", u)));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!perm(sender, USE)) return true;
        if (!s().hasWeek()) {
            sender.sendMessage(msg().get("cup-closing"));
            return true;
        }
        if (args.length == 0) {
            if (sender instanceof Player p && plugin.caps().useDialog(p)) {
                plugin.dialogs().main(p);
            } else {
                send(sender, plugin.views().summary(sender));
            }
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        String[] rest = Arrays.copyOfRange(args, 1, args.length);
        switch (sub) {
            case "help" -> help(sender);
            case "drivers" -> {
                int page = rest.length > 0 ? parseInt(rest[0], 1) : 1;
                UUID me = sender instanceof Player p ? p.getUniqueId() : null;
                send(sender, plugin.views().drivers(me, page, plugin.cfg().chatPageSize, true));
            }
            case "guilds", "constructors" -> send(sender, plugin.views().guilds(true));
            case "track" -> {
                if (rest.length < 1) {
                    usage(sender, "/cup track <name|1-" + Math.max(1, s().tracks.size()) + ">");
                    return true;
                }
                FeaturedTrack t = featured(rest[0]);
                if (t == null) {
                    sender.sendMessage(msg().get("not-featured", u("track", rest[0])));
                    return true;
                }
                UUID me = sender instanceof Player p ? p.getUniqueId() : null;
                send(sender, plugin.views().track(t, me, 10, true));
            }
            case "tracks" -> tracks(sender, rest);
            case "season" -> {
                if (rest.length >= 1 && rest[0].equalsIgnoreCase("close")) {
                    if (!perm(sender, ADMIN)) return true;
                    if (rest.length < 2 || !rest[1].equalsIgnoreCase("confirm")) {
                        sender.sendMessage(msg().get("admin.season-close-preview", u("season", s().week.season())));
                        return true;
                    }
                    plugin.weeks().closeSeasonNow(sender);
                    return true;
                }
                send(sender, plugin.views().season(10, 100, true));
            }
            case "me" -> {
                UUID target;
                String name;
                if (rest.length >= 1) {
                    target = plugin.service().resolvePlayer(rest[0]);
                    if (target == null) {
                        sender.sendMessage(msg().get("unknown-player", u("player", rest[0])));
                        return true;
                    }
                    name = plugin.service().displayName(target);
                } else if (sender instanceof Player p) {
                    target = p.getUniqueId();
                    name = p.getName();
                } else {
                    sender.sendMessage(msg().get("player-only"));
                    return true;
                }
                send(sender, plugin.views().me(target, name));
            }
            case "history" -> history(sender, rest.length > 0 ? Math.max(1, parseInt(rest[0], 1)) : 1);
            case "race" -> race(sender, rest);
            case "notify" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(msg().get("player-only"));
                    return true;
                }
                if (rest.length < 1 || !(rest[0].equalsIgnoreCase("on") || rest[0].equalsIgnoreCase("off"))) {
                    usage(sender, "/cup notify <on|off>");
                    return true;
                }
                boolean on = rest[0].equalsIgnoreCase("on");
                plugin.notices().setNotify(p.getUniqueId(), p.getName(), on);
                p.sendMessage(msg().get(on ? "passed.notify-on" : "passed.notify-off"));
            }
            case "close" -> {
                if (!perm(sender, ADMIN)) return true;
                close(sender, rest);
            }
            case "recompute" -> {
                if (!perm(sender, ADMIN)) return true;
                recompute(sender);
            }
            case "reload" -> {
                if (!perm(sender, ADMIN)) return true;
                List<String> errors = plugin.reloadAll();
                if (errors.isEmpty()) sender.sendMessage(msg().get("admin.reloaded"));
                else sender.sendMessage(msg().get("admin.reload-failed", u("errors", String.join("; ", errors))));
            }
            case "void" -> {
                if (!perm(sender, ADMIN)) return true;
                voidCmd(sender, rest, true);
            }
            case "unvoid" -> {
                if (!perm(sender, ADMIN)) return true;
                voidCmd(sender, rest, false);
            }
            case "audit" -> {
                if (!perm(sender, ADMIN)) return true;
                audit(sender, rest);
            }
            case "rewards" -> {
                if (!perm(sender, ADMIN)) return true;
                if (rest.length < 1 || !rest[0].equalsIgnoreCase("retry")) {
                    usage(sender, "/cup rewards retry");
                    return true;
                }
                reply(sender, plugin.store().call(c -> Rows.rewards(c, "WHERE status IN ('PENDING','FAILED') ORDER BY scope, kind, position")),
                        rows -> {
                            plugin.rewards().dispatch(rows);
                            sender.sendMessage(msg().get("admin.rewards-retry", u("count", rows.size())));
                        });
            }
            case "debug" -> {
                if (!plugin.cfg().debug) {
                    sender.sendMessage(msg().get("debug-disabled"));
                    return true;
                }
                if (!perm(sender, DEBUG)) return true;
                debug.run(sender, rest);
            }
            default -> help(sender);
        }
        return true;
    }

    private static int parseInt(String s, int def) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    /** A featured track by slot number, command name or display name. */
    public FeaturedTrack featured(String arg) {
        int slot = parseInt(arg, -1);
        for (FeaturedTrack t : s().tracks) {
            if (t.slot() == slot || t.commandName().equalsIgnoreCase(arg) || t.displayName().equalsIgnoreCase(arg)) return t;
        }
        return null;
    }

    private void help(CommandSender s) {
        List<String[]> rows = new ArrayList<>(List.of(
                new String[]{"/cup", "this week's Cup"},
                new String[]{"/cup drivers [page]", "Drivers' standings"},
                new String[]{"/cup guilds", "Constructors' (guild) standings"},
                new String[]{"/cup track <name|1-3>", "one track's board"},
                new String[]{"/cup tracks", "this week's tracks and next week's"},
                new String[]{"/cup season", "season standings"},
                new String[]{"/cup me [player]", "positions, points and gaps"},
                new String[]{"/cup history [n]", "results from n weeks back"},
                new String[]{"/cup race <track>", "go to a Cup track"},
                new String[]{"/cup notify <on|off>", "\"you were passed\" notices"}));
        if (has(s, ADMIN)) {
            rows.addAll(List.of(
                    new String[]{"/cup tracks set|next|clear-next ...", "change tracks"},
                    new String[]{"/cup close [confirm]", "close this week now"},
                    new String[]{"/cup season close [confirm]", "close the season now"},
                    new String[]{"/cup recompute", "re-read TimingSystem times"},
                    new String[]{"/cup reload", "reload config.yml and messages.yml"},
                    new String[]{"/cup void|unvoid <player> [track|all] [reason]", "remove or restore results"},
                    new String[]{"/cup audit <player> [track]", "the run log"},
                    new String[]{"/cup rewards retry", "re-run pending or failed rewards"}));
        }
        if (has(s, DEBUG) && plugin.cfg().debug) {
            rows.add(new String[]{"/cup debug clock|tick|inject|perf|client|close-partial|state", "testing only"});
        }
        s.sendMessage(msg().get("chat.help-title"));
        for (String[] r : rows) s.sendMessage(msg().get("chat.help-row", u("cmd", r[0]), u("desc", r[1])));
    }

    private void tracks(CommandSender sender, String[] rest) {
        if (rest.length == 0) {
            sender.sendMessage(msg().get("chat.tracks-title"));
            if (s().tracks.isEmpty()) sender.sendMessage(msg().get("no-tracks"));
            for (FeaturedTrack t : s().tracks) {
                sender.sendMessage(msg().get("chat.tracks-row", u("slot", t.slot()), u("track", t.displayName()),
                        u("cmd", t.commandName()), Messages.c("easy", t.easy() ? msg().get("chat.tracks-easy") : Component.empty())));
            }
            TrackPicker.Pick next = plugin.weeks().previewNext();
            if (next.tracks().isEmpty()) {
                sender.sendMessage(msg().get("chat.tracks-next-none"));
            } else {
                sender.sendMessage(msg().get("chat.tracks-next", u("tracks", next.tracks().stream().map(FeaturedTrack::displayName)
                        .collect(Collectors.joining(", "))), u("source", next.source())));
            }
            return;
        }
        if (!perm(sender, ADMIN)) return;
        String op = rest[0].toLowerCase(Locale.ROOT);
        if (op.equals("clear-next")) {
            plugin.weeks().setOverride(null);
            sender.sendMessage(msg().get("admin.tracks-next-cleared"));
            return;
        }
        if (!op.equals("set") && !op.equals("next")) {
            usage(sender, "/cup tracks [set|next <t1> [t2] [t3] | clear-next]");
            return;
        }
        if (rest.length < 2 || rest.length > 6) {
            usage(sender, "/cup tracks " + op + " <t1> [t2] [t3]");
            return;
        }
        List<TsTrack> list = new ArrayList<>();
        for (int i = 1; i < rest.length; i++) {
            Optional<TsTrack> t = TsBridge.resolveTrack(rest[i]);
            if (t.isEmpty()) {
                sender.sendMessage(msg().get("unknown-track", u("track", rest[i])));
                return;
            }
            if (list.stream().noneMatch(x -> x.id() == t.get().id())) list.add(t.get());
        }
        String names = list.stream().map(TsTrack::displayName).collect(Collectors.joining(", "));
        if (op.equals("next")) {
            plugin.weeks().setOverride(list.stream().map(TsTrack::id).toList());
            sender.sendMessage(msg().get("admin.tracks-next", u("tracks", names)));
            return;
        }
        if (s().closing) {
            sender.sendMessage(msg().get("admin.busy"));
            return;
        }
        MergeReport rep;
        try {
            rep = plugin.service().replaceTracks(TrackPicker.featured(list, plugin.cfg()), "staff-set");
        } catch (ConcurrentModificationException e) {
            rep = MergeReport.zero();
        }
        sender.sendMessage(msg().get("admin.tracks-set", u("tracks", names), u("inserted", rep.inserted())));
        plugin.announcer().primeLeaders(s().standings);
        plugin.announcer().broadcast(msg().get("broadcast.tracks-changed", u("tracks", names)));
    }

    private void close(CommandSender sender, String[] rest) {
        if (s().closing || plugin.weeks().closeInProgress()) {
            sender.sendMessage(msg().get("admin.busy"));
            return;
        }
        String week = ChatViews.weekLabel(s().week.label());
        if (rest.length < 1 || !rest[0].equalsIgnoreCase("confirm")) {
            Instant end = plugin.weeks().forcedEnd();
            sender.sendMessage(msg().get("admin.close-preview", u("week", week), u("end", plugin.views().when(end.getEpochSecond()))));
            return;
        }
        plugin.weeks().runClose("forced", false, out -> {
            if (out.opened() == null) return;
            String tracks = out.openedTracks().stream().map(TrackRow::displayName).collect(Collectors.joining(", "));
            sender.sendMessage(msg().get("admin.closed", u("week", week), u("next", ChatViews.weekLabel(out.opened().label())),
                    u("tracks", tracks.isEmpty() ? "-" : tracks)));
        }, false);
    }

    private void recompute(CommandSender sender) {
        if (s().closing) {
            sender.sendMessage(msg().get("admin.busy"));
            return;
        }
        try {
            plugin.weeks().selfHealTracks();
            MergeReport r = plugin.service().backfill("recompute", true, true);
            sender.sendMessage(msg().get("admin.recompute", u("scanned", r.scanned()), u("inserted", r.inserted()),
                    u("improved", r.improved()), u("elapsed", r.elapsedMs())));
        } catch (ConcurrentModificationException e) {
            sender.sendMessage(Component.text("TimingSystem is still loading finishes; try again in a few seconds."));
        }
    }

    private void voidCmd(CommandSender sender, String[] rest, boolean voiding) {
        if (rest.length < 1) {
            usage(sender, voiding ? "/cup void <player> [track|all] [reason...]" : "/cup unvoid <player> [track|all]");
            return;
        }
        UUID uuid = plugin.service().resolvePlayer(rest[0]);
        if (uuid == null) {
            sender.sendMessage(msg().get("unknown-player", u("player", rest[0])));
            return;
        }
        String name = plugin.service().displayName(uuid);
        int trackId = 0;
        String scope = "all tracks";
        int reasonFrom = 1;
        if (rest.length >= 2 && !rest[1].equalsIgnoreCase("all")) {
            FeaturedTrack t = featured(rest[1]);
            if (t != null) {
                trackId = t.trackId();
                scope = t.displayName();
                reasonFrom = 2;
            }
        } else if (rest.length >= 2) {
            reasonFrom = 2;
        }
        if (!voiding) {
            if (plugin.service().unvoidPlayer(uuid, trackId)) {
                sender.sendMessage(msg().get("admin.unvoided", u("player", name), u("scope", scope)));
            } else {
                sender.sendMessage(msg().get("admin.not-voided", u("player", name), u("scope", scope)));
            }
            return;
        }
        String reason = rest.length > reasonFrom ? String.join(" ", Arrays.copyOfRange(rest, reasonFrom, rest.length)) : "-";
        plugin.service().voidPlayer(uuid, trackId, sender.getName(), reason);
        sender.sendMessage(msg().get("admin.voided", u("player", name), u("scope", scope), u("reason", reason)));
        Component staff = msg().get("admin.void-staff", u("by", sender.getName()), u("player", name), u("scope", scope), u("reason", reason));
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p != sender && p.hasPermission(ADMIN)) p.sendMessage(staff);
        }
        if (!(sender instanceof org.bukkit.command.ConsoleCommandSender)) {
            plugin.getLogger().info(sender.getName() + " voided " + name + " on " + scope + " (" + reason + ")");
        }
    }

    private void audit(CommandSender sender, String[] rest) {
        if (rest.length < 1) {
            usage(sender, "/cup audit <player> [track]");
            return;
        }
        UUID uuid = plugin.service().resolvePlayer(rest[0]);
        if (uuid == null) {
            sender.sendMessage(msg().get("unknown-player", u("player", rest[0])));
            return;
        }
        Integer trackId = null;
        if (rest.length >= 2) {
            FeaturedTrack t = featured(rest[1]);
            if (t != null) {
                trackId = t.trackId();
            } else {
                Optional<TsTrack> ts = TsBridge.resolveTrack(rest[1]);
                if (ts.isEmpty()) {
                    sender.sendMessage(msg().get("unknown-track", u("track", rest[1])));
                    return;
                }
                trackId = ts.get().id();
            }
        }
        String name = plugin.service().displayName(uuid);
        Integer tid = trackId;
        Map<Integer, String> names = new HashMap<>();
        for (TsTrack t : TsBridge.tracks()) names.put(t.id(), t.displayName());
        ZoneId zone = plugin.cfg().zone;
        reply(sender, plugin.store().call(c -> Rows.audit(c, uuid, tid, 15)), rows -> {
            if (rows.isEmpty()) {
                sender.sendMessage(msg().get("admin.audit-none", u("player", name)));
                return;
            }
            sender.sendMessage(msg().get("admin.audit-title", u("player", name)));
            for (Rows.RunLogRow r : rows) {
                sender.sendMessage(msg().get("admin.audit-row", u("at", Instant.ofEpochSecond(r.at()).atZone(zone).format(AUDIT)),
                        u("track", names.getOrDefault(r.trackId(), "#" + r.trackId())), u("time", TimeFormat.time(r.timeMs())),
                        u("guild", r.guildTag() == null ? "-" : r.guildTag()), u("source", r.source()), u("result", r.result())));
            }
        });
    }

    private void history(CommandSender sender, int n) {
        reply(sender, plugin.store().call(c -> {
            List<WeekRow> w = Rows.weeks(c, "WHERE status='CLOSED' ORDER BY week_id DESC LIMIT 1 OFFSET ?", n - 1);
            if (w.isEmpty()) return null;
            Map<Integer, String> names = new HashMap<>();
            for (TrackRow t : Rows.tracks(c, w.get(0).weekId())) names.put(t.trackId(), t.displayName());
            return new Object[]{w.get(0), Rows.results(c, w.get(0).weekId()), names};
        }), o -> {
            if (o == null) {
                sender.sendMessage(msg().get("chat.history-none"));
                return;
            }
            @SuppressWarnings("unchecked") List<Rows.ResultRow> rows = (List<Rows.ResultRow>) o[1];
            @SuppressWarnings("unchecked") Map<Integer, String> names = (Map<Integer, String>) o[2];
            send(sender, plugin.views().history(((WeekRow) o[0]).label(), rows, names));
        });
    }

    private void race(CommandSender sender, String[] rest) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(msg().get("player-only"));
            return;
        }
        if (rest.length < 1) {
            usage(sender, "/cup race <track>");
            return;
        }
        FeaturedTrack t = featured(rest[0]);
        if (t == null) {
            p.sendMessage(msg().get("not-featured", u("track", rest[0])));
            return;
        }
        CupDialogs.closeFor(p);
        if (GhostHook.isAvailable() && p.hasPermission("timingghost.use")) {
            p.performCommand("ttghost next");
        }
        p.performCommand("tt " + t.commandName());
    }

    // ------------------------------------------------------------------ tab completion

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!has(sender, USE)) return List.of();
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            out.addAll(PLAYER_SUBS);
            if (sender.hasPermission(ADMIN)) out.addAll(ADMIN_SUBS);
            if (has(sender, DEBUG) && plugin.cfg().debug) out.add("debug");
        } else {
            String sub = args[0].toLowerCase(Locale.ROOT);
            boolean admin = sender.hasPermission(ADMIN);
            switch (sub) {
                case "track", "race" -> {
                    if (args.length == 2) s().tracks.forEach(t -> out.add(t.commandName()));
                }
                case "tracks" -> {
                    if (args.length == 2 && admin) out.addAll(List.of("set", "next", "clear-next"));
                    else if (args.length >= 3 && admin && (args[1].equalsIgnoreCase("set") || args[1].equalsIgnoreCase("next"))) {
                        out.addAll(TsBridge.trackNames());
                    }
                }
                case "season" -> {
                    if (admin && args.length == 2) out.add("close");
                    if (admin && args.length == 3 && args[1].equalsIgnoreCase("close")) out.add("confirm");
                }
                case "close" -> {
                    if (admin && args.length == 2) out.add("confirm");
                }
                case "notify" -> {
                    if (args.length == 2) out.addAll(List.of("on", "off"));
                }
                case "rewards" -> {
                    if (admin && args.length == 2) out.add("retry");
                }
                case "me", "void", "unvoid", "audit" -> {
                    if (args.length == 2 && (sub.equals("me") || admin)) {
                        Bukkit.getOnlinePlayers().forEach(p -> out.add(p.getName()));
                        s().standings.drivers().stream().limit(50).forEach(d -> out.add(d.name()));
                    } else if (args.length == 3 && admin && !sub.equals("me")) {
                        s().tracks.forEach(t -> out.add(t.commandName()));
                        if (!sub.equals("audit")) out.add("all");
                    }
                }
                case "debug" -> {
                    if (has(sender, DEBUG) && plugin.cfg().debug) out.addAll(debug.complete(Arrays.copyOfRange(args, 1, args.length)));
                }
                default -> {
                }
            }
        }
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        return out.stream().distinct().filter(x -> x.toLowerCase(Locale.ROOT).startsWith(last)).sorted().toList();
    }
}
