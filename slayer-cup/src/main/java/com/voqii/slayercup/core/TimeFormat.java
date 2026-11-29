package com.voqii.slayercup.core;

import java.time.Duration;

/** Text formats. {@link #time} matches TimingSystem's {@code ApiUtilities.formatAsTime} exactly. */
public final class TimeFormat {
    private TimeFormat() {
    }

    public static String time(long ms) {
        long hours = ms / 3_600_000L;
        long minutes = (ms / 60_000L) % 60;
        long seconds = (ms / 1000L) % 60;
        String millis = String.format("%03d", ms % 1000);
        if (hours == 0 && minutes == 0) {
            return String.format("%02d", seconds) + "." + millis;
        } else if (hours == 0) {
            return String.format("%02d:%02d", minutes, seconds) + "." + millis;
        }
        return String.format("%d:%02d:%02d", hours, minutes, seconds) + "." + millis;
    }

    /** 210 -> "0.210", 75012 -> "75.012" (absolute value). */
    public static String delta(long ms) {
        long a = Math.abs(ms);
        return (a / 1000) + "." + String.format("%03d", a % 1000);
    }

    /** "3d 4h", "2h 5m", "4m", "<1m". */
    public static String duration(Duration d) {
        long s = Math.max(0, d.getSeconds());
        long days = s / 86_400;
        long hours = (s % 86_400) / 3600;
        long mins = (s % 3600) / 60;
        if (days > 0) {
            return days + "d " + hours + "h";
        }
        if (hours > 0) {
            return hours + "h " + mins + "m";
        }
        if (mins > 0) {
            return mins + "m";
        }
        return "<1m";
    }
}
