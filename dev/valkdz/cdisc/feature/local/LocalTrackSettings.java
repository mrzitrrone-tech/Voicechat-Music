/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.feature.local;

import dev.valkdz.cdisc.feature.lyrics.SyncedLyrics;
import dev.valkdz.cdisc.util.Json;
import java.io.IOException;
import java.lang.invoke.CallSite;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class LocalTrackSettings {
    public static final String EXTENSION = ".jsonc";
    public static final int MAX_VOLUME = 100;
    private static final long UNTIMED_GAP_MS = 4000L;
    private static final Pattern TIME = Pattern.compile("(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?");
    private static final Pattern TIMED_LINE = Pattern.compile("^\\s*\\[(\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?)]\\s?(.*)$", 32);
    public static final LocalTrackSettings EMPTY = new LocalTrackSettings(null, null, List.of(), Meta.NONE, true, true, List.of());
    private final String name;
    private final Integer volume;
    private final List<String> permissions;
    private final Meta meta;
    private final boolean lyricsEnabled;
    private final boolean syncWithTime;
    private final List<Line> lines;
    private volatile Timeline timeline;

    public LocalTrackSettings(String name, Integer volume, List<String> permissions, Meta meta, boolean lyricsEnabled, boolean syncWithTime, List<Line> lines) {
        this.name = LocalTrackSettings.blankToNull(name);
        this.volume = volume == null ? null : Integer.valueOf(Math.max(0, Math.min(100, volume)));
        this.permissions = List.copyOf(permissions);
        this.meta = meta == null ? Meta.NONE : meta;
        this.lyricsEnabled = lyricsEnabled;
        this.syncWithTime = syncWithTime;
        this.lines = List.copyOf(lines);
    }

    public String name() {
        return this.name;
    }

    public Integer volume() {
        return this.volume;
    }

    public List<String> permissions() {
        return this.permissions;
    }

    public Meta meta() {
        return this.meta;
    }

    public boolean lyricsEnabled() {
        return this.lyricsEnabled;
    }

    public boolean syncWithTime() {
        return this.syncWithTime;
    }

    public List<Line> lines() {
        return this.lines;
    }

    public LocalTrackSettings withName(String value) {
        return new LocalTrackSettings(value, this.volume, this.permissions, this.meta, this.lyricsEnabled, this.syncWithTime, this.lines);
    }

    public LocalTrackSettings withVolume(Integer value) {
        return new LocalTrackSettings(this.name, value, this.permissions, this.meta, this.lyricsEnabled, this.syncWithTime, this.lines);
    }

    public LocalTrackSettings withPermissions(List<String> value) {
        return new LocalTrackSettings(this.name, this.volume, value, this.meta, this.lyricsEnabled, this.syncWithTime, this.lines);
    }

    public LocalTrackSettings withMeta(Meta value) {
        return new LocalTrackSettings(this.name, this.volume, this.permissions, value, this.lyricsEnabled, this.syncWithTime, this.lines);
    }

    public LocalTrackSettings withLyricsEnabled(boolean value) {
        return new LocalTrackSettings(this.name, this.volume, this.permissions, this.meta, value, this.syncWithTime, this.lines);
    }

    public LocalTrackSettings withSyncWithTime(boolean value) {
        return new LocalTrackSettings(this.name, this.volume, this.permissions, this.meta, this.lyricsEnabled, value, this.lines);
    }

    public LocalTrackSettings withLines(List<Line> value) {
        return new LocalTrackSettings(this.name, this.volume, this.permissions, this.meta, this.lyricsEnabled, this.syncWithTime, value);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    public SyncedLyrics lyrics(long durationMs) {
        if (!this.lyricsEnabled || this.lines.isEmpty()) {
            return null;
        }
        Timeline built = this.timeline;
        if (built != null && built.durationMs() == durationMs) {
            return built.lyrics();
        }
        SyncedLyrics lyrics = SyncedLyrics.of(this.place(durationMs));
        this.timeline = new Timeline(durationMs, lyrics);
        return lyrics;
    }

    private List<SyncedLyrics.Line> place(long durationMs) {
        boolean known = durationMs > 0L && durationMs != Long.MAX_VALUE;
        int count = this.lines.size();
        ArrayList<SyncedLyrics.Line> placed = new ArrayList<SyncedLyrics.Line>(count);
        if (!this.syncWithTime) {
            long step = known ? durationMs / (long)count : 4000L;
            for (int i = 0; i < count; ++i) {
                placed.add(new SyncedLyrics.Line((long)i * step, this.lines.get(i).text()));
            }
            return placed;
        }
        int i = 0;
        long previous = -1L;
        while (i < count) {
            long to;
            int end;
            Line line = this.lines.get(i);
            if (line.timed()) {
                previous = line.timeMs();
                placed.add(new SyncedLyrics.Line(previous, line.text()));
                ++i;
                continue;
            }
            for (end = i; end < count && !this.lines.get(end).timed(); ++end) {
            }
            int gap = end - i;
            long from = Math.max(0L, previous);
            long l = end < count ? this.lines.get(end).timeMs() : (to = known ? durationMs : from + 4000L * (long)(gap + 1));
            if (to < from) {
                to = from;
            }
            for (int k = 0; k < gap; ++k) {
                long at = previous < 0L ? to * (long)k / (long)gap : from + (to - from) * (long)(k + 1) / (long)(gap + 1);
                placed.add(new SyncedLyrics.Line(at, this.lines.get(i + k).text()));
            }
            i = end;
        }
        return placed;
    }

    public static Line parseTyped(String typed) {
        String raw = typed == null ? "" : typed.strip();
        Matcher matcher = TIMED_LINE.matcher(raw);
        if (matcher.matches()) {
            return new Line(LocalTrackSettings.parseTime(matcher.group(1)), matcher.group(2).strip());
        }
        return raw.isEmpty() ? null : new Line(null, raw);
    }

    public static Long parseTime(String raw) {
        if (raw == null) {
            return null;
        }
        Matcher matcher = TIME.matcher(raw.trim());
        if (!matcher.matches()) {
            return null;
        }
        long minutes = Long.parseLong(matcher.group(1));
        long seconds = Long.parseLong(matcher.group(2));
        String digits = matcher.group(3);
        long fraction = 0L;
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

    public static String formatTime(long ms) {
        long seconds = ms / 1000L;
        long centis = ms % 1000L / 10L;
        String base = String.format(Locale.ROOT, "%02d:%02d", seconds / 60L, seconds % 60L);
        return centis == 0L ? base : base + String.format(Locale.ROOT, ".%02d", centis);
    }

    public static LocalTrackSettings parse(String text) throws IOException {
        ArrayList<Line> lines;
        boolean sync;
        boolean enabled;
        Meta meta;
        ArrayList<String> permissions;
        Integer volume;
        String name;
        block8: {
            Json raw;
            block7: {
                Json root = Json.parseLenient(text == null || text.isBlank() ? "{}" : text);
                if (root == null || !root.isObject()) {
                    throw new IOException("the file is not a JSON object");
                }
                name = root.path("name").isTextual() ? root.get("name").asText() : null;
                volume = root.path("default-volume").isNumber() ? Integer.valueOf(root.get("default-volume").asInt()) : null;
                permissions = new ArrayList<String>();
                Json perms = root.path("permissions");
                if (perms.isArray()) {
                    for (Json one : perms) {
                        LocalTrackSettings.addPermissions(permissions, one.asText());
                    }
                } else if (perms.isValueNode() && !perms.isNull()) {
                    LocalTrackSettings.addPermissions(permissions, perms.asText());
                }
                Json rawMeta = root.path("metadata");
                meta = new Meta(LocalTrackSettings.textOf(rawMeta, "title"), LocalTrackSettings.textOf(rawMeta, "author"), LocalTrackSettings.textOf(rawMeta, "text"), rawMeta.path("one-line").asBoolean(false));
                Json lyrics = root.path("lyrics");
                enabled = lyrics.path("enabled").asBoolean(true);
                sync = lyrics.path("sync-with-time").asBoolean(true);
                lines = new ArrayList<Line>();
                raw = lyrics.path("lines");
                if (!raw.isObject()) break block7;
                Iterator<Map.Entry<String, Json>> fields = raw.fields();
                while (fields.hasNext()) {
                    Map.Entry<String, Json> field = fields.next();
                    Long at = LocalTrackSettings.parseTime(field.getKey());
                    String line = field.getValue().asText("").strip();
                    lines.add(new Line(at, line));
                }
                break block8;
            }
            if (!raw.isArray()) break block8;
            for (Json one : raw) {
                Line line = LocalTrackSettings.parseTyped(one.asText(""));
                if (line == null) continue;
                lines.add(line);
            }
        }
        return new LocalTrackSettings(name, volume, permissions, meta, enabled, sync, lines);
    }

    private static String textOf(Json node, String field) {
        Json value = node.path(field);
        return value.isValueNode() && !value.isNull() ? value.asText() : null;
    }

    public static List<String> splitPermissions(String typed) {
        ArrayList<String> out = new ArrayList<String>();
        LocalTrackSettings.addPermissions(out, typed);
        return out;
    }

    private static void addPermissions(List<String> into, String raw) {
        if (raw == null) {
            return;
        }
        for (String part : raw.split("[,;\\s]+")) {
            String clean = part.strip();
            if (clean.isEmpty() || into.contains(clean)) continue;
            into.add(clean);
        }
    }

    public String write() {
        StringBuilder out = new StringBuilder("{\n");
        ArrayList<Object> fields = new ArrayList<Object>();
        if (this.name != null) {
            fields.add("    \"name\": " + LocalTrackSettings.quote(this.name));
        }
        if (this.volume != null) {
            fields.add("    \"default-volume\": " + this.volume);
        }
        if (this.permissions.size() == 1) {
            fields.add("    \"permissions\": " + LocalTrackSettings.quote(this.permissions.get(0)));
        } else if (!this.permissions.isEmpty()) {
            List<String> quoted = this.permissions.stream().map(LocalTrackSettings::quote).toList();
            fields.add("    \"permissions\": [" + String.join((CharSequence)", ", quoted) + "]");
        }
        if (!this.meta.isEmpty()) {
            fields.add(this.metaBlock());
        }
        fields.add(this.lyricsBlock());
        out.append(String.join((CharSequence)",\n", fields)).append("\n}\n");
        return out.toString();
    }

    private String metaBlock() {
        ArrayList<CallSite> entries = new ArrayList<CallSite>();
        entries.add((CallSite)((Object)("        \"one-line\": " + this.meta.oneLine())));
        if (this.meta.title() != null) {
            entries.add((CallSite)((Object)("        \"title\": " + LocalTrackSettings.quote(this.meta.title()))));
        }
        if (this.meta.author() != null) {
            entries.add((CallSite)((Object)("        \"author\": " + LocalTrackSettings.quote(this.meta.author()))));
        }
        if (this.meta.text() != null) {
            entries.add((CallSite)((Object)("        \"text\": " + LocalTrackSettings.quote(this.meta.text()))));
        }
        return "    \"metadata\": {\n" + String.join((CharSequence)",\n", entries) + "\n    }";
    }

    private String lyricsBlock() {
        StringBuilder block = new StringBuilder("    \"lyrics\": {\n");
        block.append("        \"enabled\": ").append(this.lyricsEnabled).append(",\n");
        block.append("        \"sync-with-time\": ").append(this.syncWithTime).append(",\n");
        if (this.lines.isEmpty()) {
            return block.append("        \"lines\": {}\n    }").toString();
        }
        ArrayList<CallSite> entries = new ArrayList<CallSite>();
        if (this.keyedByTime()) {
            for (Line line : this.lines) {
                entries.add((CallSite)((Object)("            " + LocalTrackSettings.quote(LocalTrackSettings.formatTime(line.timeMs())) + ": " + LocalTrackSettings.quote(line.text()))));
            }
            block.append("        \"lines\": {\n").append(String.join((CharSequence)",\n", entries)).append("\n        }\n");
        } else {
            for (Line line : this.lines) {
                entries.add((CallSite)((Object)("            " + LocalTrackSettings.quote(line.asTyped()))));
            }
            block.append("        \"lines\": [\n").append(String.join((CharSequence)",\n", entries)).append("\n        ]\n");
        }
        return block.append("    }").toString();
    }

    private boolean keyedByTime() {
        HashSet<String> seen = new HashSet<String>();
        for (Line line : this.lines) {
            if (line.timed() && seen.add(LocalTrackSettings.formatTime(line.timeMs()))) continue;
            return false;
        }
        return true;
    }

    private static String quote(String value) {
        return Json.of(value).toString();
    }

    public record Meta(String title, String author, String text, boolean oneLine) {
        public static final Meta NONE = new Meta(null, null, null, false);

        public Meta {
            title = LocalTrackSettings.blankToNull(title);
            author = LocalTrackSettings.blankToNull(author);
            text = LocalTrackSettings.blankToNull(text);
        }

        public boolean isEmpty() {
            return this.title == null && this.author == null && this.text == null && !this.oneLine;
        }

        public boolean showsOneLine() {
            return this.oneLine && this.text != null;
        }

        public Shown apply(String defaultTitle, String defaultAuthor) {
            if (this.showsOneLine()) {
                return new Shown(this.text, "");
            }
            return new Shown(this.title != null ? this.title : defaultTitle, this.author != null ? this.author : defaultAuthor);
        }
    }

    private record Timeline(long durationMs, SyncedLyrics lyrics) {
    }

    public record Line(Long timeMs, String text) {
        public boolean timed() {
            return this.timeMs != null;
        }

        public String asTyped() {
            return this.timed() ? "[" + LocalTrackSettings.formatTime(this.timeMs) + "] " + this.text : this.text;
        }
    }

    public record Shown(String title, String author) {
    }
}

