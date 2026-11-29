package com.voqii.slayercup.ui;

import com.voqii.slayercup.SlayerCup;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Decides dialog vs chat per player (§4.1). Overrides come from {@code /cup debug client}. */
public final class ClientCaps {
    public enum Override { AUTO, BEDROCK, OLD, JAVA }

    private final SlayerCup plugin;
    private final Map<UUID, Override> overrides = new ConcurrentHashMap<>();

    public ClientCaps(SlayerCup plugin) {
        this.plugin = plugin;
    }

    public void override(UUID uuid, Override o) {
        if (o == Override.AUTO) overrides.remove(uuid);
        else overrides.put(uuid, o);
    }

    public Override overrideOf(UUID uuid) {
        return overrides.getOrDefault(uuid, Override.AUTO);
    }

    /** Floodgate (Geyser) players have uuids with a zero most-significant half. */
    public boolean isBedrock(Player p) {
        Override o = overrideOf(p.getUniqueId());
        if (o == Override.BEDROCK) return true;
        if (o == Override.JAVA || o == Override.OLD) return false;
        return p.getUniqueId().getMostSignificantBits() == 0;
    }

    public boolean useDialog(Player p) {
        if (plugin.cfg().chatOnly) return false;
        Override o = overrideOf(p.getUniqueId());
        if (o == Override.BEDROCK || o == Override.OLD) return false;
        if (o == Override.JAVA) return true;
        if (p.getUniqueId().getMostSignificantBits() == 0) return false;
        int v = ViaLookup.protocol(p.getUniqueId(), plugin.getLogger());
        return v < 0 || v >= ViaLookup.dialogProtocol();
    }
}
