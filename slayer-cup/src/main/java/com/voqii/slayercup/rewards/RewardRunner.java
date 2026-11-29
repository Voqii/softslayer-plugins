package com.voqii.slayercup.rewards;

import com.voqii.slayercup.SlayerCup;
import com.voqii.slayercup.store.Rows;
import org.bukkit.Bukkit;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * Runs reward commands as the console on the main thread, at most 20 per tick, and records DONE/FAILED. The reward
 * log's primary key stops double grants; commands should still be idempotent (a crash between running a command
 * and recording it re-runs it).
 */
public final class RewardRunner {
    private static final int PER_TICK = 20;

    private final SlayerCup plugin;
    private final Deque<Rows.RewardRow> queue = new ArrayDeque<>();
    /** Rows queued or run successfully this session: the same row reaching dispatch twice (enable + resumed close) runs once. */
    private final java.util.Set<String> seen = new java.util.HashSet<>();
    private boolean running;

    public RewardRunner(SlayerCup plugin) {
        this.plugin = plugin;
    }

    public int queued() {
        return queue.size();
    }

    public void dispatch(List<Rows.RewardRow> rows) {
        for (Rows.RewardRow r : rows) {
            if (("PENDING".equals(r.status()) || "FAILED".equals(r.status())) && seen.add(key(r))) queue.add(r);
        }
        if (!running && !queue.isEmpty()) {
            running = true;
            Bukkit.getScheduler().runTask(plugin, this::drain);
        }
    }

    private static String key(Rows.RewardRow r) {
        return r.scope() + "|" + r.kind() + "|" + r.uuid() + "|" + r.command();
    }

    private void drain() {
        for (int i = 0; i < PER_TICK && !queue.isEmpty(); i++) {
            Rows.RewardRow r = queue.poll();
            boolean ok;
            String why = "";
            if (!r.command().matches("^[^\\n\\r]+$") || r.command().contains("{player}")) {
                ok = false;
                why = " (bad player name)";
            } else {
                try {
                    ok = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), r.command());
                    if (!ok) why = " (command returned false or doesn't exist)";
                } catch (RuntimeException e) {
                    ok = false;
                    why = " (" + e + ")";
                }
            }
            if (!ok) {
                seen.remove(key(r));
                plugin.getLogger().warning("Reward command failed for " + r.scope() + " " + r.kind() + " P" + r.position()
                        + ": " + r.command() + why);
            }
            String status = ok ? "DONE" : "FAILED";
            long now = plugin.clock().now().getEpochSecond();
            plugin.store().submit(c -> Rows.setRewardStatus(c, r, status, now));
        }
        if (queue.isEmpty()) {
            running = false;
        } else {
            Bukkit.getScheduler().runTaskLater(plugin, this::drain, 1L);
        }
    }
}
