/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.soundcloud;

import dev.valkdz.cdisc.audio.player.AudioItem;
import dev.valkdz.cdisc.audio.player.AudioPlaylist;
import dev.valkdz.cdisc.audio.player.AudioSourceManager;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.AudioTrackInfo;
import dev.valkdz.cdisc.audio.player.Http;
import dev.valkdz.cdisc.audio.player.LoadException;
import dev.valkdz.cdisc.audio.source.soundcloud.SoundCloudAudioTrack;
import dev.valkdz.cdisc.util.Json;
import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SoundCloudSourceManager
implements AudioSourceManager {
    private static final String API = "https://api-v2.soundcloud.com";
    private static final int SEARCH_LIMIT = 10;
    private static final int IDS_PER_REQUEST = 50;
    private static final Pattern SCRIPT = Pattern.compile("https://[A-Za-z0-9-.]+/assets/[a-f0-9-]+\\.js");
    private static final Pattern CLIENT_ID = Pattern.compile("[^_]client_id:\"([a-zA-Z0-9-_]+)\"");
    private static final Pattern SEARCH = Pattern.compile("^scsearch(?:\\[([0-9]{1,9}),([0-9]{1,9})])?:\\s*(.*)\\s*$");
    private static final Pattern LINK = Pattern.compile("^(?:https?://)?(?:www\\.|m\\.)?soundcloud\\.com/([a-zA-Z0-9-_:]+)(/[^?#]*)?(?:[?#].*)?$", 2);
    private static final Pattern SHORT_LINK = Pattern.compile("^(?:https?://)?(?:on\\.soundcloud\\.com|soundcloud\\.app\\.goo\\.gl)/[a-zA-Z0-9-_]+/?(?:\\?.*)?$", 2);
    private volatile String clientId;

    @Override
    public String getSourceName() {
        return "soundcloud";
    }

    @Override
    public AudioItem loadItem(String identifier) {
        try {
            Matcher link;
            Matcher search = SEARCH.matcher(identifier);
            if (search.matches()) {
                int offset = search.group(1) == null ? 0 : Integer.parseInt(search.group(1));
                int limit = search.group(2) == null ? 10 : Math.min(200, Integer.parseInt(search.group(2)));
                return this.search(search.group(3).trim(), offset, limit);
            }
            String url = identifier.trim();
            if (SHORT_LINK.matcher(url).matches()) {
                String target = Http.redirectOf((String)(url.startsWith("http") ? url : "https://" + url), new String[0]);
                if (target == null) {
                    throw new LoadException("Unable to resolve the SoundCloud short link");
                }
                url = target;
            }
            if (!(link = LINK.matcher(url)).matches()) {
                return null;
            }
            Object canonical = "https://soundcloud.com/" + link.group(1) + (link.group(2) == null ? "" : link.group(2));
            if (((String)canonical).endsWith("/")) {
                canonical = ((String)canonical).substring(0, ((String)canonical).length() - 1);
            }
            return ((String)canonical).endsWith("/likes") ? this.likes((String)canonical) : this.resolve((String)canonical);
        }
        catch (IOException e) {
            throw new LoadException("Loading from SoundCloud failed: " + e.getMessage(), e);
        }
    }

    private AudioItem search(String query, int offset, int limit) throws IOException {
        if (query.isEmpty()) {
            return AudioItem.NONE;
        }
        Json found = this.api("/search/tracks?q=" + SoundCloudSourceManager.encode(query) + "&offset=" + offset + "&limit=" + limit);
        ArrayList<AudioTrack> tracks = new ArrayList<AudioTrack>();
        for (Json entry : found.path("collection")) {
            AudioTrack track;
            if (SoundCloudSourceManager.isPremium(entry) || (track = this.trackOf(entry)) == null) continue;
            tracks.add(track);
        }
        return tracks.isEmpty() ? AudioItem.NONE : new AudioPlaylist("Search results for: " + query, tracks, null, true);
    }

    private static boolean isPremium(Json entry) {
        return "SUB_HIGH_TIER".equals(entry.path("monetization_model").asText(""));
    }

    private AudioItem resolve(String url) throws IOException {
        Json json = this.api("/resolve?url=" + SoundCloudSourceManager.encode(url));
        if (json == null) {
            return AudioItem.NONE;
        }
        String kind = json.path("kind").asText("");
        if ("track".equals(kind)) {
            AudioTrack track = this.trackOf(json);
            if (track == null) {
                throw new LoadException("This track is not available");
            }
            return track;
        }
        if ("playlist".equals(kind) || "system-playlist".equals(kind)) {
            return new AudioPlaylist(json.path("title").asText("SoundCloud playlist"), this.playlistTracks(json), null, false);
        }
        return null;
    }

    private AudioItem likes(String url) throws IOException {
        Json user = this.api("/resolve?url=" + SoundCloudSourceManager.encode(url.substring(0, url.length() - "/likes".length())));
        if (user == null || !"user".equals(user.path("kind").asText(""))) {
            return AudioItem.NONE;
        }
        Json likes = this.api("/users/" + user.path("id").asText() + "/likes?limit=200&offset=0");
        ArrayList<AudioTrack> tracks = new ArrayList<AudioTrack>();
        for (Json entry : likes.path("collection")) {
            AudioTrack track = entry.has("track") ? this.trackOf(entry.path("track")) : null;
            if (track == null) continue;
            tracks.add(track);
        }
        return new AudioPlaylist("Liked by " + user.path("username").asText(""), tracks, null, false);
    }

    private List<AudioTrack> playlistTracks(Json playlist) throws IOException {
        ArrayList<String> order = new ArrayList<String>();
        HashMap<String, Json> full = new HashMap<String, Json>();
        for (Json entry : playlist.path("tracks")) {
            String id2 = entry.path("id").asText(null);
            if (id2 == null) continue;
            order.add(id2);
            if (!entry.has("media")) continue;
            full.put(id2, entry);
        }
        List<String> missing = order.stream().filter(id -> !full.containsKey(id)).toList();
        for (int from = 0; from < missing.size(); from += 50) {
            String ids = String.join((CharSequence)",", missing.subList(from, Math.min(missing.size(), from + 50)));
            Json batch = this.api("/tracks?ids=" + SoundCloudSourceManager.encode(ids));
            if (batch == null) continue;
            for (Json entry : batch) {
                full.put(entry.path("id").asText(""), entry);
            }
        }
        ArrayList<AudioTrack> tracks = new ArrayList<AudioTrack>();
        for (String id3 : order) {
            Json entry = (Json)full.get(id3);
            AudioTrack track = entry == null ? null : this.trackOf(entry);
            if (track == null) continue;
            tracks.add(track);
        }
        return tracks;
    }

    private AudioTrack trackOf(Json json) {
        if ("BLOCK".equals(json.path("policy").asText(""))) {
            return null;
        }
        Json transcoding = SoundCloudSourceManager.pick(json.path("media").path("transcodings"));
        if (transcoding == null) {
            return null;
        }
        String permalink = json.path("permalink_url").asText(null);
        long length = json.path("full_duration").asLong(json.path("duration").asLong(0L));
        String artwork = json.path("artwork_url").asText(null);
        if (artwork != null) {
            artwork = artwork.replace("-large.", "-t500x500.");
        }
        AudioTrackInfo info = new AudioTrackInfo(json.path("title").asText("Unknown title"), json.path("user").path("username").asText("Unknown artist"), length > 0L ? length : Long.MAX_VALUE, transcoding.path("url").asText(), false, permalink, artwork, json.path("publisher_metadata").path("isrc").asText(null));
        return new SoundCloudAudioTrack(info, this, transcoding.path("format").path("protocol").asText(""), transcoding.path("format").path("mime_type").asText(null), json.path("track_authorization").asText(null));
    }

    private static Json pick(Json transcodings) {
        Json best = null;
        int bestRank = Integer.MAX_VALUE;
        for (Json transcoding : transcodings) {
            int rank;
            if (transcoding.path("url").asText(null) == null) continue;
            String protocol = transcoding.path("format").path("protocol").asText("");
            String mime = transcoding.path("format").path("mime_type").asText("").split(";", 2)[0].trim();
            if ("progressive".equals(protocol) && mime.equals("audio/mpeg")) {
                rank = 0;
            } else if ("hls".equals(protocol) && mime.equals("audio/mpeg")) {
                rank = 1;
            } else if ("hls".equals(protocol) && mime.equals("audio/ogg")) {
                rank = 2;
            } else {
                if (!"hls".equals(protocol) || !mime.equals("audio/mp4")) continue;
                rank = 3;
            }
            if (transcoding.path("snipped").asBoolean(false)) {
                rank += 10;
            }
            if (rank >= bestRank) continue;
            best = transcoding;
            bestRank = rank;
        }
        return best;
    }

    String streamUrl(String transcodingUrl, String authorization) throws IOException {
        String url;
        String path = transcodingUrl + (transcodingUrl.contains("?") ? "&" : "?") + (String)(authorization == null ? "" : "track_authorization=" + SoundCloudSourceManager.encode(authorization) + "&");
        Json json = this.get(path);
        String string = url = json == null ? null : json.path("url").asText(null);
        if (url == null) {
            throw new IOException("SoundCloud gave no stream address");
        }
        return url;
    }

    private Json api(String path) throws IOException {
        return this.get(API + path + (path.contains("?") ? "&" : "?"));
    }

    private Json get(String urlWithQuery) throws IOException {
        for (int attempt = 0; attempt < 2; ++attempt) {
            HttpResponse<byte[]> response = Http.get(urlWithQuery + "client_id=" + this.clientId(attempt > 0), new String[0]);
            int status = response.statusCode();
            if (status == 401 || status == 403) continue;
            if (status == 404) {
                return null;
            }
            Http.expectOk(response, null);
            return Json.parse(new String(response.body(), StandardCharsets.UTF_8));
        }
        throw new IOException("SoundCloud refused its own client id");
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private String clientId(boolean renew) throws IOException {
        String known = this.clientId;
        if (known != null && !renew) {
            return known;
        }
        SoundCloudSourceManager soundCloudSourceManager = this;
        synchronized (soundCloudSourceManager) {
            if (this.clientId != null && !this.clientId.equals(known)) {
                return this.clientId;
            }
            this.clientId = SoundCloudSourceManager.scrapeClientId();
            return this.clientId;
        }
    }

    private static String scrapeClientId() throws IOException {
        String page = Http.text("https://soundcloud.com", new String[0]);
        ArrayList<String> scripts = new ArrayList<String>();
        Matcher matcher = SCRIPT.matcher(page);
        while (matcher.find()) {
            scripts.add(matcher.group());
        }
        for (int i = scripts.size() - 1; i >= 0; --i) {
            Matcher id = CLIENT_ID.matcher(Http.text((String)scripts.get(i), new String[0]));
            if (!id.find()) continue;
            return id.group(1);
        }
        throw new IOException("Could not find SoundCloud's client id");
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}

