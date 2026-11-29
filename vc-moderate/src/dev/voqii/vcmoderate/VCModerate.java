package dev.voqii.vcmoderate;

import de.maxhenkel.voicechat.api.BukkitVoicechatService;
import de.maxhenkel.voicechat.api.Group;
import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

public final class VCModerate extends JavaPlugin implements VoicechatPlugin, TabExecutor {

    private volatile VoicechatServerApi api;

    @Override
    public void onEnable() {
        BukkitVoicechatService service = getServer().getServicesManager().load(BukkitVoicechatService.class);
        if (service == null) {
            getLogger().severe("Simple Voice Chat service not found, disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        service.registerPlugin(this);
        getCommand("vcmod").setExecutor(this);
        getCommand("vcmod").setTabCompleter(this);
    }

    @Override
    public String getPluginId() {
        return "vcmoderate";
    }

    @Override
    public void initialize(VoicechatApi voicechatApi) {
        if (voicechatApi instanceof VoicechatServerApi serverApi) {
            api = serverApi;
        }
    }

    private static String msg(String s) {
        return ChatColor.translateAlternateColorCodes('&', "&8[&bVC&8] &7" + s);
    }

    private List<Group> groups() {
        if (api == null) return Collections.emptyList();
        List<Group> list = new ArrayList<>(api.getGroups());
        list.sort(Comparator.comparing(g -> g.getName().toLowerCase(Locale.ROOT)));
        return list;
    }

    private List<String> members(Group group) {
        List<String> names = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            VoicechatConnection c = api.getConnectionOf(p.getUniqueId());
            if (c != null && c.getGroup() != null && c.getGroup().getId().equals(group.getId())) {
                names.add(p.getName());
            }
        }
        return names;
    }

    private Group find(String query) {
        List<Group> all = groups();
        for (Group g : all) if (g.getName().equalsIgnoreCase(query)) return g;
        for (Group g : all) if (g.getId().toString().equalsIgnoreCase(query)) return g;
        List<Group> prefix = all.stream().filter(g -> g.getName().toLowerCase(Locale.ROOT).startsWith(query.toLowerCase(Locale.ROOT))).toList();
        return prefix.size() == 1 ? prefix.get(0) : null;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (api == null) {
            sender.sendMessage(msg("&cVoice chat is not ready yet."));
            return true;
        }
        String sub = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "list" -> {
                List<Group> all = groups();
                if (all.isEmpty()) {
                    sender.sendMessage(msg("No voice chat groups right now."));
                    return true;
                }
                sender.sendMessage(msg("&f" + all.size() + " &7group(s):"));
                for (Group g : all) {
                    List<String> m = members(g);
                    String lock = g.hasPassword() ? "&c[locked] " : "&a[open] ";
                    String hidden = g.isHidden() ? "&8[hidden] " : "";
                    sender.sendMessage(ChatColor.translateAlternateColorCodes('&',
                            " " + lock + hidden + "&f" + g.getName() + " &7(" + m.size() + "): &f" + String.join("&7, &f", m)));
                }
                return true;
            }
            case "join" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(msg("&cOnly players can join a group."));
                    return true;
                }
                if (args.length < 2) {
                    sender.sendMessage(msg("Usage: /vcmod join <group>"));
                    return true;
                }
                VoicechatConnection conn = api.getConnectionOf(player.getUniqueId());
                if (conn == null || !conn.isConnected()) {
                    sender.sendMessage(msg("&cYou are not connected to voice chat."));
                    return true;
                }
                String query = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                Group g = find(query);
                if (g == null) {
                    sender.sendMessage(msg("&cNo single group matches \"" + query + "\". Try /vcmod list."));
                    return true;
                }
                conn.setGroup(g);
                sender.sendMessage(msg("Joined &f" + g.getName() + (g.hasPassword() ? " &7(password skipped)" : "")));
                getLogger().info(player.getName() + " joined voice group '" + g.getName() + "'"
                        + (g.hasPassword() ? " (locked)" : "") + " via /vcmod; members: " + String.join(", ", members(g)));
                return true;
            }
            case "leave" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(msg("&cOnly players can leave a group."));
                    return true;
                }
                VoicechatConnection conn = api.getConnectionOf(player.getUniqueId());
                if (conn == null || !conn.isInGroup()) {
                    sender.sendMessage(msg("You are not in a group."));
                    return true;
                }
                conn.setGroup(null);
                sender.sendMessage(msg("Left the group."));
                return true;
            }
            default -> {
                sender.sendMessage(msg("Usage: /vcmod list | /vcmod join <group> | /vcmod leave"));
                return true;
            }
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return List.of("list", "join", "leave").stream().filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).collect(Collectors.toList());
        }
        if (args.length >= 2 && args[0].equalsIgnoreCase("join")) {
            String typed = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).toLowerCase(Locale.ROOT);
            int skip = typed.lastIndexOf(' ') + 1;
            return groups().stream().map(Group::getName)
                    .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(typed))
                    .map(n -> n.substring(Math.min(skip, n.length())))
                    .collect(Collectors.toList());
        }
        return Collections.emptyList();
    }
}
