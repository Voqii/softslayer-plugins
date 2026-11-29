package com.voqii.slayercup.hooks;

import com.voqii.slayercup.CupState;
import com.voqii.slayercup.SlayerCup;
import com.voqii.slayercup.core.DriverStanding;
import com.voqii.slayercup.core.FeaturedTrack;
import com.voqii.slayercup.core.GuildRef;
import com.voqii.slayercup.core.GuildStanding;
import com.voqii.slayercup.core.SeasonTable;
import com.voqii.slayercup.core.Standings;
import com.voqii.slayercup.core.TimeFormat;
import com.voqii.slayercup.core.TrackBoard;
import com.voqii.slayercup.core.TrackEntry;
import com.voqii.slayercup.store.WeekRow;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * {@code %slayercup_*%}. Reads only the immutable volatile snapshots in {@link CupState}: no database,
 * TimingSystem or SimpleClans access, so it is safe from any thread (ajLeaderboards calls it async).
 */
public final class CupExpansion extends PlaceholderExpansion {
    private final SlayerCup plugin;

    CupExpansion(SlayerCup plugin) {
        this.plugin = plugin;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "slayercup";
    }

    @Override
    public @NotNull String getAuthor() {
        return "Voqii";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String getRequiredPlugin() {
        return "SlayerCup";
    }

    @Override
    public String onRequest(OfflinePlayer player, @NotNull String params) {
        CupState s = plugin.state();
        Standings st = s.standings;
        CupState.SeasonView sv = s.season;
        WeekRow w = s.week;
        UUID u = player == null ? null : player.getUniqueId();
        String p = params.toLowerCase(java.util.Locale.ROOT);
        switch (p) {
            case "points", "week_points" -> {
                DriverStanding d = u == null ? null : st.driverIndex().get(u);
                return d == null ? "0" : Integer.toString(d.points());
            }
            case "rank", "week_rank" -> {
                DriverStanding d = u == null ? null : st.driverIndex().get(u);
                return d == null ? "-" : Integer.toString(d.position());
            }
            case "season_points" -> {
                SeasonTable.SeasonRow r = u == null ? null : sv.driverIndex().get(u.toString());
                return r == null ? "0" : Integer.toString(r.points());
            }
            case "season_rank" -> {
                SeasonTable.SeasonRow r = u == null ? null : sv.driverIndex().get(u.toString());
                return r == null ? "-" : Integer.toString(r.position());
            }
            case "guild_tag" -> {
                GuildRef g = u == null ? null : s.guildOfRecord.get(u);
                return g == null ? "-" : g.tag();
            }
            case "guild_points", "guild_rank", "guild_season_points" -> {
                GuildRef g = u == null ? null : s.guildOfRecord.get(u);
                if (p.equals("guild_season_points")) {
                    SeasonTable.SeasonRow r = g == null ? null : sv.guildIndex().get(g.tag());
                    return r == null ? "0" : Integer.toString(r.points());
                }
                GuildStanding gs = g == null ? null : st.guildIndex().get(g.tag());
                if (p.equals("guild_points")) return gs == null ? "0" : Integer.toString(gs.points());
                return gs == null ? "-" : Integer.toString(gs.position());
            }
            case "closes_in" -> {
                if (w == null) return "-";
                return TimeFormat.duration(Duration.between(plugin.clock().now(), Instant.ofEpochSecond(w.endsAt())));
            }
            case "week_label" -> {
                return w == null ? "-" : w.label();
            }
            case "season" -> {
                return w == null ? "0" : Integer.toString(w.season());
            }
            case "week_in_season" -> {
                return w == null ? "0" : Integer.toString(w.weekInSeason());
            }
            case "frozen" -> {
                return Boolean.toString(s.frozen);
            }
            default -> {
                return indexed(p, u, s, st, sv);
            }
        }
    }

    private static int num(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** track_N_*, top_driver_N_*, top_guild_N_*, season_top_driver_N_*. */
    private static String indexed(String p, UUID u, CupState s, Standings st, CupState.SeasonView sv) {
        String[] parts = p.split("_");
        if (p.startsWith("track_") && parts.length >= 3) {
            int n = num(parts[1]);
            String field = p.substring(("track_" + parts[1] + "_").length());
            List<FeaturedTrack> tracks = s.tracks;
            if (n < 1 || n > 5) return null;
            if (n > tracks.size()) return field.equals("my_pos") ? "-" : field.equals("name") || field.equals("leader") || field.endsWith("time") ? "-" : null;
            FeaturedTrack t = tracks.get(n - 1);
            TrackBoard b = st.board(t.trackId());
            TrackEntry lead = b == null || b.entries().isEmpty() ? null : b.entries().get(0);
            Map<UUID, TrackEntry> idx = n - 1 < s.index.byTrack().size() ? s.index.byTrack().get(n - 1) : Map.of();
            TrackEntry mine = u == null ? null : idx.get(u);
            return switch (field) {
                case "name" -> t.displayName();
                case "leader" -> lead == null ? "-" : lead.name();
                case "time" -> lead == null ? "-" : TimeFormat.time(lead.timeMs());
                case "my_time" -> mine == null ? "-" : TimeFormat.time(mine.timeMs());
                case "my_pos" -> mine == null ? "-" : Integer.toString(mine.position());
                default -> null;
            };
        }
        if (p.startsWith("top_driver_") && parts.length == 4) {
            int n = num(parts[2]);
            if (n < 1 || n > 10) return null;
            DriverStanding d = n <= st.drivers().size() ? st.drivers().get(n - 1) : null;
            return switch (parts[3]) {
                case "name" -> d == null ? "-" : d.name();
                case "points" -> d == null ? "0" : Integer.toString(d.points());
                default -> null;
            };
        }
        if (p.startsWith("top_guild_") && parts.length == 4) {
            int n = num(parts[2]);
            if (n < 1 || n > 10) return null;
            GuildStanding g = n <= st.guilds().size() ? st.guilds().get(n - 1) : null;
            return switch (parts[3]) {
                case "tag" -> g == null ? "-" : g.guild().tag();
                case "points" -> g == null ? "0" : Integer.toString(g.points());
                default -> null;
            };
        }
        if (p.startsWith("season_top_driver_") && parts.length == 5) {
            int n = num(parts[3]);
            if (n < 1 || n > 10) return null;
            SeasonTable.SeasonRow r = n <= sv.drivers().size() ? sv.drivers().get(n - 1) : null;
            return switch (parts[4]) {
                case "name" -> r == null ? "-" : r.name();
                case "points" -> r == null ? "0" : Integer.toString(r.points());
                default -> null;
            };
        }
        return null;
    }
}
