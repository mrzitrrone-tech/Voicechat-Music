/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.feature.lyrics;

import dev.valkdz.cdisc.feature.lyrics.LyricsProvider;
import dev.valkdz.cdisc.feature.lyrics.LyricsQuery;
import dev.valkdz.cdisc.feature.lyrics.SyncedLyrics;
import dev.valkdz.cdisc.util.Json;
import dev.valkdz.cdisc.util.NetProxy;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.function.IntSupplier;
import java.util.regex.Pattern;

public final class NetEaseProvider
implements LyricsProvider {
    private static final String SEARCH = "https://music.163.com/api/search/get";
    private static final String LYRIC = "https://music.163.com/api/song/lyric";
    private static final int DURATION_TOLERANCE = 8;
    private static final int MAX_CANDIDATES = 8;
    private static final Pattern CREDIT_LINE = Pattern.compile(".*[\uff1a].*|.*(?:\u4f5c\u8bcd|\u4f5c\u66f2|\u7f16\u66f2|\u5236\u4f5c\u4eba|\u6df7\u97f3|\u6bcd\u5e26|\u5f55\u97f3|\u51fa\u54c1|\u76d1\u5236).*");
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Safari/537.36";
    private final HttpClient http;
    private final IntSupplier timeoutSeconds;

    public NetEaseProvider(IntSupplier timeoutSeconds) {
        this.timeoutSeconds = timeoutSeconds;
        this.http = NetProxy.apply(HttpClient.newBuilder()).connectTimeout(Duration.ofSeconds(10L)).followRedirects(HttpClient.Redirect.NORMAL).build();
    }

    @Override
    public String id() {
        return "netease";
    }

    @Override
    public SyncedLyrics fetch(LyricsQuery query) throws Exception {
        SyncedLyrics found = this.attempt(query);
        if (found != null) {
            return found;
        }
        SyncedLyrics stripped = this.attempt(query.withoutFeatures());
        if (stripped != null) {
            return stripped;
        }
        return this.attempt(query.fallback());
    }

    private SyncedLyrics attempt(LyricsQuery query) throws Exception {
        SyncedLyrics credited;
        if (query == null || !query.isUsable()) {
            return null;
        }
        if (!query.artist().isBlank() && (credited = this.search(query, query.primaryArtist() + " " + query.track())) != null) {
            return credited;
        }
        return this.search(query, query.track());
    }

    private SyncedLyrics search(LyricsQuery query, String terms) throws Exception {
        Json body = this.get("https://music.163.com/api/search/get?s=" + NetEaseProvider.encode(terms) + "&type=1&limit=8");
        if (body == null) {
            return null;
        }
        long bestId = -1L;
        long bestRank = Long.MAX_VALUE;
        for (Json song : body.get("result").get("songs").values()) {
            long rank;
            long id = song.get("id").asLong(-1L);
            if (id < 0L) continue;
            long gap = NetEaseProvider.durationGap(query, song);
            if (query.durationSeconds() > 0 && gap > 8L || (rank = query.rank(song.get("name").text(), NetEaseProvider.creditsOf(song), gap)) < 0L || rank >= bestRank) continue;
            bestRank = rank;
            bestId = id;
        }
        return bestId < 0L ? null : this.lyricsOf(bestId);
    }

    private static String creditsOf(Json song) {
        StringBuilder credits = new StringBuilder();
        for (Json artist : song.get("artists").values()) {
            String name = artist.get("name").text();
            if (name == null || name.isBlank()) continue;
            if (!credits.isEmpty()) {
                credits.append(", ");
            }
            credits.append(name);
        }
        return credits.toString();
    }

    private SyncedLyrics lyricsOf(long songId) throws Exception {
        Json body = this.get("https://music.163.com/api/song/lyric?id=" + songId + "&lv=1&kv=1&tv=-1");
        if (body == null) {
            return null;
        }
        String lrc = body.get("lrc").get("lyric").text();
        if (lrc == null || lrc.isBlank()) {
            return null;
        }
        SyncedLyrics parsed = SyncedLyrics.parse(lrc);
        return parsed == null ? null : NetEaseProvider.withoutCredits(parsed);
    }

    static SyncedLyrics withoutCredits(SyncedLyrics lyrics) {
        StringBuilder rebuilt = new StringBuilder();
        int kept = 0;
        for (SyncedLyrics.Line line : lyrics.lines()) {
            if (!line.isBlank() && CREDIT_LINE.matcher(line.text()).matches()) continue;
            if (!line.isBlank()) {
                ++kept;
            }
            long totalSeconds = line.timeMs() / 1000L;
            rebuilt.append('[').append(String.format(Locale.ROOT, "%02d:%02d.%02d", totalSeconds / 60L, totalSeconds % 60L, line.timeMs() % 1000L / 10L)).append(']').append(line.text()).append('\n');
        }
        return kept == 0 ? null : SyncedLyrics.parse(rebuilt.toString());
    }

    private static long durationGap(LyricsQuery query, Json song) {
        int wanted = query.durationSeconds();
        if (wanted <= 0) {
            return 0L;
        }
        long found = song.get("duration").asLong(0L);
        if (found <= 0L) {
            return 0L;
        }
        return Math.abs(found / 1000L - (long)wanted);
    }

    private Json get(String url) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).header("User-Agent", USER_AGENT).header("Referer", "https://music.163.com/").header("Accept", "application/json").timeout(Duration.ofSeconds(Math.max(1, this.timeoutSeconds.getAsInt()))).GET().build();
        HttpResponse<String> response = this.http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("NetEase returned HTTP " + response.statusCode());
        }
        Json body = Json.parse(response.body());
        long code = body.get("code").asLong(200L);
        return code == 200L ? body : null;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}

