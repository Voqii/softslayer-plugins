package cupprobe;

import me.makkuusen.timing.system.api.TimingSystemAPI;
import me.makkuusen.timing.system.api.events.TimeTrialFinishEvent;
import me.makkuusen.timing.system.api.events.TimeTrialStartEvent;
import me.makkuusen.timing.system.idb.DB;
import me.makkuusen.timing.system.idb.DbRow;
import me.makkuusen.timing.system.timetrial.TimeTrial;
import me.makkuusen.timing.system.timetrial.TimeTrialController;
import me.makkuusen.timing.system.timetrial.TimeTrialFinish;
import me.makkuusen.timing.system.tplayer.TPlayer;
import me.makkuusen.timing.system.track.Track;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

/**
 * TEST ONLY helper for the SlayerCup integration harness.
 * <pre>
 * cp_probe run &lt;track&gt; &lt;player&gt; &lt;ms&gt;            real TimeTrialStartEvent, then a finish 25 ticks later (like lp_probe run)
 * cp_probe seedat &lt;track&gt; &lt;player&gt; &lt;ms&gt; &lt;epochSec&gt; historical finish with an explicit date, no event
 * cp_probe tsdelete &lt;track&gt; &lt;player&gt;             delete the player's TS best (like /tt delete)
 * cp_probe clan create &lt;tag&gt; &lt;leader&gt;
 * cp_probe clan place &lt;player&gt; &lt;tag&gt;
 * cp_probe clan kick &lt;player&gt;
 * cp_probe clan backdate &lt;player&gt; &lt;hours&gt;
 * cp_probe clan tag &lt;oldTag&gt; &lt;newTag&gt;
 * </pre>
 */
public final class CupProbe extends JavaPlugin {

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        try {
            if (args.length == 0) {
                sender.sendMessage("cp_probe run|seedat|tsdelete|clan ...");
                return true;
            }
            switch (args[0]) {
                case "run" -> run(sender, args);
                case "seedat" -> seedAt(sender, args);
                case "tsdelete" -> tsDelete(sender, args);
                case "clan" -> Clans.handle(this, sender, args);
                default -> sender.sendMessage("unknown " + args[0]);
            }
        } catch (Exception e) {
            sender.sendMessage("error " + e);
            getLogger().warning("cp_probe " + String.join(" ", args) + " failed: " + e);
        }
        return true;
    }

    private static Track track(String name) {
        return TimingSystemAPI.getTrack(name).orElseThrow(() -> new IllegalArgumentException("no track " + name));
    }

    @SuppressWarnings("deprecation")
    static UUID uuid(String name) {
        Player p = Bukkit.getPlayerExact(name);
        if (p != null) return p.getUniqueId();
        OfflinePlayer op = Bukkit.getOfflinePlayer(name);
        return op.getUniqueId();
    }

    private void run(CommandSender sender, String[] a) {
        Track track = track(a[1]);
        Player p = Bukkit.getPlayerExact(a[2]);
        if (p == null) throw new IllegalArgumentException(a[2] + " is not online");
        long ms = Long.parseLong(a[3]);
        TPlayer tp = TimingSystemAPI.getTPlayer(p.getUniqueId());
        TimeTrial tt = new TimeTrial(track, tp, java.time.Instant.now());
        TimeTrialController.timeTrials.put(p.getUniqueId(), tt);
        Bukkit.getPluginManager().callEvent(new TimeTrialStartEvent(p, tt));
        Bukkit.getScheduler().runTaskLater(this, () -> {
            TimeTrialFinish fin = track.getTimeTrials().newFinish(ms, p.getUniqueId());
            Bukkit.getPluginManager().callEvent(new TimeTrialFinishEvent(p, tt, fin, 0, true));
            TimeTrialController.timeTrials.remove(p.getUniqueId());
        }, 25L);
        sender.sendMessage("ok run " + p.getName() + " " + track.getCommandName() + " " + ms);
    }

    /** Same as TimeTrials.newFinish but with an explicit date, and no event (a historical finish). */
    private void seedAt(CommandSender sender, String[] a) throws Exception {
        Track track = track(a[1]);
        UUID uuid = uuid(a[2]);
        long ms = Long.parseLong(a[3]);
        long date = Long.parseLong(a[4]);
        Long id = DB.executeInsert("INSERT INTO `ts_finishes` (`trackId`, `uuid`, `date`, `time`, `isRemoved`) VALUES(?,?,?,?,0);",
                track.getId(), uuid.toString(), date, ms);
        DbRow row = DB.getFirstRow("SELECT * FROM `ts_finishes` WHERE `id` = ?;", id);
        TimeTrialFinish f = new TimeTrialFinish(row);
        track.getTimeTrials().addFinish(f);
        sender.sendMessage("seeded " + a[2] + " " + ms + " @" + date + " id=" + id);
    }

    private void tsDelete(CommandSender sender, String[] a) {
        Track track = track(a[1]);
        TPlayer tp = TimingSystemAPI.getTPlayer(uuid(a[2]));
        var tts = track.getTimeTrials();
        TimeTrialFinish best = tts.getBestFinish(tp);
        if (best == null) {
            sender.sendMessage("no finish for " + a[2] + " on " + a[1]);
            return;
        }
        tts.deleteBestFinish(tp, best);
        sender.sendMessage("deleted " + a[2] + " best " + best.getTime() + " id=" + best.getId());
    }
}
