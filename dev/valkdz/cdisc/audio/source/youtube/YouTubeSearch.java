/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.youtube;

import dev.valkdz.cdisc.util.Json;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

public final class YouTubeSearch {
    private static final String SEARCH_URL = "https://www.youtube.com/youtubei/v1/search";
    private final HttpClient http;
    private final String clientVersion;
    private final String backendBase;

    public YouTubeSearch(HttpClient http, String clientVersion) {
        this(http, clientVersion, null);
    }

    private YouTubeSearch(HttpClient http, String clientVersion, String backendBase) {
        this.http = http;
        this.clientVersion = clientVersion == null || clientVersion.isBlank() ? "2.20260828.01.00" : clientVersion;
        this.backendBase = backendBase == null ? null : backendBase.replaceAll("/+$", "");
    }

    public static YouTubeSearch viaBackend(HttpClient http, String backendBase) {
        return new YouTubeSearch(http, null, backendBase);
    }

    public List<Result> search(String query, String visitorData, int limit) throws IOException, InterruptedException {
        return this.parse(this.http.send(this.request(query, visitorData, limit), HttpResponse.BodyHandlers.ofString()), limit);
    }

    public CompletableFuture<List<Result>> searchAsync(String query, String visitorData, int limit) {
        return this.http.sendAsync(this.request(query, visitorData, limit), HttpResponse.BodyHandlers.ofString()).thenApply(response -> {
            try {
                return this.parse((HttpResponse<String>)response, limit);
            }
            catch (IOException e) {
                throw new CompletionException(e);
            }
        });
    }

    private HttpRequest request(String query, String visitorData, int limit) {
        if (this.backendBase == null) {
            return this.request(query, visitorData);
        }
        return HttpRequest.newBuilder(URI.create(this.backendBase + "/search?q=" + URLEncoder.encode(query, StandardCharsets.UTF_8) + "&limit=" + Math.max(1, Math.min(20, limit)))).header("Accept", "application/json").timeout(Duration.ofSeconds(20L)).GET().build();
    }

    private HttpRequest request(String query, String visitorData) {
        Json client = Json.object().put("clientName", "WEB").put("clientVersion", this.clientVersion).put("hl", "en").put("gl", "US");
        if (visitorData != null && !visitorData.isBlank()) {
            client.put("visitorData", visitorData);
        }
        Json body = Json.object();
        body.set("context", Json.object().set("client", client));
        body.put("query", query);
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(SEARCH_URL)).header("Content-Type", "application/json").header("X-Youtube-Client-Name", "1").header("X-Youtube-Client-Version", this.clientVersion).timeout(Duration.ofSeconds(20L)).POST(HttpRequest.BodyPublishers.ofString(body.toString()));
        if (visitorData != null && !visitorData.isBlank()) {
            request.header("X-Goog-Visitor-Id", visitorData);
        }
        return request.build();
    }

    private List<Result> parse(HttpResponse<String> response, int limit) throws IOException {
        if (response.statusCode() != 200) {
            throw new IOException((this.backendBase != null ? "The backend's search" : "YouTube search") + " answered " + response.statusCode());
        }
        ArrayList<Result> results = new ArrayList<Result>();
        Json body = Json.parse(response.body());
        if (this.backendBase == null) {
            YouTubeSearch.collect(body, results, limit);
            return results;
        }
        for (Json found : body.path("results")) {
            if (results.size() >= limit) break;
            String videoId = found.path("id").asText(null);
            if (videoId == null || videoId.isBlank()) continue;
            results.add(new Result(videoId, found.path("title").asText(null), found.path("channel").asText(null), found.path("duration").asLong(0L)));
        }
        return results;
    }

    private static void collect(Json node, List<Result> into, int limit) {
        block8: {
            block7: {
                if (into.size() >= limit) {
                    return;
                }
                if (!node.isObject()) break block7;
                Json video = node.get("videoRenderer");
                if (video.isMissing()) {
                    video = node.get("compactVideoRenderer");
                }
                if (!video.get("videoId").isNull()) {
                    Result result = YouTubeSearch.read(video);
                    if (result != null) {
                        into.add(result);
                    }
                    if (into.size() >= limit) {
                        return;
                    }
                }
                for (Json child : node) {
                    YouTubeSearch.collect(child, into, limit);
                    if (into.size() < limit) continue;
                    return;
                }
                break block8;
            }
            if (!node.isArray()) break block8;
            for (Json child : node) {
                YouTubeSearch.collect(child, into, limit);
                if (into.size() < limit) continue;
                return;
            }
        }
    }

    private static Result read(Json video) {
        String videoId = video.path("videoId").asText(null);
        if (videoId == null || videoId.isBlank()) {
            return null;
        }
        return new Result(videoId, YouTubeSearch.firstRun(video.path("title")), YouTubeSearch.firstRun(video.path("ownerText")), YouTubeSearch.seconds(video.path("lengthText").path("simpleText").asText(null)));
    }

    private static String firstRun(Json node) {
        Json runs = node.path("runs");
        if (runs.isArray() && !runs.isEmpty()) {
            return runs.get(0).path("text").asText(null);
        }
        return node.path("simpleText").asText(null);
    }

    private static long seconds(String label) {
        if (label == null || label.isBlank()) {
            return 0L;
        }
        long total = 0L;
        for (String part : label.split(":")) {
            try {
                total = total * 60L + Long.parseLong(part.trim());
            }
            catch (NumberFormatException e) {
                return 0L;
            }
        }
        return total;
    }

    public record Result(String videoId, String title, String channel, long durationSeconds) {
        public boolean isArtTrack() {
            return this.channel != null && this.channel.endsWith(" - Topic");
        }
    }
}

