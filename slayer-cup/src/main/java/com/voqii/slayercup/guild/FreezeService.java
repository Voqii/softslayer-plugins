package com.voqii.slayercup.guild;

import com.voqii.slayercup.CupState;
import com.voqii.slayercup.core.GuildAttribution;
import com.voqii.slayercup.store.CupStore;
import com.voqii.slayercup.store.Rows;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/** Takes the guild snapshot the first time the Cup clock passes the week's freezeAt ("transfer window" closes). */
public final class FreezeService {
    private final CupState state;
    private final CupStore store;
    private final Logger log;
    private GuildProvider provider;

    public FreezeService(CupState state, CupStore store, Logger log, GuildProvider provider) {
        this.state = state;
        this.store = store;
        this.log = log;
        this.provider = provider;
    }

    public void setProvider(GuildProvider p) {
        this.provider = p;
    }

    /** @return true when a snapshot was taken by this call */
    public boolean ensure(Instant now) {
        if (!state.hasWeek() || state.frozen || state.week.freezeAt() == null
                || now.getEpochSecond() < state.week.freezeAt()) {
            return false;
        }
        Map<UUID, GuildInfo> members = provider.available() ? provider.allMembers() : Map.of();
        Map<UUID, GuildAttribution.GuildInfoLike> snap = new HashMap<>();
        List<Rows.SnapshotRow> rows = new ArrayList<>();
        for (Map.Entry<UUID, GuildInfo> e : members.entrySet()) {
            GuildInfo g = e.getValue();
            snap.put(e.getKey(), g.like());
            rows.add(new Rows.SnapshotRow(e.getKey(), g.tag(), g.display(), g.joinDateMs(), g.verified()));
        }
        state.snapshot = Map.copyOf(snap);
        state.frozen = true;
        long frozenAt = now.getEpochSecond();
        state.week = state.week.withFrozenAt(frozenAt);
        long weekId = state.weekId();
        store.submit(c -> CupStore.tx(c, tx -> Rows.insertSnapshot(tx, weekId, rows, frozenAt)));
        long lateMin = (frozenAt - state.week.freezeAt()) / 60;
        if (lateMin >= 2) {
            log.info("Freeze snapshot taken late (" + lateMin + " min after freezeAt): " + rows.size() + " members");
        } else {
            log.info("Freeze snapshot taken: " + rows.size() + " members");
        }
        return true;
    }
}
