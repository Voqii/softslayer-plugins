package cupprobe;

import net.sacredlabyrinth.phaed.simpleclans.Clan;
import net.sacredlabyrinth.phaed.simpleclans.ClanPlayer;
import net.sacredlabyrinth.phaed.simpleclans.SimpleClans;
import net.sacredlabyrinth.phaed.simpleclans.events.TagChangeEvent;
import net.sacredlabyrinth.phaed.simpleclans.managers.ClanManager;
import net.sacredlabyrinth.phaed.simpleclans.tag.TagManager;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.UUID;

/** SimpleClans helpers; only loaded when a clan subcommand runs. */
final class Clans {
    private Clans() {
    }

    static void handle(CupProbe plugin, CommandSender sender, String[] a) {
        if (Bukkit.getPluginManager().getPlugin("SimpleClans") == null) {
            sender.sendMessage("SimpleClans is not installed");
            return;
        }
        SimpleClans sc = SimpleClans.getInstance();
        ClanManager cm = sc.getClanManager();
        switch (a[1]) {
            case "create" -> {
                Player leader = Bukkit.getPlayerExact(a[3]);
                if (leader == null) throw new IllegalArgumentException(a[3] + " must be online");
                ClanPlayer old = cm.getClanPlayer(leader.getUniqueId());
                if (old != null && old.getClan() != null) old.getClan().removePlayerFromClan(leader.getUniqueId());
                cm.createClan(leader, a[2], a[2]);
                Clan c = cm.getClan(a[2]);
                if (c != null && !c.isVerified()) {
                    c.setVerified(true);
                    sc.getStorageManager().updateClan(c);
                }
                sender.sendMessage("created " + a[2] + " leader " + leader.getName() + " verified=" + (c != null && c.isVerified()));
            }
            case "place" -> {
                UUID u = CupProbe.uuid(a[2]);
                Clan c = cm.getClan(a[3]);
                if (c == null) throw new IllegalArgumentException("no clan " + a[3]);
                ClanPlayer cp = cm.getCreateClanPlayer(u);
                if (cp.getClan() != null) cp.getClan().removePlayerFromClan(u);
                c.addPlayerToClan(cm.getCreateClanPlayer(u));
                sender.sendMessage("placed " + a[2] + " in " + c.getTag());
            }
            case "kick" -> {
                UUID u = CupProbe.uuid(a[2]);
                ClanPlayer cp = cm.getClanPlayer(u);
                if (cp == null || cp.getClan() == null) {
                    sender.sendMessage(a[2] + " is not in a clan");
                    return;
                }
                String tag = cp.getClan().getTag();
                cp.getClan().removePlayerFromClan(u);
                sender.sendMessage("kicked " + a[2] + " from " + tag);
            }
            case "backdate" -> {
                UUID u = CupProbe.uuid(a[2]);
                ClanPlayer cp = cm.getClanPlayer(u);
                if (cp == null) throw new IllegalArgumentException(a[2] + " is not in a clan");
                cp.setJoinDate(System.currentTimeMillis() - Long.parseLong(a[3]) * 3_600_000L);
                sc.getStorageManager().updateClanPlayer(cp);
                sender.sendMessage("backdated " + a[2] + " joinDate=" + cp.getJoinDate());
            }
            case "tag" -> {
                Clan c = cm.getClan(a[2]);
                if (c == null) throw new IllegalArgumentException("no clan " + a[2]);
                Player actor = null;
                for (ClanPlayer l : c.getLeaders()) {
                    Player p = Bukkit.getPlayer(l.getUniqueId());
                    if (p != null) actor = p;
                }
                if (actor == null && !Bukkit.getOnlinePlayers().isEmpty()) actor = Bukkit.getOnlinePlayers().iterator().next();
                if (actor == null) throw new IllegalArgumentException("need an online player for TagChangeEvent");
                TagChangeEvent ev = new TagChangeEvent(actor, c, a[3]);
                Bukkit.getPluginManager().callEvent(ev);
                if (ev.isCancelled()) {
                    sender.sendMessage("tag change cancelled");
                    return;
                }
                String err = TagManager.retag(c, ev.getNewTag());
                sender.sendMessage(err == null ? "retagged " + a[2] + " -> " + c.getTag() : "retag failed: " + err);
            }
            default -> sender.sendMessage("clan create|place|kick|backdate|tag");
        }
    }
}
