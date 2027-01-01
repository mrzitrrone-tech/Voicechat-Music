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
import java.util.function.IntSupplier;

public final class LrcLibProvider
implements LyricsProvider {
    private static final String BASE = "https://lrclib.net/api/";
    private static final int DURATION_TOLERANCE = 8;
    private static final int MAX_CANDIDATES = 12;
    private static final int MIN_LINES = 3;
    private final HttpClient http;
    private final String userAgent;
    private final IntSupplier timeoutSeconds;

    public LrcLibProvider(String userAgent, IntSupplier timeoutSeconds) {
        this.userAgent = userAgent;
        this.timeoutSeconds = timeoutSeconds;
        this.http = NetProxy.apply(HttpClient.newBuilder()).connectTimeout(Duration.ofSeconds(10L)).followRedirects(HttpClient.Redirect.NORMAL).build();
    }

    @Override
    public String id() {
        return "lrclib";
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
        if (query == null || !query.isUsable()) {
            return null;
        }
        if (query.artist().isBlank()) {
            return this.search(query, "");
        }
        IOException busy = null;
        try {
            SyncedLyrics exact = this.fetchExact(query);
            if (exact != null) {
                return exact;
            }
        }
        catch (IOException e) {
            busy = e;
        }
        SyncedLyrics found = this.search(query, query.primaryArtist());
        if (found == null) {
            found = this.search(query, "");
        }
        if (found == null && busy != null) {
            throw busy;
        }
        return found;
    }

    private SyncedLyrics fetchExact(LyricsQuery query) throws Exception {
        Json body;
        StringBuilder url = new StringBuilder(BASE).append("get?").append("artist_name=").append(LrcLibProvider.encode(query.artist())).append("&track_name=").append(LrcLibProvider.encode(query.track()));
        int seconds = query.durationSeconds();
        if (seconds > 0) {
            url.append("&duration=").append(seconds);
        }
        return (body = this.get(url.toString())) == null || !query.titleMatches(body.get("trackName").text()) ? null : LrcLibProvider.synced(body);
    }

    private SyncedLyrics search(LyricsQuery query, String artist) throws Exception {
        String url = "https://lrclib.net/api/search?track_name=" + LrcLibProvider.encode(query.track()) + (String)(artist.isBlank() ? "" : "&artist_name=" + LrcLibProvider.encode(artist));
        Json body = this.get(url);
        if (body == null) {
            return null;
        }
        SyncedLyrics best = null;
        long bestRank = Long.MAX_VALUE;
        int seen = 0;
        for (Json candidate : body.values()) {
            SyncedLyrics lyrics;
            long rank;
            if (++seen > 12) break;
            long gap = LrcLibProvider.durationGap(query, candidate);
            if (query.durationSeconds() > 0 && gap > 8L || (rank = query.rank(candidate.get("trackName").text(), candidate.get("artistName").text(), gap)) < 0L || rank >= bestRank || (lyrics = LrcLibProvider.synced(candidate)) == null) continue;
            bestRank = rank;
            best = lyrics;
        }
        return best;
    }

    private static long durationGap(LyricsQuery query, Json candidate) {
        double found;
        int wanted = query.durationSeconds();
        if (wanted <= 0) {
            return 0L;
        }
        String raw = candidate.get("duration").text();
        if (raw == null) {
            return 0L;
        }
        try {
            found = Double.parseDouble(raw);
        }
        catch (NumberFormatException e) {
            return 0L;
        }
        if (found <= 0.0) {
            return 0L;
        }
        return Math.abs(Math.round(found) - (long)wanted);
    }

    static SyncedLyrics synced(Json body) {
        SyncedLyrics lyrics;
        if (body.get("instrumental").asBoolean(false)) {
            return null;
        }
        String lrc = body.get("syncedLyrics").text();
        SyncedLyrics syncedLyrics = lyrics = lrc == null ? null : SyncedLyrics.parse(lrc);
        if (lyrics == null) {
            return null;
        }
        int sung = 0;
        for (SyncedLyrics.Line line : lyrics.lines()) {
            if (line.isBlank() || ++sung < 3) continue;
            return lyrics;
        }
        return null;
    }

    private Json get(String url) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).header("User-Agent", this.userAgent).header("Accept", "application/json").timeout(Duration.ofSeconds(Math.max(1, this.timeoutSeconds.getAsInt()))).GET().build();
        HttpResponse<String> response = this.http.send(request, HttpResponse.BodyHandlers.ofString());
        int status = response.statusCode();
        if (status == 404) {
            return null;
        }
        if (status != 200) {
            throw new IOException("LRCLIB returned HTTP " + status);
        }
        return Json.parse(response.body());
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}

