package dev.voqii.cfareas;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import net.momirealms.customfishing.api.BukkitCustomFishingPlugin;
import net.momirealms.customfishing.api.mechanic.context.ContextKeys;
import net.momirealms.customfishing.api.mechanic.requirement.EmptyRequirement;
import net.momirealms.customfishing.api.mechanic.requirement.RequirementExpansion;
import net.momirealms.customfishing.api.mechanic.requirement.RequirementFactory;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Requirement "!region": true when the hook is NOT inside any of the listed WorldGuard regions.
 * CustomFishing only ships the positive "region" requirement. This is its mirror image, used to keep an older
 * biome-based pool from mixing into a newer area. Same arguments as "region": a list of region ids, or a section
 * with values / position (other = the hook, default; anything else = the player).
 * True when WorldGuard has no region manager for the world, so worlds without regions behave exactly as before.
 */
public class NotRegionExpansion extends RequirementExpansion<Player> {

    @Override public String getVersion() { return "1.0.0"; }
    @Override public String getAuthor() { return "voqii"; }
    @Override public String getRequirementType() { return "!region"; }

    @Override
    public RequirementFactory<Player> getRequirementFactory() {
        return (args, notSatisfiedActions, runActions) -> {
            Set<String> regions = new HashSet<>();
            boolean other = true;
            if (args instanceof List<?> list) {
                for (Object o : list) if (o instanceof String s) regions.add(s);
            } else if (args != null && args.getClass().getName().endsWith("Section")) {
                // the `position:` / `values:` form. The config class is not visible to expansion jars, so use reflection.
                try {
                    Object pos = args.getClass().getMethod("getString", String.class, String.class).invoke(args, "position", "other");
                    other = "other".equalsIgnoreCase(String.valueOf(pos));
                    Object vals = args.getClass().getMethod("getStringList", String.class).invoke(args, "values");
                    for (Object o : (List<?>) vals) regions.add(String.valueOf(o));
                } catch (ReflectiveOperationException e) {
                    BukkitCustomFishingPlugin.getInstance().getPluginLogger().warn("Could not read the !region section: " + e);
                    return EmptyRequirement.instance();
                }
            } else {
                BukkitCustomFishingPlugin.getInstance().getPluginLogger().warn("Invalid value type: "
                        + (args == null ? "null" : args.getClass().getSimpleName()) + " found at !region requirement, expected a list or a section");
                return EmptyRequirement.instance();
            }
            final boolean useHook = other;
            return context -> {
                Location location = useHook
                        ? Optional.ofNullable(context.arg(ContextKeys.OTHER_LOCATION)).orElse(context.holder().getLocation())
                        : context.holder().getLocation();
                RegionManager manager = WorldGuard.getInstance().getPlatform().getRegionContainer().get(BukkitAdapter.adapt(location.getWorld()));
                if (manager == null) return true;
                ApplicableRegionSet set = manager.getApplicableRegions(BlockVector3.at(location.getBlockX(), location.getBlockY(), location.getBlockZ()));
                for (ProtectedRegion region : set) {
                    if (regions.contains(region.getId())) return false;
                }
                return true;
            };
        };
    }
}
