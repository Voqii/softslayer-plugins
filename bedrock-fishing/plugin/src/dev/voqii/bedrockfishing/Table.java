package dev.voqii.bedrockfishing;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.HashMap;
import java.util.Map;

/** table.json written by glyphs.py: which Bedrock glyph draws each bar column / overlay piece. */
final class Table {
    int W, S;                                                // tile width / overlay step, Java px
    final Map<Integer, Integer> bars = new HashMap<>();      // bar char -> columns
    final Map<Integer, Integer> overlays = new HashMap<>();  // overlay char -> width in Java px
    final Map<Integer, Integer> adv = new HashMap<>();       // customfishing:default char -> Java advance
    final Map<String, Integer> tiles = new HashMap<>();      // "bar|col|ov:offset..." (offset in S steps from the tile's left edge) (hex chars) -> codepoint
    final Map<Integer, Integer> icons = new HashMap<>();     // customfishing:icons char -> codepoint

    static Table parse(String json) {
        JsonObject o = JsonParser.parseString(json).getAsJsonObject();
        Table t = new Table();
        t.W = o.get("W").getAsInt();
        t.S = o.get("S").getAsInt();
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("bars").entrySet())
            t.bars.put(Integer.parseInt(e.getKey(), 16), e.getValue().getAsJsonObject().get("cols").getAsInt());
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("overlays").entrySet())
            t.overlays.put(Integer.parseInt(e.getKey(), 16), e.getValue().getAsInt());
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("adv").entrySet())
            t.adv.put(Integer.parseInt(e.getKey(), 16), e.getValue().getAsInt());
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("tiles").entrySet())
            t.tiles.put(e.getKey(), e.getValue().getAsInt());
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("icons").entrySet())
            t.icons.put(Integer.parseInt(e.getKey(), 16), e.getValue().getAsInt());
        return t;
    }

    int tileCount() {
        return tiles.size();
    }
}
