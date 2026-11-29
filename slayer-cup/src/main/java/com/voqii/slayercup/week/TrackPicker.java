package com.voqii.slayercup.week;

import com.voqii.slayercup.config.CupConfig;
import com.voqii.slayercup.core.FeaturedTrack;
import com.voqii.slayercup.core.TrackRotation;
import com.voqii.slayercup.ts.TsBridge;
import com.voqii.slayercup.ts.TsTrack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Logger;

/** Week-open track choice (§2.3): staff override for next week, then manual list, then seeded rotation. Main thread. */
public final class TrackPicker {

    public record Pick(List<FeaturedTrack> tracks, String source) {
    }

    private final Logger log;

    public TrackPicker(Logger log) {
        this.log = log;
    }

    /** @param overrideIds the pending {@code /cup tracks next} ids, or null */
    public Pick pick(CupConfig cfg, long calendarIndex, int attempt, Set<Integer> previousIds, List<Integer> overrideIds,
                     boolean quiet) {
        if (overrideIds != null && !overrideIds.isEmpty()) {
            List<TsTrack> l = new ArrayList<>();
            for (int id : overrideIds) {
                Optional<TsTrack> t = TsBridge.trackById(id);
                if (t.isPresent()) l.add(t.get());
                else if (!quiet) log.warning("Next-week override track id " + id + " no longer exists; skipped");
            }
            if (!l.isEmpty()) return new Pick(featured(l, cfg), "override");
        }
        if (cfg.manualMode) {
            List<TsTrack> l = new ArrayList<>();
            Set<Integer> seen = new LinkedHashSet<>();
            for (String name : cfg.manual) {
                Optional<TsTrack> t = TsBridge.resolveTrack(name);
                if (t.isEmpty()) {
                    if (!quiet) log.warning("tracks.manual: no TimingSystem track called '" + name + "'; skipped");
                } else if (seen.add(t.get().id()) && l.size() < cfg.trackCount) {
                    l.add(t.get());
                }
            }
            return new Pick(featured(l, cfg), "manual");
        }
        List<TrackRotation.PoolTrack> pool = new ArrayList<>();
        Map<Integer, TsTrack> byId = new HashMap<>();
        for (CupConfig.PoolEntry e : cfg.pool) {
            Optional<TsTrack> t = TsBridge.resolveTrack(e.track());
            if (t.isEmpty()) {
                if (!quiet) log.warning("tracks.pool: no TimingSystem track called '" + e.track() + "'; skipped");
                continue;
            }
            if (cfg.requireOpen && (!t.get().open() || !t.get().timeTrial())) {
                if (!quiet) log.warning("tracks.pool: '" + e.track() + "' is closed or not a time-trial track; skipped");
                continue;
            }
            if (byId.putIfAbsent(t.get().id(), t.get()) == null) {
                pool.add(new TrackRotation.PoolTrack(t.get().id(), t.get().commandName().toLowerCase(Locale.ROOT), e.easy()));
            }
        }
        List<TrackRotation.PoolTrack> picked = TrackRotation.pick(pool, cfg.trackCount, cfg.seed, calendarIndex, attempt,
                previousIds, cfg.avoidRepeat, cfg.requireEasy);
        List<FeaturedTrack> out = new ArrayList<>();
        int slot = 1;
        for (TrackRotation.PoolTrack p : picked) {
            TsTrack t = byId.get(p.trackId());
            out.add(new FeaturedTrack(slot++, t.id(), t.commandName(), t.displayName(), p.easy()));
        }
        return new Pick(out, "rotation");
    }

    /** Tracks named by staff, in the given order (slot = order). */
    public static List<FeaturedTrack> featured(List<TsTrack> tracks, CupConfig cfg) {
        Set<String> easy = new java.util.HashSet<>();
        for (CupConfig.PoolEntry e : cfg.pool) {
            if (e.easy()) easy.add(e.track().toLowerCase(Locale.ROOT));
        }
        List<FeaturedTrack> out = new ArrayList<>();
        int slot = 1;
        for (TsTrack t : tracks) {
            out.add(new FeaturedTrack(slot++, t.id(), t.commandName(), t.displayName(),
                    easy.contains(t.commandName().toLowerCase(Locale.ROOT))));
        }
        return out;
    }
}
