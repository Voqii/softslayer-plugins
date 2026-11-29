package com.voqii.slayercup.core;

import java.util.Objects;

/**
 * A guild as credited on a result: {@code tag} is the plain key (SimpleClans {@code Clan.getTag()}),
 * {@code display} the coloured tag text (legacy colour codes) shown to players.
 */
public record GuildRef(String tag, String display) {
    public GuildRef {
        Objects.requireNonNull(tag, "tag");
        if (display == null || display.isEmpty()) {
            display = tag;
        }
    }
}
