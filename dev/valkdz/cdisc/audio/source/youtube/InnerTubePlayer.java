/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.youtube;

import dev.valkdz.cdisc.audio.source.youtube.SabrMessages;
import dev.valkdz.cdisc.util.Json;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

public final class InnerTubePlayer {
    private static final String PLAYER_URL = "https://www.youtube.com/youtubei/v1/player";
    private static final Duration TIMEOUT = Duration.ofSeconds(20L);
    private final HttpClient http;
    private final ClientIdentity identity;
    private static final String VISION_VERSION = "1.02";
    private static final String VISION_OS_VERSION = "26.5.23O471";
    private static final String VISION_USER_AGENT = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15";

    public InnerTubePlayer(HttpClient http, ClientIdentity identity) {
        this.http = http;
        this.identity = identity;
    }

    public PlayerResponse fetch(String videoId) throws IOException {
        return InnerTubePlayer.parse(this.fetchJson(videoId, false));
    }

    Json fetchJson(String videoId, boolean preview) throws IOException {
        HttpResponse<String> response;
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")).timeout(TIMEOUT).header("content-type", "application/json").header("user-agent", this.identity.userAgent()).header("origin", "https://www.youtube.com").header("referer", "https://www.youtube.com/").header("x-youtube-client-name", String.valueOf(this.identity.nameId())).header("x-youtube-client-version", this.identity.version()).POST(HttpRequest.BodyPublishers.ofString(this.body(videoId, preview), StandardCharsets.UTF_8));
        if (InnerTubePlayer.notBlank(this.identity.visitorData())) {
            builder.header("x-goog-visitor-id", this.identity.visitorData());
        }
        if (InnerTubePlayer.notBlank(this.identity.oauthToken())) {
            builder.header("authorization", "Bearer " + this.identity.oauthToken());
        }
        try {
            response = this.http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while asking YouTube for a player response", e);
        }
        if (response.statusCode() != 200) {
            throw new IOException("Player endpoint answered " + response.statusCode());
        }
        return Json.parse(response.body());
    }

    private String body(String videoId, boolean preview) {
        Json client = Json.object().put("clientName", this.identity.name()).put("clientVersion", this.identity.version()).put("hl", "en").put("gl", "US");
        if (InnerTubePlayer.notBlank(this.identity.osName())) {
            client.put("osName", this.identity.osName());
        }
        if (InnerTubePlayer.notBlank(this.identity.osVersion())) {
            client.put("osVersion", this.identity.osVersion());
        }
        if (InnerTubePlayer.notBlank(this.identity.osName())) {
            client.put("userAgent", this.identity.userAgent());
        }
        if (InnerTubePlayer.notBlank(this.identity.deviceMake())) {
            client.put("deviceMake", this.identity.deviceMake());
        }
        if (InnerTubePlayer.notBlank(this.identity.deviceModel())) {
            client.put("deviceModel", this.identity.deviceModel());
        }
        if (InnerTubePlayer.notBlank(this.identity.visitorData())) {
            client.put("visitorData", this.identity.visitorData());
        }
        Json request = Json.object();
        request.set("context", Json.object().set("client", client));
        request.put("videoId", videoId);
        request.put("contentCheckOk", true);
        request.put("racyCheckOk", true);
        Json context = Json.object();
        if (this.identity.signatureTimestamp() > 0) {
            Json playback = Json.object();
            if (!"TVHTML5".equals(this.identity.name())) {
                playback.put("html5Preference", "HTML5_PREF_WANTS");
            }
            playback.put("signatureTimestamp", this.identity.signatureTimestamp());
            context.set("contentPlaybackContext", playback);
        }
        if (preview) {
            context.set("adPlaybackContext", Json.object().put("pyv", true));
        }
        if (this.identity.signatureTimestamp() > 0 || preview) {
            request.set("playbackContext", context);
        }
        if (InnerTubePlayer.notBlank(this.identity.poToken())) {
            request.set("serviceIntegrityDimensions", Json.object().put("poToken", this.identity.poToken()));
        }
        return request.toString();
    }

