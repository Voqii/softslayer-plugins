package com.voqii.slayercup.store;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.voqii.slayercup.core.FeaturedTrack;
import com.voqii.slayercup.core.PointsTable;
import com.voqii.slayercup.core.ScoringRules;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The rules frozen into {@code cup_week.rules_json} at open: {@code points[]}, {@code finisher}, {@code topN},
 * {@code minTime} and {@code trackMin} (keyed by track command name, resolved against the week's tracks).
 */
public record RulesJson(int[] points, int finisher, int topN, long minTime, Map<String, Long> trackMin) {

    public String encode() {
        JsonObject o = new JsonObject();
        JsonArray a = new JsonArray();
        for (int p : points) a.add(p);
        o.add("points", a);
        o.addProperty("finisher", finisher);
        o.addProperty("topN", topN);
        o.addProperty("minTime", minTime);
        JsonObject tm = new JsonObject();
        trackMin.forEach(tm::addProperty);
        o.add("trackMin", tm);
        return o.toString();
    }

    public static RulesJson decode(String json) {
        JsonObject o = JsonParser.parseString(json).getAsJsonObject();
        JsonArray a = o.getAsJsonArray("points");
        int[] pts = new int[a.size()];
        for (int i = 0; i < pts.length; i++) pts[i] = a.get(i).getAsInt();
        Map<String, Long> tm = new LinkedHashMap<>();
        if (o.has("trackMin")) {
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("trackMin").entrySet()) {
                tm.put(e.getKey().toLowerCase(Locale.ROOT), e.getValue().getAsLong());
            }
        }
        return new RulesJson(pts, o.get("finisher").getAsInt(), o.get("topN").getAsInt(), o.get("minTime").getAsLong(), tm);
    }

    /** Scoring rules for a cup, with per-track floors resolved by command name. */
    public ScoringRules toRules(List<FeaturedTrack> tracks) {
        Map<Integer, Long> byId = new HashMap<>();
        for (FeaturedTrack t : tracks) {
            Long ms = trackMin.get(t.commandName().toLowerCase(Locale.ROOT));
            if (ms != null) byId.put(t.trackId(), ms);
        }
        return new ScoringRules(new PointsTable(points, finisher), topN, minTime, byId);
    }
}
