package com.voqii.slayercup.ui;

import com.voqii.slayercup.core.GuildRef;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * messages.yml with the shipped file as defaults. Every player-controlled value goes in through {@link #u}
 * (unparsed) or {@link #guild} (legacy colour codes only); tokens used inside click arguments are restricted to
 * safe characters and substituted literally.
 */
public final class Messages {
    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final LegacyComponentSerializer SECTION = LegacyComponentSerializer.builder().character('§').hexColors().build();
    private static final LegacyComponentSerializer AMP = LegacyComponentSerializer.builder().character('&').hexColors().build();

    private YamlConfiguration cfg = new YamlConfiguration();
    private Component prefix = Component.empty();

    public void load(File file, InputStream defaults) {
        YamlConfiguration y = file != null && file.exists() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
        if (defaults != null) {
            y.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(defaults, StandardCharsets.UTF_8)));
        }
        cfg = y;
        prefix = MM.deserialize(raw("prefix"));
    }

    public String raw(String key) {
        String s = cfg.getString(key);
        return s == null ? "<red>[missing message " + key + "]" : s;
    }

    /** Every leaf message key (for the warm-up). */
    public java.util.Set<String> keys() {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        for (String k : cfg.getKeys(true)) {
            if (cfg.isString(k)) out.add(k);
        }
        return out;
    }

    public List<String> list(String key) {
        return new ArrayList<>(cfg.getStringList(key));
    }

    public static TagResolver u(String key, Object value) {
        return Placeholder.unparsed(key, value == null ? "-" : String.valueOf(value));
    }

    public static TagResolver c(String key, Component value) {
        return Placeholder.component(key, value == null ? Component.empty() : value);
    }

    /** Letters, digits, '_', '-' and '.' only: safe inside a click command argument. */
    public static String safeToken(String s) {
        return s == null ? "" : s.replaceAll("[^A-Za-z0-9_.\\-]", "");
    }

    public Component get(String key, TagResolver... resolvers) {
        return render(raw(key), Map.of(), resolvers);
    }

    /** {@code literal} tokens are replaced in the raw template before parsing (values must be safe tokens). */
    public Component get(String key, Map<String, String> literal, TagResolver... resolvers) {
        return render(raw(key), literal, resolvers);
    }

    public Component render(String template, Map<String, String> literal, TagResolver... resolvers) {
        String t = template;
        for (Map.Entry<String, String> e : literal.entrySet()) {
            t = t.replace("<" + e.getKey() + ">", e.getValue());
        }
        TagResolver all = TagResolver.builder().resolvers(resolvers).resolver(Placeholder.component("prefix", prefix)).build();
        return MM.deserialize(t, all);
    }

    /** A guild's display (SimpleClans colour tag) as a component; legacy colours only, no MiniMessage. */
    public static Component guild(GuildRef g, boolean brackets) {
        if (g == null) {
            return Component.text("-");
        }
        String d = g.display() == null ? g.tag() : g.display();
        Component body = d.indexOf('§') >= 0 ? SECTION.deserialize(d) : AMP.deserialize(d);
        if (!brackets) {
            return body;
        }
        return Component.text().append(Component.text("[")).append(body).append(Component.text("]")).build();
    }

    public static String plain(Component c) {
        return PlainTextComponentSerializer.plainText().serialize(c);
    }

    /** Escapes MiniMessage tags in admin-controlled text that lands inside a template argument (hover text). */
    public static String escape(String s) {
        return MM.escapeTags(s == null ? "" : s).replace("'", "");
    }
}
