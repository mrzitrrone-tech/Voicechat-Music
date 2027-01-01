/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.util;

public class TimeUtils {
    public static String format(long millis) {
        if (millis < 0L || millis == Long.MAX_VALUE) {
            return "??:??";
        }
        long totalSeconds = millis / 1000L;
        long hours = totalSeconds / 3600L;
        long minutes = totalSeconds % 3600L / 60L;
        long seconds = totalSeconds % 60L;
        if (hours > 0L) {
            return String.format("%02d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format("%02d:%02d", minutes, seconds);
    }

    public static String formatProgress(long positionMillis, long durationMillis) {
        return TimeUtils.format(positionMillis) + " / " + TimeUtils.format(durationMillis);
    }

    public static String formatCompact(long millis) {
        if (millis < 0L || millis == Long.MAX_VALUE) {
            return "0:00";
        }
        long totalSeconds = millis / 1000L;
        long hours = totalSeconds / 3600L;
        long minutes = totalSeconds % 3600L / 60L;
        long seconds = totalSeconds % 60L;
        if (hours > 0L) {
            return String.format("%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format("%d:%02d", minutes, seconds);
    }

    public static String formatCompactProgress(long positionMillis, long durationMillis) {
        return TimeUtils.formatCompact(positionMillis) + " / " + TimeUtils.formatCompact(durationMillis);
    }

    public static Long parseTimecode(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        String[] parts = trimmed.split(":");
        if (parts.length < 1 || parts.length > 3) {
            return null;
        }
        try {
            long seconds;
            long minutes;
            if (parts.length == 1) {
                long totalSeconds = Long.parseLong(parts[0]);
                if (totalSeconds < 0L) {
                    return null;
                }
                return totalSeconds * 1000L;
            }
            long hours = 0L;
            if (parts.length == 3) {
                hours = Long.parseLong(parts[0]);
                minutes = Long.parseLong(parts[1]);
                seconds = Long.parseLong(parts[2]);
            } else {
                minutes = Long.parseLong(parts[0]);
                seconds = Long.parseLong(parts[1]);
            }
            if (hours < 0L || minutes < 0L || minutes > 59L || seconds < 0L || seconds > 59L) {
                return null;
            }
            return (hours * 3600L + minutes * 60L + seconds) * 1000L;
        }
        catch (NumberFormatException e) {
            return null;
        }
    }
}

