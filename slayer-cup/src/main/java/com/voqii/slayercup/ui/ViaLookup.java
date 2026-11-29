package com.voqii.slayercup.ui;

import org.bukkit.Bukkit;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/** Reads client protocol versions from ViaVersion by reflection (no compile dependency). Same as SlayerGuilds' MenuRouter. */
public final class ViaLookup {
    private static boolean lookedUp;
    private static Object viaApi;
    private static Method getPlayerVersion;
    private static int dialogProtocol = 771; // 1.21.6

    private ViaLookup() {
    }

    /** -1 = unknown or no ViaVersion (assume the server's own version). */
    public static int protocol(UUID uuid, Logger log) {
        lookUp(log);
        if (viaApi == null) {
            return -1;
        }
        try {
            return (int) getPlayerVersion.invoke(viaApi, uuid);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return -1;
        }
    }

    public static int dialogProtocol() {
        return dialogProtocol;
    }

    public static boolean present() {
        return viaApi != null;
    }

    private static synchronized void lookUp(Logger log) {
        if (lookedUp) {
            return;
        }
        lookedUp = true;
        if (Bukkit.getPluginManager().getPlugin("ViaVersion") == null) {
            return;
        }
        try {
            Class<?> via = Class.forName("com.viaversion.viaversion.api.Via");
            viaApi = via.getMethod("getAPI").invoke(null);
            getPlayerVersion = viaApi.getClass().getMethod("getPlayerVersion", UUID.class);
            try {
                Class<?> pv = Class.forName("com.viaversion.viaversion.api.protocol.version.ProtocolVersion");
                Object v1216 = pv.getField("v1_21_6").get(null);
                dialogProtocol = (int) pv.getMethod("getVersion").invoke(v1216);
            } catch (ReflectiveOperationException ignored) {
                // keep the fallback number
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            viaApi = null;
            log.warning("Couldn't read client versions from ViaVersion; everyone gets dialog menus.");
        }
    }
}
