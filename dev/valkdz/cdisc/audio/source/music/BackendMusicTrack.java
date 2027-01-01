/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.music;

import dev.valkdz.cdisc.audio.player.AudioSourceManager;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.AudioTrackInfo;
import dev.valkdz.cdisc.audio.player.HttpAudioTrack;
import dev.valkdz.cdisc.audio.player.HttpStream;
import dev.valkdz.cdisc.audio.player.Playback;
import dev.valkdz.cdisc.audio.source.hls.HlsVodAudioTrack;
import dev.valkdz.cdisc.audio.source.music.BackendMusicSourceManager;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.Locale;

public final class BackendMusicTrack
extends AudioTrack {
    private static final long FRESH_MS = 300000L;
    private static final Duration DIRECT_ANSWER = Duration.ofSeconds(4L);
    private final BackendMusicSourceManager sourceManager;
    private final BackendMusicSourceManager.Stream stream;
    private final String proxyUrl;
    private final long resolvedAt;

    BackendMusicTrack(AudioTrackInfo trackInfo, BackendMusicSourceManager sourceManager, BackendMusicSourceManager.Stream stream, String proxyUrl) {
        this(trackInfo, sourceManager, stream, proxyUrl, System.currentTimeMillis());
    }

    private BackendMusicTrack(AudioTrackInfo trackInfo, BackendMusicSourceManager sourceManager, BackendMusicSourceManager.Stream stream, String proxyUrl, long resolvedAt) {
        super(trackInfo);
        this.sourceManager = sourceManager;
        this.stream = stream;
        this.proxyUrl = proxyUrl;
        this.resolvedAt = resolvedAt;
    }

    @Override
    public void process(Playback playback) throws Exception {
        if (this.proxyUrl != null && this.sourceManager.directBlocked() && this.playProxied(playback)) {
            return;
        }
        BackendMusicSourceManager.Stream fresh = this.freshStream();
        if (fresh.hls()) {
            new HlsVodAudioTrack(this.trackInfo, this.sourceManager, fresh.url(), fresh.mimeType()).process(playback);
            return;
        }
        String proxy = fresh.proxyUrl();
        if (proxy == null) {
            new HttpAudioTrack(this.trackInfo, this.sourceManager, fresh.url(), fresh.mimeType()).process(playback);
            return;
        }
        if (this.sourceManager.directBlocked()) {
            playback.decode(new HttpStream(proxy, -1L, new String[0]), fresh.mimeType());
            return;
        }
        HttpStream direct = playback.register(new HttpStream(fresh.url(), -1L, new String[0]).firstAnswerWithin(DIRECT_ANSWER));
        try {
            direct.contentType();
        }
        catch (IOException e) {
            if (playback.stopped()) {
                throw e;
            }
            direct.close();
            this.sourceManager.blockDirect(e);
            playback.decode(new HttpStream(proxy, -1L, new String[0]), fresh.mimeType());
            return;
        }
        playback.decode(direct, fresh.mimeType());
    }

    private boolean playProxied(Playback playback) throws Exception {
        String type;
        HttpStream proxied = playback.register(new HttpStream(this.proxyUrl, -1L, new String[0]));
        try {
            type = proxied.contentType();
        }
        catch (IOException e) {
            if (playback.stopped()) {
                throw e;
            }
            proxied.close();
            return false;
        }
        if (type != null && type.toLowerCase(Locale.ROOT).contains("mpegurl")) {
            proxied.close();
            return false;
        }
        playback.decode(proxied, type);
        return true;
    }

    private BackendMusicSourceManager.Stream freshStream() {
        if (this.stream != null && System.currentTimeMillis() - this.resolvedAt <= 300000L) {
            return this.stream;
        }
        return this.sourceManager.resolve(this.trackInfo.uri);
    }

    public Download openForDownload() throws IOException {
        BackendMusicSourceManager.Stream fresh = this.freshStream();
        if (fresh.hls()) {
            return new Download(null, "audio/mpeg", HlsVodAudioTrack.openWhole(fresh.url()));
        }
        boolean viaProxy = fresh.proxyUrl() != null && this.sourceManager.directBlocked();
        return new Download(viaProxy ? fresh.proxyUrl() : fresh.url(), fresh.mimeType(), null);
    }

    @Override
    public AudioSourceManager getSourceManager() {
        return this.sourceManager;
    }

    @Override
    protected AudioTrack makeShallowClone() {
        return new BackendMusicTrack(this.trackInfo, this.sourceManager, this.stream, this.proxyUrl, this.resolvedAt);
    }

    public record Download(String url, String mimeType, InputStream hls) {
    }
}

