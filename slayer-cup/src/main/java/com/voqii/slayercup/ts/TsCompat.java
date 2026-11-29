package com.voqii.slayercup.ts;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Checks, by reflection, every TimingSystem class and member SlayerCup uses. Run first in onEnable: on a mismatch
 * the plugin disables itself with one clear log line instead of failing later with a linkage error.
 */
public final class TsCompat {
    private TsCompat() {
    }

    private static final String P = "me.makkuusen.timing.system.";

    /** @return the missing members, empty when everything is present */
    public static List<String> verify(ClassLoader cl) {
        List<String> missing = new ArrayList<>();
        Class<?> api = cls(cl, P + "api.TimingSystemAPI", missing);
        Class<?> ev = cls(cl, P + "api.events.TimeTrialFinishEvent", missing);
        Class<?> tt = cls(cl, P + "timetrial.TimeTrial", missing);
        Class<?> fin = cls(cl, P + "timetrial.TimeTrialFinish", missing);
        Class<?> tts = cls(cl, P + "track.TimeTrials", missing);
        Class<?> track = cls(cl, P + "track.Track", missing);
        Class<?> tp = cls(cl, P + "tplayer.TPlayer", missing);
        if (api != null) {
            m(api, "getTrack", missing, String.class);
            m(api, "getTrackById", missing, int.class);
            m(api, "getTracks", missing);
            m(api, "getTPlayer", missing, UUID.class);
        }
        if (ev != null) {
            m(ev, "getPlayer", missing);
            m(ev, "getTimeTrial", missing);
            m(ev, "getTimeTrialFinish", missing);
            m(ev, "getHandlerList", missing);
        }
        if (tt != null) {
            m(tt, "getTrack", missing);
        }
        if (fin != null) {
            m(fin, "getId", missing);
            m(fin, "getDate", missing);
            m(fin, "getTime", missing);
            m(fin, "getTrack", missing);
            m(fin, "getPlayer", missing);
        }
        if (tts != null) {
            m(tts, "getTimeTrialFinishes", missing);
        }
        if (track != null) {
            m(track, "getId", missing);
            m(track, "getCommandName", missing);
            m(track, "getDisplayName", missing);
            m(track, "isOpen", missing);
            m(track, "isTimeTrial", missing);
            m(track, "getTimeTrials", missing);
        }
        if (tp != null) {
            m(tp, "getUniqueId", missing);
            m(tp, "getName", missing);
        }
        return missing;
    }

    private static Class<?> cls(ClassLoader cl, String name, List<String> missing) {
        try {
            return Class.forName(name, false, cl);
        } catch (ClassNotFoundException | LinkageError e) {
            missing.add(name);
            return null;
        }
    }

    private static void m(Class<?> c, String name, List<String> missing, Class<?>... args) {
        try {
            c.getMethod(name, args);
        } catch (NoSuchMethodException | LinkageError e) {
            missing.add(c.getSimpleName() + "." + name);
        }
    }
}
