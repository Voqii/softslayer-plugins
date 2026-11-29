package com.voqii.boostpads;

import java.util.logging.Logger;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.flags.DoubleFlag;
import com.sk89q.worldguard.protection.flags.Flag;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.flags.registry.FlagConflictException;
import com.sk89q.worldguard.protection.flags.registry.FlagRegistry;

import org.bukkit.Location;
import org.bukkit.entity.Player;

/** Only touched when WorldGuard is installed, so BoostPads still loads without it. */
final class WGHook {

    /** Per-region overrides; null fields mean "use the config value". */
    record RegionPad(Double multiplier, Double minSpeed, Double maxSpeed) {}

    private static StateFlag PAD;
    private static DoubleFlag MULT, MIN, MAX;

    private WGHook() {}

    /** Must run in onLoad (WorldGuard locks its flag registry once it enables). */
    static void register(Logger log) {
        FlagRegistry reg = WorldGuard.getInstance().getFlagRegistry();
        PAD = flag(reg, new StateFlag("boost-pad", false), StateFlag.class, log);
        MULT = flag(reg, new DoubleFlag("boost-multiplier"), DoubleFlag.class, log);
        MIN = flag(reg, new DoubleFlag("boost-min-speed"), DoubleFlag.class, log);
        MAX = flag(reg, new DoubleFlag("boost-max-speed"), DoubleFlag.class, log);
    }

    private static <T extends Flag<?>> T flag(FlagRegistry reg, T f, Class<T> type, Logger log) {
        try {
            reg.register(f);
            return f;
        } catch (FlagConflictException | IllegalStateException e) {
            Flag<?> existing = reg.get(f.getName());
            if (type.isInstance(existing)) return type.cast(existing);
            log.warning("Could not register WorldGuard flag '" + f.getName() + "': " + e.getMessage());
            return null;
        }
    }

    static boolean ready() {
        return PAD != null;
    }

    /** The boost settings if this spot is inside a region with boost-pad allow, else null. */
    static RegionPad query(Location loc, Player driver) {
        if (PAD == null) return null;
        ApplicableRegionSet set = WorldGuard.getInstance().getPlatform().getRegionContainer().createQuery()
                .getApplicableRegions(BukkitAdapter.adapt(loc));
        var who = WorldGuardPlugin.inst().wrapPlayer(driver);
        if (set.queryState(who, PAD) != StateFlag.State.ALLOW) return null;
        return new RegionPad(
                MULT == null ? null : set.queryValue(who, MULT),
                MIN == null ? null : set.queryValue(who, MIN),
                MAX == null ? null : set.queryValue(who, MAX));
    }
}
