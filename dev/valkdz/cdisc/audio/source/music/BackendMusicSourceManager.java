/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.music;

import dev.valkdz.cdisc.audio.player.AudioItem;
import dev.valkdz.cdisc.audio.player.AudioPlaylist;
import dev.valkdz.cdisc.audio.player.AudioSourceManager;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.AudioTrackInfo;
import dev.valkdz.cdisc.audio.player.Http;
import dev.valkdz.cdisc.audio.player.LoadException;
import dev.valkdz.cdisc.audio.source.music.BackendMusicTrack;
import dev.valkdz.cdisc.util.Json;
import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;
import java.util.regex.Pattern;

public final class BackendMusicSourceManager
implements AudioSourceManager {
    private static final int SEARCH_LIMIT = 10;
    private static final Set<String> NOT_OURS = Set.of("bad_link", "bad_url", "not_a_track");
    private final Service service;
    private final String endpoint;
    private final boolean fallback;
    private final boolean proxy;
    private final Logger logger;
    private volatile boolean directBlocked;

    public BackendMusicSourceManager(Service service, String endpoint, boolean fallback, boolean proxy, Logger logger) {
        this.service = service;
        this.endpoint = endpoint.endsWith("/") ? endpoint.substring(0, endpoint.length() - 1) : endpoint;
        this.fallback = fallback;
        this.proxy = proxy;
        this.logger = logger;
    }

    @Override
    public String getSourceName() {
        return this.service.sourceName;
    }

    @Override
    public AudioItem loadItem(String identifier) {
        if (identifier.startsWith(this.service.searchPrefix)) {
            return this.search(identifier.substring(this.service.searchPrefix.length()).trim());
        }
        return this.service.links.matcher(identifier).matches() ? this.link(identifier) : null;
    }

    private AudioItem search(String query) {
        if (query.isEmpty()) {
            return AudioItem.NONE;
        }
        Json json = this.ask("/search?q=" + BackendMusicSourceManager.encode(query) + "&limit=10", true);
        if (json == null) {
            return null;
        }
        List<AudioTrack> tracks = this.tracksOf(json.get("results"));
        return tracks.isEmpty() ? AudioItem.NONE : new AudioPlaylist("Search results for: " + query, tracks, null, true);
    }

    private AudioItem link(String url) {
        Json json = this.ask("?url=" + BackendMusicSourceManager.encode(url), true);
        if (json == null) {
            return null;
        }
        if (!json.get("tracks").isNull()) {
            List<AudioTrack> tracks = this.tracksOf(json.get("tracks"));
            if (tracks.isEmpty()) {
                return AudioItem.NONE;
            }
            String name = json.get("name").text();
            return new AudioPlaylist(name == null ? this.service.label : name, tracks, null, false);
        }
        Stream stream = BackendMusicSourceManager.streamOf(json);
        if (stream == null) {
            throw this.refused(json, 200);
        }
        return new BackendMusicTrack(this.infoOf(json, url), this, stream, stream.proxyUrl());
    }

    Stream resolve(String url) {
        Json json = this.ask("?url=" + BackendMusicSourceManager.encode(url), false);
        if (json == null) {
            throw new LoadException(this.service.label + " does not recognise this link");
        }
        Stream stream = BackendMusicSourceManager.streamOf(json);
        if (stream == null) {
            throw this.refused(json, 200);
        }
        return stream;
    }

    private List<AudioTrack> tracksOf(Json list) {
        ArrayList<AudioTrack> tracks = new ArrayList<AudioTrack>();
        for (Json entry : list.values()) {
            String url = entry.get("url").text();
            if (url == null || url.isBlank() || !entry.get("available").asBoolean(true)) continue;
            tracks.add(new BackendMusicTrack(this.infoOf(entry, url), this, null, BackendMusicSourceManager.proxyOf(entry)));
        }
        return tracks;
    }

    private AudioTrackInfo infoOf(Json json, String asked) {
        String url = json.get("url").text();
        if (url == null || url.isBlank()) {
            url = asked;
        }
        String title = json.get("title").text();
        String artist = json.get("artist").text();
        return new AudioTrackInfo(title == null ? "Unknown title" : title, artist == null ? "Unknown artist" : artist, BackendMusicSourceManager.lengthOf(json), url, false, url, json.get("artwork").text(), json.get("isrc").text());
    }

    private static long lengthOf(Json json) {
        long ms = json.get("duration_ms").asLong(0L);
        if (ms > 0L) {
            return ms;
        }
        String seconds = json.get("duration").text();
        try {
            return seconds == null ? Long.MAX_VALUE : Math.round(Double.parseDouble(seconds) * 1000.0);
        }
        catch (NumberFormatException e) {
            return Long.MAX_VALUE;
        }
    }

    private static Stream streamOf(Json json) {
        Json stream = json.get("stream");
        String url = stream.get("url").text();
        if (url == null || url.isBlank()) {
            return null;
        }
        return new Stream(url, stream.get("protocol").text(), stream.get("mime_type").text(), BackendMusicSourceManager.proxyOf(json));
    }

    private static String proxyOf(Json json) {
        String proxy = json.get("proxy_audio_url").text();
        return proxy == null || proxy.isBlank() ? null : proxy;
    }

    boolean directBlocked() {
        return this.proxy || this.directBlocked;
    }

    void blockDirect(IOException e) {
        if (this.directBlocked) {
            return;
        }
        this.directBlocked = true;
        this.logger.warning("This server could not reach " + this.service.label + "'s own servers (" + e.getMessage() + "); its audio now comes through the backend.");
    }

    private Json ask(String path, boolean mayFallBack) {
        int status;
        Json json = null;
        try {
            HttpResponse<byte[]> response = Http.get(this.endpoint + path, new String[0]);
            status = response.statusCode();
            String body = new String(response.body(), StandardCharsets.UTF_8);
            if (body.trim().startsWith("{")) {
                json = Json.parse(body);
            }
        }
        catch (IOException e) {
            return this.unanswered(mayFallBack, "could not be reached (" + e.getMessage() + ")", e);
        }
        if (status == 200 && json != null) {
            return json;
        }
        if (json == null || status >= 500) {
            return this.unanswered(mayFallBack, "answered HTTP " + status, null);
        }
        if (NOT_OURS.contains(json.get("code").text())) {
            return null;
        }
        throw this.refused(json, status);
    }

    private Json unanswered(boolean mayFallBack, String what, Throwable cause) {
        if (this.fallback && mayFallBack) {
            this.logger.warning("The " + this.service.label + " backend " + what + "; trying the token instead.");
            return null;
        }
        throw new LoadException("The " + this.service.label + " backend " + what, cause);
    }

    private LoadException refused(Json json, int status) {
        String code = json.get("code").text();
        if ("not_found".equals(code)) {
            return new LoadException("No such " + this.service.label + " track");
        }
        String error = json.get("error").text();
        return new LoadException("The " + this.service.label + " backend refused this track: " + (String)(error == null ? "HTTP " + status : error));
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    public static enum Service {
        YANDEX("yandex-music-backend", "Yandex Music", "ymsearch:", Pattern.compile("^https?://music\\.yandex\\.[a-z]{2,3}/.+", 2)),
        VK("vk-music-backend", "VK Music", "vksearch:", Pattern.compile("^https?://(?:www\\.|m\\.)?vk\\.(?:com|ru)/.+", 2));

        private final String sourceName;
        private final String label;
        private final String searchPrefix;
        private final Pattern links;

        private Service(String sourceName, String label, String searchPrefix, Pattern links) {
            this.sourceName = sourceName;
            this.label = label;
            this.searchPrefix = searchPrefix;
            this.links = links;
        }

        public String label() {
            return this.label;
        }
    }

    record Stream(String url, String protocol, String mimeType, String proxyUrl) {
        boolean hls() {
            return "hls".equals(this.protocol);
        }
    }
}

