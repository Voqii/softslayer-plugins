package com.voqii.slayercup;

import com.voqii.slayercup.core.FeaturedTrack;
import com.voqii.slayercup.core.GuildAttribution;
import com.voqii.slayercup.core.GuildRef;
import com.voqii.slayercup.core.ScoringEngine;
import com.voqii.slayercup.core.SeasonTable;
import com.voqii.slayercup.core.Standings;
import com.voqii.slayercup.core.TrackBoard;
import com.voqii.slayercup.core.TrackEntry;
import com.voqii.slayercup.core.WeekBests;
import com.voqii.slayercup.core.WeekWindow;
import com.voqii.slayercup.store.Rows;
import com.voqii.slayercup.store.WeekRow;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Main-thread-owned cup state. The {@code volatile} fields hold immutable snapshots that any thread (PlaceholderAPI)
 * may read; everything else is touched on the main thread only.
 */
public final class CupState {

    /** Season standings so far: closed cups of the season plus the open cup's provisional tables. */
    public record SeasonView(int season, int weekInSeason, int weeks, List<SeasonTable.SeasonRow> drivers,
                             List<SeasonTable.SeasonRow> guilds, Map<String, SeasonTable.SeasonRow> driverIndex,
                             Map<String, SeasonTable.SeasonRow> guildIndex) {
        public static SeasonView empty(int season, int weekInSeason) {
            return new SeasonView(season, weekInSeason, 0, List.of(), List.of(), Map.of(), Map.of());
        }
    }

    /** O(1) per-viewer lookups for placeholders. */
    public record Index(List<Map<UUID, TrackEntry>> byTrack) {
        public static Index of(Standings s) {
            List<Map<UUID, TrackEntry>> l = new ArrayList<>();
            for (TrackBoard b : s.tracks()) {
                Map<UUID, TrackEntry> m = new HashMap<>();
                for (TrackEntry e : b.entries()) m.put(e.uuid(), e);
                l.add(Map.copyOf(m));
            }
            return new Index(List.copyOf(l));
        }
    }

    // ---- the open (or closing) cup
    public volatile WeekRow week;
    public boolean closing;
    public volatile List<FeaturedTrack> tracks = List.of();
    public volatile Set<Integer> featured = Set.of();
    public WeekBests bests = new WeekBests();
    public ScoringEngine engine;
    public Map<UUID, GuildAttribution.GuildInfoLike> snapshot = Map.of();
    public volatile boolean frozen;
    public final Set<Integer> rejectedFinishIds = new HashSet<>();
    public Set<Integer> previousTrackIds = Set.of();
    public final Set<String> remindersSent = new HashSet<>();

    // ---- snapshots (any thread)
    public volatile Standings standings = Standings.empty(0);
    public volatile Index index = new Index(List.of());
    public volatile SeasonView season = SeasonView.empty(1, 1);
    public volatile Map<UUID, GuildRef> guildOfRecord = Map.of();

    // ---- season inputs
    public List<SeasonTable.WeekResult> seasonClosedWeeks = new ArrayList<>();

    // ---- players and notices
    public final Map<UUID, Rows.PlayerRow> players = new HashMap<>();
    public final Set<UUID> pendingNotices = new HashSet<>();
    public final Map<String, String> meta = new HashMap<>();

    public boolean hasWeek() {
        return week != null;
    }

    public long weekId() {
        return week == null ? 0 : week.weekId();
    }

    public WeekWindow window() {
        return new WeekWindow(week.calendarIndex(), week.attempt(), Instant.ofEpochSecond(week.startsAt()),
                week.freezeAt() == null ? null : Instant.ofEpochSecond(week.freezeAt()),
                Instant.ofEpochSecond(week.endsAt()), week.label());
    }

    public FeaturedTrack track(int trackId) {
        for (FeaturedTrack t : tracks) {
            if (t.trackId() == trackId) return t;
        }
        return null;
    }

    public boolean isFeatured(int trackId) {
        return featured.contains(trackId);
    }

    public void setTracks(List<FeaturedTrack> t) {
        tracks = List.copyOf(t);
        Set<Integer> ids = new HashSet<>();
        for (FeaturedTrack f : t) ids.add(f.trackId());
        featured = Set.copyOf(ids);
    }

    public String nameOf(UUID uuid) {
        Rows.PlayerRow p = players.get(uuid);
        return p == null ? null : p.name();
    }

    public UUID uuidByName(String name) {
        for (Rows.PlayerRow p : players.values()) {
            if (p.name().equalsIgnoreCase(name)) return p.uuid();
        }
        for (var d : standings.drivers()) {
            if (d.name() != null && d.name().equalsIgnoreCase(name)) return d.uuid();
        }
        return null;
    }
}
