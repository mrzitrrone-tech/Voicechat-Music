/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.feature.lyrics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SyncedLyrics {
    private static final Pattern TIMESTAMP = Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]");
    private static final Pattern OFFSET_TAG = Pattern.compile("\\[offset:\\s*([+-]?\\d+)\\s*]", 2);
    private final List<Line> lines;

    private SyncedLyrics(List<Line> lines) {
        this.lines = lines;
    }

    public List<Line> lines() {
        return this.lines;
    }

    public int size() {
        return this.lines.size();
    }

    public int indexAt(long positionMs) {
        int low = 0;
        int high = this.lines.size() - 1;
        int found = -1;
        while (low <= high) {
            int mid = low + high >>> 1;
            if (this.lines.get(mid).timeMs() <= positionMs) {
                found = mid;
                low = mid + 1;
                continue;
            }
            high = mid - 1;
        }
        return found;
    }

    public static SyncedLyrics of(List<Line> lines) {
        if (lines == null || lines.isEmpty()) {
            return null;
        }
        ArrayList<Line> sorted = new ArrayList<Line>(lines);
        sorted.sort((a, b) -> Long.compare(a.timeMs(), b.timeMs()));
        return new SyncedLyrics(Collections.unmodifiableList(sorted));
    }

    public static SyncedLyrics parse(String lrc) {
        if (lrc == null || lrc.isBlank()) {
            return null;
        }
        long offset = SyncedLyrics.readOffset(lrc);
        ArrayList<Line> parsed = new ArrayList<Line>();
        for (String raw : lrc.split("\\r?\\n")) {
            Matcher matcher = TIMESTAMP.matcher(raw);
            int textStart = 0;
            ArrayList<Long> stamps = new ArrayList<Long>();
            while (matcher.find() && matcher.start() == textStart) {
                stamps.add(SyncedLyrics.toMillis(matcher));
                textStart = matcher.end();
            }
            if (stamps.isEmpty()) continue;
            String text = raw.substring(textStart).trim();
            Iterator iterator = stamps.iterator();
            while (iterator.hasNext()) {
                long stamp = (Long)iterator.next();
                parsed.add(new Line(Math.max(0L, stamp + offset), text));
            }
        }
        if (parsed.isEmpty()) {
            return null;
        }
        parsed.sort((a, b) -> Long.compare(a.timeMs(), b.timeMs()));
        return new SyncedLyrics(Collections.unmodifiableList(parsed));
    }

    private static long toMillis(Matcher matcher) {
        long minutes = Long.parseLong(matcher.group(1));
        long seconds = Long.parseLong(matcher.group(2));
        long fraction = 0L;
        String digits = matcher.group(3);
        if (digits != null) {
            long value = Long.parseLong(digits);
            fraction = switch (digits.length()) {
                case 1 -> value * 100L;
                case 2 -> value * 10L;
                default -> value;
            };
        }
        return (minutes * 60L + seconds) * 1000L + fraction;
    }

    private static long readOffset(String lrc) {
        Matcher matcher = OFFSET_TAG.matcher(lrc);
        if (!matcher.find()) {
            return 0L;
        }
        try {
            return -Long.parseLong(matcher.group(1));
        }
        catch (NumberFormatException e) {
            return 0L;
        }
    }

    public record Line(long timeMs, String text) {
        public boolean isBlank() {
            return this.text.isEmpty();
        }
    }
}

