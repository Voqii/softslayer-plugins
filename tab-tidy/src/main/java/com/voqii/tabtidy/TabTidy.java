package com.voqii.tabtidy;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandSendEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;

/**
 * Hides commands a player can't use from their command list (tab-complete and the client's red/white highlighting).
 *
 * No list to maintain. Paper already hides commands that declare a permission. This covers the ones that don't but
 * whose plugin always checks a predictable node before running them. Today that is EssentialsX (and its Spawn/Chat
 * modules) and BlueSlimeCore. Essentials refuses every command unless the player has "essentials.<command>" (with /r using
 * essentials.msg), see com.earth2me.essentials.User#isAuthorized(IEssentialsCommand, String). We check the same node,
 * so a command is hidden exactly when Essentials would refuse it. Running a hidden command still works if typed;
 * the plugin itself still decides.
 *
 * 1.2: the table lives in plugins/TabTidy/rules.yml (show/hide lists too) and reloads with /tabtidy reload.
 * 1.1: also a table for plugins that check a permission inside the command instead of
 * declaring it: a label is shown only if the player has at least one of the listed nodes. The table was built by
 * running every visible command as a default player and recording the permission the plugin checked before refusing.
 * Namespaced duplicates ("plugin:command") are hidden too; they still run if typed.
 */
public final class TabTidy extends JavaPlugin implements Listener {

    private final Map<String, List<String>> table = new HashMap<>();

    private final java.util.Set<String> show = new java.util.HashSet<>();
    private final java.util.Set<String> hide = new java.util.HashSet<>();

    @Override
    public void onEnable() {
        saveResource("rules.yml", false) ; // only writes it the first time; never overwrites edits
        load();
        getServer().getPluginManager().registerEvents(this, this);
    }

    /** Reads plugins/TabTidy/rules.yml. A broken file keeps the previous rules and says why. */
    private boolean load() {
        java.io.File f = new java.io.File(getDataFolder(), "rules.yml");
        org.bukkit.configuration.file.YamlConfiguration y = new org.bukkit.configuration.file.YamlConfiguration();
        try {
            y.load(f);
        } catch (Exception e) {
            getLogger().warning("rules.yml has an error, keeping the old rules: " + e.getMessage());
            return false;
        }
        Map<String, List<String>> t = new HashMap<>();
        org.bukkit.configuration.ConfigurationSection sec = y.getConfigurationSection("rules");
        if (sec != null) {
            for (String label : sec.getKeys(false)) {
                List<String> nodes = sec.isList(label) ? sec.getStringList(label) : List.of(String.valueOf(sec.get(label)).split(","));
                t.put(label.toLowerCase(Locale.ROOT), nodes.stream().map(String::trim).filter(n -> !n.isEmpty()).toList());
            }
        }
        table.clear();
        table.putAll(t);
        show.clear();
        y.getStringList("show").forEach(l -> show.add(l.toLowerCase(Locale.ROOT).replaceFirst("^/", "")));
        hide.clear();
        y.getStringList("hide").forEach(l -> hide.add(l.toLowerCase(Locale.ROOT).replaceFirst("^/", "")));
        getLogger().info("Loaded " + table.size() + " rules, " + show.size() + " always shown, " + hide.size() + " always hidden");
        return true;
    }

    @Override
    public boolean onCommand(org.bukkit.command.CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1 || !args[0].equalsIgnoreCase("reload")) {
            sender.sendMessage("Usage: /tabtidy reload");
            return true;
        }
        if (load()) {
            Bukkit.getOnlinePlayers().forEach(Player::updateCommands); // resend the command list so it applies now
            sender.sendMessage("TabTidy reloaded: " + table.size() + " rules, " + show.size() + " always shown, "
                    + hide.size() + " always hidden.");
        } else {
            sender.sendMessage("rules.yml has an error (see console). Old rules kept.");
        }
        return true;
    }

    private boolean hasAny(Player player, List<String> nodes) {
        for (String n : nodes) {
            if (player.hasPermission(n.trim())) return true;
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onCommandSend(PlayerCommandSendEvent event) {
        Player player = event.getPlayer();
        if (player.hasPermission("tabtidy.bypass")) {
            return;
        }
        Map<String, Command> known = Bukkit.getCommandMap().getKnownCommands();
        // 1.2.1: index "ns:label" once per event instead of rescanning every known command for each label
        // (that was O(commands^2) and showed up at ~1% of the main thread on prod).
        Map<String, java.util.Set<String>> namespaces = new HashMap<>();
        index(namespaces, known.keySet());
        index(namespaces, event.getCommands());
        event.getCommands().removeIf(label -> {
            String low = label.toLowerCase(Locale.ROOT);
            if (show.contains(low)) {
                return false;
            }
            if (hide.contains(low)) {
                return true;
            }
            if (label.indexOf(':') >= 0) {
                return true; // namespaced duplicate; still runs if typed
            }
            List<String> rule = table.get(low);
            if (rule != null) {
                return !hasAny(player, rule);
            }
            Command command = known.get(label);
            String node = nodeFor(command);
            if (node == null || player.hasPermission(node)) {
                return false;
            }
            // A plain label can belong to two plugins (e.g. /compass: Essentials and BetonQuest). The one that actually
            // runs isn't always the one in the command map (some plugins register through Brigadier only), so a label is only
            // hidden when neither the command map nor the list sent to this player shows another plugin's "other:label".
            String owner = ((PluginIdentifiableCommand) command).getPlugin().getName();
            return !claimedByOther(namespaces.get(label), owner);
        });
    }

    private static void index(Map<String, java.util.Set<String>> out, java.util.Collection<String> labels) {
        for (String key : labels) {
            int c = key.indexOf(':');
            if (c > 0 && c < key.length() - 1) {
                out.computeIfAbsent(key.substring(c + 1), k -> new java.util.HashSet<>()).add(key.substring(0, c));
            }
        }
    }

    /** True if some plugin other than the owner also registers this label (as "other:label"). */
    private static boolean claimedByOther(java.util.Set<String> namespaces, String owner) {
        if (namespaces == null) return false;
        for (String ns : namespaces) {
            if (!ns.equalsIgnoreCase(owner) && !(isEssentials(owner) && ns.startsWith("essentials"))) {
                return true;
            }
        }
        return false;
    }

    /** The node the owning plugin checks before running this command, or null if we can't know it. */
    static String nodeFor(Command command) {
        if (command == null || command.getPermission() != null) {
            return null; // unknown, or Paper already filters it by its declared permission
        }
        if (command instanceof PluginIdentifiableCommand pic && isEssentials(pic.getPlugin().getName())) {
            String name = command.getName();
            return "essentials." + (name.equals("r") ? "msg" : name);
        }
        if (command instanceof PluginIdentifiableCommand pic && pic.getPlugin().getName().equals("BlueSlimeCore")) {
            return "blue.slime.core.command." + command.getName(); // BlueSlimeCore refuses with exactly this node
        }
        return null;
    }

    private static boolean isEssentials(String plugin) {
        return plugin.equals("Essentials") || plugin.startsWith("EssentialsX") || plugin.startsWith("Essentials");
    }
}
