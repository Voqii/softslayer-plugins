package com.voqii.slayercup.guild;

import net.sacredlabyrinth.phaed.simpleclans.Clan;
import net.sacredlabyrinth.phaed.simpleclans.ClanPlayer;
import net.sacredlabyrinth.phaed.simpleclans.SimpleClans;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** The only class (with {@link GuildListener}) importing SimpleClans. Loaded by name after a presence check. */
public final class SimpleClansProvider implements GuildProvider {

    @Override
    public boolean available() {
        return SimpleClans.getInstance() != null && SimpleClans.getInstance().getClanManager() != null;
    }

    private static GuildInfo info(ClanPlayer cp) {
        Clan c = cp.getClan();
        if (c == null) {
            return null;
        }
        String display = c.getColorTag();
        return new GuildInfo(c.getTag(), display == null || display.isEmpty() ? c.getTag() : display, c.isVerified(),
                cp.getJoinDate());
    }

    @Override
    public GuildInfo current(UUID uuid) {
        ClanPlayer cp = SimpleClans.getInstance().getClanManager().getClanPlayer(uuid);
        return cp == null ? null : info(cp);
    }

    @Override
    public Map<UUID, GuildInfo> allMembers() {
        Map<UUID, GuildInfo> out = new HashMap<>();
        for (ClanPlayer cp : SimpleClans.getInstance().getClanManager().getAllClanPlayers()) {
            GuildInfo g = info(cp);
            if (g != null && cp.getUniqueId() != null) {
                out.put(cp.getUniqueId(), g);
            }
        }
        return out;
    }
}
