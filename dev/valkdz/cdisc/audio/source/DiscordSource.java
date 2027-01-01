/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source;

import dev.valkdz.cdisc.feature.local.FileNames;
import dev.valkdz.cdisc.util.NetProxy;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DiscordSource {
    public static final String ARTIST = "Discord";
    private static final Pattern ATTACHMENT = Pattern.compile("^https?://(?:cdn[.]discordapp[.]com|media[.]discordapp[.]net)/attachments/[0-9]+/[0-9]+/([^/?#]+)(?:[?#].*)?$", 2);
    public static final String[] URL_PREFIXES = new String[]{"https://cdn.discordapp.com/", "https://media.discordapp.net/", "http://cdn.discordapp.com/", "http://media.discordapp.net/"};
    private static final Pattern EXPIRY = Pattern.compile("[?&]ex=([0-9a-fA-F]+)");
    private static final int MAX_TITLE_LENGTH = 120;
    private static volatile HttpClient http;

    private DiscordSource() {
    }

    public static boolean isAttachment(String url) {
        return DiscordSource.fileNameOf(url) != null;
    }

    public static String fileNameOf(String url) {
        if (url == null) {
            return null;
        }
        Matcher m = ATTACHMENT.matcher(url.trim());
        if (!m.matches()) {
            return null;
        }
        String name = m.group(1);
        try {
            name = URLDecoder.decode(name, StandardCharsets.UTF_8);
        }
        catch (IllegalArgumentException illegalArgumentException) {
            // empty catch block
        }
        name = name.trim();
        return name.isEmpty() ? null : name;
    }

    public static String titleOf(String url) {
        return DiscordSource.stripExtension(DiscordSource.clean(DiscordSource.fileNameOf(url)));
    }

    public static String bestTitleOf(String url) {
        String fromUrl = DiscordSource.titleOf(url);
        if (fromUrl == null) {
            return null;
        }
        String remote = DiscordSource.stripExtension(DiscordSource.clean(DiscordSource.remoteFileName(url)));
        return remote == null ? fromUrl : remote;
    }

    private static String remoteFileName(String url) {
        if (!DiscordSource.isDiscordUrl(url)) {
            return null;
        }
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url.trim())).method("HEAD", HttpRequest.BodyPublishers.noBody()).timeout(Duration.ofSeconds(8L)).header("User-Agent", "CDisc").build();
            HttpResponse<Void> response = DiscordSource.http().send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() != 200) {
                return null;
            }
            return response.headers().firstValue("content-disposition").map(FileNames::filenameOf).orElse(null);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
        catch (Exception e) {
            return null;
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     * Enabled force condition propagation
     * Lifted jumps to return sites
     */
    private static HttpClient http() {
        HttpClient client = http;
        if (client != null) return client;
        Class<DiscordSource> clazz = DiscordSource.class;
        synchronized (DiscordSource.class) {
            client = http;
            if (client != null) return client;
            http = client = NetProxy.apply(HttpClient.newBuilder()).connectTimeout(Duration.ofSeconds(5L)).followRedirects(HttpClient.Redirect.NEVER).build();
            // ** MonitorExit[var1_1] (shouldn't be in output)
            return client;
        }
    }

    private static String clean(String raw) {
        String name;
        if (raw == null) {
            return null;
        }
        StringBuilder out = new StringBuilder(raw.length());
        for (char c : raw.toCharArray()) {
            if (c < ' ' || c == '\u007f' || c == '\u00a7') continue;
            out.append(c);
            if (out.length() >= 120) break;
        }
        return (name = out.toString().trim()).isEmpty() ? null : name;
    }

    private static String stripExtension(String name) {
        String stem;
        if (name == null) {
            return null;
        }
        int dot = name.lastIndexOf(46);
        if (dot > 0 && name.length() - dot <= 6 && !(stem = name.substring(0, dot).trim()).isEmpty()) {
            return stem;
        }
        return name;
    }

    public static boolean hasExpired(String url) {
        long expiry = DiscordSource.expiresAt(url);
        return expiry > 0L && expiry < System.currentTimeMillis() / 1000L;
    }

    public static long expiresAt(String url) {
        if (url == null) {
            return -1L;
        }
        Matcher m = EXPIRY.matcher(url);
        if (!m.find()) {
            return -1L;
        }
        try {
            return Long.parseLong(m.group(1), 16);
        }
        catch (NumberFormatException e) {
            return -1L;
        }
    }

    public static boolean isDiscordUrl(String url) {
        if (url == null) {
            return false;
        }
        String lower = url.trim().toLowerCase(Locale.ROOT);
        for (String prefix : URL_PREFIXES) {
            if (!lower.startsWith(prefix)) continue;
            return true;
        }
        return false;
    }
}