    static PlayerResponse parse(Json root) {
        Json playability = root.path("playabilityStatus");
        Json streaming = root.path("streamingData");
        Json details = root.path("videoDetails");
        String encodedConfig = root.path("playerConfig").path("mediaCommonConfig").path("mediaUstreamerRequestConfig").path("videoPlaybackUstreamerConfig").asText(null);
        byte[] ustreamerConfig = null;
        if (InnerTubePlayer.notBlank(encodedConfig)) {
            ustreamerConfig = Base64.getUrlDecoder().decode(InnerTubePlayer.pad(encodedConfig));
        }
        long durationMs = details.path("lengthSeconds").asLong(0L) * 1000L;
        boolean live = details.path("isLive").asBoolean(false);
        ArrayList<AudioFormat> audio = new ArrayList<AudioFormat>();
        ArrayList<AudioFormat> video = new ArrayList<AudioFormat>();
        for (Json format : streaming.path("adaptiveFormats")) {
            String mimeType = format.path("mimeType").asText("");
            boolean isAudio = mimeType.startsWith("audio/");
            if (!isAudio && !mimeType.startsWith("video/")) continue;
            (isAudio ? audio : video).add(new AudioFormat(format.path("itag").asInt(), format.path("lastModified").asLong(0L), mimeType, format.path("xtags").asText(null), format.path("contentLength").asLong(0L), format.path("bitrate").asInt(0), format.path("approxDurationMs").asLong(0L), format.path("url").asText(null), InnerTubePlayer.isMainTrack(format)));
        }
        return new PlayerResponse(playability.path("status").asText(null), playability.path("reason").asText(null), InnerTubePlayer.textOf(playability.path("errorScreen").path("playerErrorMessageRenderer").path("subreason")), details.path("title").asText(null), details.path("author").asText(null), durationMs, live, streaming.path("serverAbrStreamingUrl").asText(null), ustreamerConfig, audio, video, playability.path("playableInEmbed").asBoolean(true));
    }

    private static boolean isMainTrack(Json format) {
        if (format.path("isDrc").asBoolean(false)) {
            return false;
        }
        Json track = format.path("audioTrack");
        return track.isMissingNode() || track.path("audioIsDefault").asBoolean(false);
    }

    private static String textOf(Json node) {
        if (node.isMissingNode()) {
            return null;
        }
        String simple = node.path("simpleText").asText(null);
        if (InnerTubePlayer.notBlank(simple)) {
            return simple;
        }
        StringBuilder joined = new StringBuilder();
        for (Json run : node.path("runs")) {
            joined.append(run.path("text").asText(""));
        }
        return joined.length() == 0 ? null : joined.toString();
    }

    private static String pad(String value) {
        int remainder = value.length() % 4;
        return remainder == 0 ? value : value + "=".repeat(4 - remainder);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    public record ClientIdentity(String name, int nameId, String version, String osName, String osVersion, String userAgent, String deviceMake, String deviceModel, String poToken, String visitorData, String oauthToken, int signatureTimestamp) {
        public static ClientIdentity web(String version, String userAgent, String poToken, String visitorData, String oauthToken, int signatureTimestamp) {
            return new ClientIdentity("WEB", 1, version, "Windows", "10.0", userAgent, null, null, poToken, visitorData, oauthToken, signatureTimestamp);
        }

        public static ClientIdentity visionOs(String visitorData) {
            return new ClientIdentity("VISIONOS", 101, InnerTubePlayer.VISION_VERSION, "visionOS", InnerTubePlayer.VISION_OS_VERSION, InnerTubePlayer.VISION_USER_AGENT, "Apple", "RealityDevice17,1", null, visitorData, null, 0);
        }
    }

    public record PlayerResponse(String playabilityStatus, String playabilityReason, String playabilitySubreason, String title, String author, long durationMs, boolean live, String serverAbrStreamingUrl, byte[] ustreamerConfig, List<AudioFormat> audioFormats, List<AudioFormat> videoFormats, boolean playableInEmbed) {
        public Optional<AudioFormat> cheapestVideo() {
            return this.videoFormats.stream().min(Comparator.comparingInt(AudioFormat::bitrate));
        }

        public boolean isPlayable() {
            return this.playabilityStatus == null || "OK".equals(this.playabilityStatus);
        }

        public boolean isSabrOnly() {
            return !this.audioFormats.isEmpty() && this.audioFormats.stream().noneMatch(AudioFormat::hasDirectUrl);
        }

        public Optional<AudioFormat> bestAudio() {
            return this.audioFormats.stream().max(Comparator.comparing(AudioFormat::mainTrack).thenComparing(AudioFormat::isOpus).thenComparingInt(AudioFormat::bitrate));
        }

        public Optional<AudioFormat> bestLiveAudio() {
            return this.audioFormats.stream().filter(AudioFormat::hasDirectUrl).filter(format -> format.mimeType() != null && format.mimeType().startsWith("audio/mp4")).max(Comparator.comparing(AudioFormat::mainTrack).thenComparingInt(AudioFormat::bitrate));
        }
    }

    public record AudioFormat(int itag, long lastModified, String mimeType, String xtags, long contentLength, int bitrate, long durationMs, String directUrl, boolean mainTrack) {
        public boolean isOpus() {
            return this.mimeType != null && this.mimeType.contains("opus");
        }

        public boolean hasDirectUrl() {
            return this.directUrl != null && !this.directUrl.isEmpty();
        }

        public SabrMessages.FormatId formatId() {
            return new SabrMessages.FormatId(this.itag, this.lastModified, this.xtags);
        }
    }
}

