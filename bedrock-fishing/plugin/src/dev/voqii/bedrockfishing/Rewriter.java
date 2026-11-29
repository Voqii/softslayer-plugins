package dev.voqii.bedrockfishing;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.KeybindComponent;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.Style;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Turns CustomFishing's font-drawn minigame text into Bedrock glyph rows. Thread-safe (runs on Netty threads). */
final class Rewriter {
    private static final String NS = "customfishing";
    private static final Key DEFAULT = Key.key(NS, "default"), ICONS = Key.key(NS, "icons");
    private static final Map<String, String> KEYS = Map.of(
            "key.sneak", "Sneak", "key.jump", "Jump", "key.use", "Use", "key.attack", "Attack",
            "key.forward", "Forward", "key.back", "Back", "key.left", "Left", "key.right", "Right",
            "key.swapOffhand", "Swap Hands", "key.drop", "Drop");

    private final Table t;
    private final Map<Integer, Integer> offsets;

    Rewriter(Table t, Map<Integer, Integer> offsets) {
        this.t = t;
        this.offsets = offsets;
    }

    Table table() {
        return t;
    }

    int offsetCount() {
        return offsets.size();
    }

    private record Run(String text, Component other, Style style) {
        Key font() {
            return style.font();
        }
    }

    private static void flatten(Component c, Style parent, List<Run> out) {
        Style s = c.style().merge(parent, Style.Merge.Strategy.IF_ABSENT_ON_TARGET);
        if (c instanceof TextComponent tc) out.add(new Run(tc.content(), null, s));
        else out.add(new Run(null, c.children(List.of()), s));
        for (Component ch : c.children()) flatten(ch, s, out);
    }

    /** @return the Bedrock version, or null when the text has nothing of CustomFishing's in it. */
    Component rewrite(Component in) {
        List<Run> runs = new ArrayList<>();
        flatten(in, Style.empty(), runs);
        boolean ours = false, keybind = false;
        for (Run r : runs) {
            if (r.font() != null && r.font().namespace().equals(NS)) ours = true;
            if (r.other instanceof KeybindComponent) keybind = true;
        }
        if (!ours && !keybind) return null;
        Component bar = ours ? barRow(runs) : null;
        return bar != null ? bar : plain(runs);
    }

    /** A subtitle that draws a minigame bar -> one row of tiles. */
    private Component barRow(List<Run> runs) {
        int x = 0, barCp = -1, barX = 0;
        List<int[]> overlays = new ArrayList<>();  // {char, x}
        for (Run r : runs) {
            if (r.text == null || r.font() == null) continue;
            boolean def = r.font().equals(DEFAULT);
            if (!def && !r.font().namespace().equals(NS)) continue;
            for (int i = 0; i < r.text.length(); ) {
                int cp = r.text.codePointAt(i);
                i += Character.charCount(cp);
                Integer off = offsets.get(cp);
                if (off != null && !def) {
                    x += off;
                } else if (def) {
                    if (barCp < 0 && t.bars.containsKey(cp)) {
                        barCp = cp;
                        barX = x;
                    } else if (t.overlays.containsKey(cp)) {
                        overlays.add(new int[]{cp, x});
                    }
                    x += t.adv.getOrDefault(cp, 0);
                }
            }
        }
        if (barCp < 0) return null;
        int cols = t.bars.get(barCp), W = t.W, S = t.S;
        String barHex = Integer.toHexString(barCp);
        StringBuilder sb = new StringBuilder(cols);
        StringBuilder key = new StringBuilder();
        for (int col = 0; col < cols; col++) {
            key.setLength(0);
            key.append(barHex).append('|').append(col);
            String base = key.toString();
            String single = null;
            for (int[] o : overlays) {
                int off = Math.floorDiv(o[1] - barX + S / 2, S) - col * (W / S);  // snapped, in S steps
                if (off * S < W && off * S + t.overlays.get(o[0]) > 0) {
                    String piece = "|" + Integer.toHexString(o[0]) + ":" + off;
                    key.append(piece);
                    single = base + piece;  // last (top-most) overlay alone, if the combination is unknown
                }
            }
            Integer cp = t.tiles.get(key.toString());
            if (cp == null && single != null) cp = t.tiles.get(single);
            if (cp == null) cp = t.tiles.get(base);
            if (cp != null) sb.appendCodePoint(cp);
        }
        return Component.text(sb.toString(), NamedTextColor.WHITE);
    }

    /** Anything else (titles with progress icons, tips): icons -> glyphs, spacing dropped, keybinds spelled out. */
    private Component plain(List<Run> runs) {
        List<Component> parts = new ArrayList<>();
        for (Run r : runs) {
            Style s = r.style.font(null);
            if (r.text == null) {
                if (r.other instanceof KeybindComponent kb) {
                    String k = kb.keybind();
                    parts.add(Component.text(KEYS.getOrDefault(k, k.replace("key.", "")), s));
                } else {
                    parts.add(r.other.style(s));
                }
                continue;
            }
            if (r.text.isEmpty()) continue;
            Key f = r.font();
            if (f == null || !f.namespace().equals(NS)) {
                parts.add(Component.text(r.text, s));
            } else if (f.equals(ICONS)) {
                StringBuilder sb = new StringBuilder();
                r.text.codePoints().forEach(cp -> {
                    Integer g = t.icons.get(cp);
                    if (g != null) sb.appendCodePoint(g);
                });
                if (!sb.isEmpty()) parts.add(Component.text(sb.toString(), s.color(NamedTextColor.WHITE)));
            }
            // customfishing:default / offset_chars outside a bar: nothing Bedrock can draw, drop it
        }
        return Component.textOfChildren(parts.toArray(new Component[0]));
    }
}
