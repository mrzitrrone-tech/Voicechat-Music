/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.youtube;

import dev.valkdz.cdisc.audio.player.Http;
import dev.valkdz.cdisc.util.Json;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class YouTubePlaylist {
    private static final String API = "https://www.youtube.com/youtubei/v1/";
    private static final int MAX_ENTRIES = 600;
    private static final int MAX_PAGES = 12;
    private final String clientVersion;

    public YouTubePlaylist(String clientVersion) {
        this.clientVersion = clientVersion == null || clientVersion.isBlank() ? "2.20260828.01.00" : clientVersion;
    }

    public Contents read(String listId, String videoId, String visitorData) throws IOException {
        LinkedHashMap<String, Entry> found = new LinkedHashMap<String, Entry>();
        Json first = this.call("browse", this.body(visitorData).put("browseId", "VL" + listId));
        String name = YouTubePlaylist.nameOf(first);
        YouTubePlaylist.collect(first, found);
        String continuation = YouTubePlaylist.continuationOf(first);
        for (int page = 0; continuation != null && page < 12 && found.size() < 600; ++page) {
            Json next = this.call("browse", this.body(visitorData).put("continuation", continuation));
            YouTubePlaylist.collect(next, found);
            continuation = YouTubePlaylist.continuationOf(next);
        }
        if (found.isEmpty()) {
            Json body = this.body(visitorData).put("playlistId", listId);
            if (videoId != null) {
                body.put("videoId", videoId);
            }
            Json watch = this.call("next", body);
            Json playlist = watch.path("contents").path("twoColumnWatchNextResults").path("playlist").path("playlist");
            YouTubePlaylist.collect(playlist, found);
            name = playlist.path("title").asText(name);
        }
        return new Contents(name == null ? "YouTube playlist" : name, new ArrayList<Entry>(found.values()));
    }

    private Json body(String visitorData) {
        Json client = Json.object().put("clientName", "WEB").put("clientVersion", this.clientVersion).put("hl", "en").put("gl", "US");
        if (visitorData != null && !visitorData.isBlank()) {
            client.put("visitorData", visitorData);
        }
        return Json.object().set("context", Json.object().set("client", client));
    }

    private Json call(String endpoint, Json body) throws IOException {
        HttpResponse<String> response = Http.post(API + endpoint, body.toString(), "Content-Type", "application/json", "X-Youtube-Client-Name", "1", "X-Youtube-Client-Version", this.clientVersion);
        if (response.statusCode() != 200) {
            throw new IOException("YouTube answered HTTP " + response.statusCode());
        }
        return Json.parse(response.body());
    }

    private static String nameOf(Json page) {
        String title = page.path("metadata").path("playlistMetadataRenderer").path("title").asText(null);
        if (title != null) {
            return title;
        }
        Json header = page.path("header");
        title = header.path("playlistHeaderRenderer").path("title").path("simpleText").asText(null);
        if (title != null) {
            return title;
        }
        return header.path("pageHeaderRenderer").path("pageTitle").asText(null);
    }

    private static void collect(Json node, Map<String, Entry> into) {
        block5: {
            block4: {
                if (into.size() >= 600) {
                    return;
                }
                if (!node.isObject()) break block4;
                for (String key : new String[]{"playlistVideoRenderer", "playlistPanelVideoRenderer"}) {
                    Json video = node.path(key);
                    String id = video.path("videoId").asText(null);
                    if (id == null || !video.path("isPlayable").asBoolean(true)) continue;
                    into.putIfAbsent(id, new Entry(id, YouTubePlaylist.textOf(video.path("title")), YouTubePlaylist.textOf(video.has("shortBylineText") ? video.path("shortBylineText") : video.path("longBylineText")), YouTubePlaylist.seconds(video)));
                }
                for (Json child : node) {
                    YouTubePlaylist.collect(child, into);
                }
                break block5;
            }
            if (!node.isArray()) break block5;
            for (Json child : node) {
                YouTubePlaylist.collect(child, into);
            }
        }
    }

    private static String continuationOf(Json node) {
        block4: {
            block3: {
                if (!node.isObject()) break block3;
                String token = node.path("continuationItemRenderer").path("continuationEndpoint").path("continuationCommand").path("token").asText(null);
                if (token != null) {
                    return token;
                }
                for (Json child : node) {
                    String found = YouTubePlaylist.continuationOf(child);
                    if (found == null) continue;
                    return found;
                }
                break block4;
            }
            if (!node.isArray()) break block4;
            for (Json child : node) {
                String found = YouTubePlaylist.continuationOf(child);
                if (found == null) continue;
                return found;
            }
        }
        return null;
    }

    private static String textOf(Json node) {
        Json runs = node.path("runs");
        if (runs.isArray() && !runs.isEmpty()) {
            return runs.get(0).path("text").asText(null);
        }
        return node.path("simpleText").asText(null);
    }

    private static long seconds(Json video) {
        long seconds = video.path("lengthSeconds").asLong(0L);
        if (seconds > 0L) {
            return seconds;
        }
        String label = YouTubePlaylist.textOf(video.path("lengthText"));
        if (label == null) {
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

    public record Contents(String name, List<Entry> entries) {
    }

    public record Entry(String videoId, String title, String channel, long durationSeconds) {
    }
}

