/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.feature.local;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class FileNames {
    private static final Map<String, String> TYPE_EXTENSIONS = Map.ofEntries(Map.entry("audio/mpeg", "mp3"), Map.entry("audio/mp3", "mp3"), Map.entry("audio/ogg", "ogg"), Map.entry("application/ogg", "ogg"), Map.entry("audio/vorbis", "ogg"), Map.entry("audio/opus", "opus"), Map.entry("audio/flac", "flac"), Map.entry("audio/x-flac", "flac"), Map.entry("audio/wav", "wav"), Map.entry("audio/x-wav", "wav"), Map.entry("audio/wave", "wav"), Map.entry("audio/mp4", "m4a"), Map.entry("audio/x-m4a", "m4a"), Map.entry("audio/aac", "aac"), Map.entry("audio/aacp", "aac"), Map.entry("audio/webm", "webm"), Map.entry("video/webm", "webm"));
    private static final int MAX_NAME_LENGTH = 120;

    private FileNames() {
    }

    public static String choose(String desired, String contentDisposition, String url, String contentType, Set<String> allowed) {
        String named;
        String named2;
        String named3;
        String extension = FileNames.extensionFromType(contentType);
        String fromAdmin = FileNames.sanitise(desired);
        if (fromAdmin != null && (named3 = FileNames.ensureExtension(fromAdmin, extension, allowed)) != null) {
            return named3;
        }
        String fromHeader = FileNames.sanitise(FileNames.filenameOf(contentDisposition));
        if (fromHeader != null && (named2 = FileNames.ensureExtension(fromHeader, extension, allowed)) != null) {
            return named2;
        }
        String fromUrl = FileNames.sanitise(FileNames.lastSegmentOf(url));
        if (fromUrl != null && (named = FileNames.ensureExtension(fromUrl, extension, allowed)) != null) {
            return named;
        }
        if (extension != null && allowed.contains(extension)) {
            return "download-" + System.currentTimeMillis() + "." + extension;
        }
        return null;
    }

    private static String ensureExtension(String name, String fromType, Set<String> allowed) {
        String existing;
        int dot = name.lastIndexOf(46);
        String string = existing = dot > 0 && dot < name.length() - 1 ? name.substring(dot + 1).toLowerCase(Locale.ROOT) : null;
        if (FileNames.looksLikeExtension(existing)) {
            if (allowed.contains(existing)) {
                return name;
            }
            if (fromType != null && allowed.contains(fromType)) {
                return name.substring(0, dot) + "." + fromType;
            }
            return null;
        }
        if (fromType != null && allowed.contains(fromType)) {
            return name + "." + fromType;
        }
        return null;
    }

    private static boolean looksLikeExtension(String tail) {
        if (tail == null || tail.isEmpty() || tail.length() > 5) {
            return false;
        }
        for (int i = 0; i < tail.length(); ++i) {
            if (Character.isLetterOrDigit(tail.charAt(i))) continue;
            return false;
        }
        return true;
    }

    private static String extensionFromType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return null;
        }
        String bare = contentType.toLowerCase(Locale.ROOT);
        int semicolon = bare.indexOf(59);
        if (semicolon >= 0) {
            bare = bare.substring(0, semicolon);
        }
        return TYPE_EXTENSIONS.get(bare.trim());
    }

    public static String filenameOf(String header) {
        if (header == null) {
            return null;
        }
        String lower = header.toLowerCase(Locale.ROOT);
        int star = lower.indexOf("filename*=");
        if (star >= 0) {
            String value = header.substring(star + "filename*=".length()).trim();
            int quote = value.indexOf("''");
            if (quote >= 0) {
                value = value.substring(quote + 2);
            }
            value = FileNames.stripQuotes(FileNames.cutAtSemicolon(value));
            try {
                return URLDecoder.decode(value, StandardCharsets.UTF_8);
            }
            catch (IllegalArgumentException e) {
                return value;
            }
        }
        int plain = lower.indexOf("filename=");
        if (plain < 0) {
            return null;
        }
        return FileNames.stripQuotes(FileNames.cutAtSemicolon(header.substring(plain + "filename=".length()).trim()));
    }

    private static String lastSegmentOf(String url) {
        String segment;
        String path;
        if (url == null) {
            return null;
        }
        try {
            path = new URI(url).getPath();
        }
        catch (Exception e) {
            return null;
        }
        if (path == null || path.isEmpty()) {
            return null;
        }
        int slash = path.lastIndexOf(47);
        String string = segment = slash >= 0 ? path.substring(slash + 1) : path;
        if (segment.isEmpty()) {
            return null;
        }
        try {
            return URLDecoder.decode(segment, StandardCharsets.UTF_8);
        }
        catch (IllegalArgumentException e) {
            return segment;
        }
    }

    private static String sanitise(String raw) {
        char last;
        if (raw == null) {
            return null;
        }
        String name = raw.trim();
        if (name.isEmpty()) {
            return null;
        }
        int slash = Math.max(name.lastIndexOf(47), name.lastIndexOf(92));
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        StringBuilder clean = new StringBuilder(name.length());
        for (char c : name.toCharArray()) {
            if (c < ' ' || c == '\u007f' || c == ':' || c == '*' || c == '?' || c == '\"' || c == '<' || c == '>' || c == '|') continue;
            clean.append(c);
        }
        while (clean.length() > 0 && (clean.charAt(0) == '.' || clean.charAt(0) == ' ')) {
            clean.deleteCharAt(0);
        }
        while (clean.length() > 0 && ((last = clean.charAt(clean.length() - 1)) == ' ' || last == '.')) {
            clean.deleteCharAt(clean.length() - 1);
        }
        if (clean.length() == 0) {
            return null;
        }
        if (clean.length() > 120) {
            Object trimmed = clean.toString();
            int dot = ((String)trimmed).lastIndexOf(46);
            if (dot > 0 && ((String)trimmed).length() - dot <= 6) {
                String stem = ((String)trimmed).substring(0, dot);
                String ext = ((String)trimmed).substring(dot);
                int room = 120 - ext.length();
                trimmed = stem.substring(0, Math.max(1, Math.min(stem.length(), room))) + ext;
            } else {
                trimmed = ((String)trimmed).substring(0, 120);
            }
            return trimmed;
        }
        return clean.toString();
    }

    private static String cutAtSemicolon(String value) {
        int semicolon = value.indexOf(59);
        return semicolon >= 0 ? value.substring(0, semicolon).trim() : value;
    }

    private static String stripQuotes(String value) {
        String v = value.trim();
        if (v.length() >= 2 && v.charAt(0) == '\"' && v.charAt(v.length() - 1) == '\"') {
            return v.substring(1, v.length() - 1);
        }
        return v;
    }
}

