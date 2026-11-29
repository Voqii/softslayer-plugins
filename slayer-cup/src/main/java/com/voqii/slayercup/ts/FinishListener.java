package com.voqii.slayercup.ts;

import com.voqii.slayercup.SlayerCup;
import com.voqii.slayercup.core.RunRecord;
import com.voqii.slayercup.core.Source;
import me.makkuusen.timing.system.api.events.TimeTrialFinishEvent;
import me.makkuusen.timing.system.timetrial.TimeTrialFinish;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.time.Instant;

/**
 * Live capture. TimingSystem has already stored the finish when this fires (MONITOR). {@code isNewBestTime()} and
 * {@code getOldBestTime()} are never used: improvement is decided from the Cup's own state.
 */
public final class FinishListener implements Listener {
    private final SlayerCup plugin;

    public FinishListener(SlayerCup plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onFinish(TimeTrialFinishEvent e) {
        TimeTrialFinish f = e.getTimeTrialFinish();
        Player p = e.getPlayer();
        if (f == null || p == null || e.getTimeTrial() == null || e.getTimeTrial().getTrack() == null) {
            return;
        }
        int trackId = e.getTimeTrial().getTrack().getId();
        if (!plugin.state().isFeatured(trackId)) {
            return; // the O(1) fast path
        }
        long t0 = System.nanoTime();
        Instant now = plugin.clock().now();
        long a0 = System.nanoTime();
        var guild = plugin.service().attribute(p, now);
        plugin.perfAttr().record(System.nanoTime() - a0);
        RunRecord r = new RunRecord(trackId, p.getUniqueId(), p.getName(), f.getTime(), now.getEpochSecond(),
                f.getDate(), guild, f.getId(), Source.LIVE);
        plugin.service().accept(r, p);
        plugin.perfLive().record(System.nanoTime() - t0);
    }
}
