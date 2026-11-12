package probe;

import io.papermc.paper.entity.TeleportFlag;
import org.bukkit.Location;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

public final class TrailProbe extends JavaPlugin {
    @Override
    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        Player p = getServer().getPlayerExact(a[1]);
        switch (a[0]) {
            case "boat" -> { Boat b = (Boat) p.getWorld().spawnEntity(p.getLocation(), EntityType.OAK_BOAT); b.addPassenger(p); }
            case "passenger" -> { Player d = getServer().getPlayerExact(a[2]); d.getVehicle().addPassenger(p); }
            case "drive" -> {
                int ticks = Integer.parseInt(a[2]); double speed = Double.parseDouble(a[3]);
                Entity boat = p.getVehicle();
                new BukkitRunnable() { int n = 0; public void run() {
                    if (n++ >= ticks || !boat.isValid()) { cancel(); return; }
                    Location to = boat.getLocation().add(speed, 0, 0);
                    boat.teleport(to, TeleportFlag.EntityState.RETAIN_PASSENGERS);
                }}.runTaskTimer(this, 1, 1);
            }
            case "perm" -> p.addAttachment(this, a[2], Boolean.parseBoolean(a[3]));
            case "vanish" -> p.setMetadata("vanished", new FixedMetadataValue(this, Boolean.parseBoolean(a[2])));
            case "tp" -> p.teleport(getServer().getPlayerExact(a[2]).getLocation());
        }
        s.sendMessage("ok " + String.join(" ", a));
        return true;
    }
}
