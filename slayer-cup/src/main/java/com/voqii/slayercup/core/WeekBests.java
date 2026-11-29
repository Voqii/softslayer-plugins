package com.voqii.slayercup.core;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Bests of one cup: track id to (uuid to best), plus the active voids. Main-thread owned, not thread-safe.
 * <p>
 * A best is hidden from ranking when its player is voided on that track (or on all tracks, id 0), or when its
 * TimingSystem finish was deleted and {@code reconcile.honor-ts-deletions} is on ({@link #markDeleted}).
 */
public final class WeekBests {
    private final Map<Integer, Map<UUID, Best>> byTrack = new HashMap<>();
    private final Set<String> voids = new HashSet<>();
    private final Set<Integer> deletedFinishIds = new HashSet<>();

    public Optional<Best> get(int trackId, UUID uuid) {
        Map<UUID, Best> m = byTrack.get(trackId);
        return m == null ? Optional.empty() : Optional.ofNullable(m.get(uuid));
    }

    public Collection<Best> track(int trackId) {
        Map<UUID, Best> m = byTrack.get(trackId);
        return m == null ? Collections.emptyList() : Collections.unmodifiableCollection(m.values());
    }

    public Set<Integer> trackIds() {
        return Collections.unmodifiableSet(byTrack.keySet());
    }

    /** Unconditional insert/replace (loading and accepted improvements). */
    public void put(Best b) {
        byTrack.computeIfAbsent(b.trackId(), k -> new LinkedHashMap<>()).put(b.uuid(), b);
    }

    public int size() {
        int n = 0;
        for (Map<UUID, Best> m : byTrack.values()) {
            n += m.size();
        }
        return n;
    }

    private static String key(UUID uuid, int trackId) {
        return uuid + ":" + trackId;
    }

    /** Sets or lifts a void and re-flags the affected rows. {@code trackIdOrZero == 0} means all tracks. */
    public void setVoided(UUID uuid, int trackIdOrZero, boolean voided) {
        if (voided) {
            voids.add(key(uuid, trackIdOrZero));
        } else {
            voids.remove(key(uuid, trackIdOrZero));
        }
        for (Map<UUID, Best> m : byTrack.values()) {
            Best b = m.get(uuid);
            if (b != null && (trackIdOrZero == 0 || b.trackId() == trackIdOrZero)) {
                m.put(uuid, b.withVoided(hidden(b)));
            }
        }
    }

    /** True when the player is voided on this track or on all tracks. */
    public boolean isVoided(UUID uuid, int trackId) {
        return voids.contains(key(uuid, trackId)) || voids.contains(key(uuid, 0));
    }

    /** Hides a best whose TimingSystem finish was deleted. The finish id stays blocked for this cup. */
    public void markDeleted(int finishId) {
        deletedFinishIds.add(finishId);
        for (Map<UUID, Best> m : byTrack.values()) {
            for (Map.Entry<UUID, Best> e : m.entrySet()) {
                Best b = e.getValue();
                if (b.tsFinishId() != null && b.tsFinishId() == finishId) {
                    e.setValue(b.withVoided(true));
                }
            }
        }
    }

    public boolean isDeleted(Integer finishId) {
        return finishId != null && deletedFinishIds.contains(finishId);
    }

    private boolean hidden(Best b) {
        return isVoided(b.uuid(), b.trackId()) || isDeleted(b.tsFinishId());
    }

    /** Active voids as (uuid, trackIdOrZero) pairs, for display. */
    public Set<String> voidKeys() {
        return Collections.unmodifiableSet(voids);
    }

    /** Applies a guild rename to every best credited to {@code oldTag}. */
    public int renameGuild(String oldTag, GuildRef renamed) {
        int n = 0;
        for (Map<UUID, Best> m : byTrack.values()) {
            for (Map.Entry<UUID, Best> e : m.entrySet()) {
                GuildRef g = e.getValue().guild();
                if (g != null && g.tag().equals(oldTag)) {
                    e.setValue(e.getValue().withGuild(renamed));
                    n++;
                }
            }
        }
        return n;
    }
}
