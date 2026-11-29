package com.voqii.slayercup.ts;

import com.voqii.slayercup.SlayerCup;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.util.ConcurrentModificationException;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/**
 * When to run the startup backfill (§2.10). TimingSystem loads finishes asynchronously after it enables and only
 * logs when it's done, so a log handler on its logger watches for "Finish loading finishes". A fallback timer runs
 * the pass anyway, a late plugin load runs it at once, and a second idempotent reconcile pass follows later.
 */
public final class BackfillScheduler {
    private static final String LOADED = "Finish loading finishes";
    private static final int MAX_TRIES = 6;

    private final SlayerCup plugin;
    private Handler handler;
    private Logger tsLogger;
    private volatile boolean triggered;

    public BackfillScheduler(SlayerCup plugin) {
        this.plugin = plugin;
    }

    public void start() {
        int wait = plugin.cfg().startupWaitSeconds;
        if (Bukkit.getCurrentTick() > 1200) {
            Bukkit.getScheduler().runTask(plugin, () -> trigger("startup"));
        } else {
            Plugin ts = Bukkit.getPluginManager().getPlugin("TimingSystem");
            if (ts != null) {
                tsLogger = ts.getLogger();
                handler = new Handler() {
                    @Override
                    public void publish(LogRecord record) {
                        if (record != null && record.getMessage() != null && record.getMessage().contains(LOADED)) {
                            Bukkit.getScheduler().runTask(plugin, () -> trigger("startup"));
                        }
                    }

                    @Override
                    public void flush() {
                    }

                    @Override
                    public void close() {
                    }
                };
                tsLogger.addHandler(handler);
            }
            // fallback: counted from the first server tick
            Bukkit.getScheduler().runTaskLater(plugin, () -> trigger("startup"), Math.max(1, wait * 20L));
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> run("reconcile", 1, true),
                Math.max(1, plugin.cfg().reconcileAfterSeconds * 20L));
    }

    private void trigger(String cause) {
        if (triggered) return;
        triggered = true;
        removeHandler();
        run(cause, 1, false);
    }

    private void run(String cause, int attempt, boolean honorDeletions) {
        if (!plugin.isEnabled()) return;
        try {
            plugin.weeks().selfHealTracks();
            plugin.service().backfill(cause, true, honorDeletions);
        } catch (ConcurrentModificationException e) {
            if (attempt >= MAX_TRIES) {
                plugin.getLogger().warning("Backfill(" + cause + ") gave up: TimingSystem was still loading after "
                        + MAX_TRIES + " tries. Run /cup recompute later.");
                return;
            }
            Bukkit.getScheduler().runTaskLater(plugin, () -> run(cause, attempt + 1, honorDeletions), 100L);
        }
    }

    public void removeHandler() {
        if (handler != null && tsLogger != null) {
            tsLogger.removeHandler(handler);
            handler = null;
        }
    }
}
