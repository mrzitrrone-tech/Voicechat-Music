/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.player;

import dev.valkdz.cdisc.audio.player.AudioSourceManager;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.AudioTrackInfo;
import dev.valkdz.cdisc.audio.player.Http;
import dev.valkdz.cdisc.audio.player.HttpStream;
import dev.valkdz.cdisc.audio.player.Playback;
import java.util.concurrent.Callable;

public class HttpAudioTrack
extends AudioTrack {
    private static final long GOOGLEVIDEO_CHUNK = 0x800000L;
    private final AudioSourceManager sourceManager;
    private final String url;
    private final String mimeType;
    private final long contentLength;
    private final Callable<String> refresh;
    private final Http.Guard guard;
    private final String[] headers;

    public HttpAudioTrack(AudioTrackInfo trackInfo, AudioSourceManager sourceManager, String url, String mimeType) {
        this(trackInfo, sourceManager, url, mimeType, -1L, null, null, new String[0]);
    }

    public HttpAudioTrack(AudioTrackInfo trackInfo, AudioSourceManager sourceManager, String url, String mimeType, long contentLength, Callable<String> refresh, Http.Guard guard, String ... headers) {
        super(trackInfo);
        this.sourceManager = sourceManager;
        this.url = url;
        this.mimeType = mimeType;
        this.contentLength = contentLength > 0L ? contentLength : HttpAudioTrack.contentLengthOf(url);
        this.refresh = refresh;
        this.guard = guard;
        this.headers = headers;
    }

    public static long contentLengthOf(String url) {
        if (url == null || !url.contains(".googlevideo.com/")) {
            return -1L;
        }
        int query = url.indexOf(63);
        if (query < 0) {
            return -1L;
        }
        for (String pair : url.substring(query + 1).split("&")) {
            if (!pair.startsWith("clen=")) continue;
            try {
                return Long.parseLong(pair.substring(5));
            }
            catch (NumberFormatException e) {
                return -1L;
            }
        }
        return -1L;
    }

    @Override
    public void process(Playback playback) throws Exception {
        playback.decode(this.stream(), this.mimeType);
    }

    protected HttpStream stream() {
        long chunk = this.url.contains(".googlevideo.com/") && this.contentLength > 0L ? 0x800000L : 0L;
        return new HttpStream(this.url, this.contentLength, chunk, this.refresh, this.headers).guard(this.guard);
    }

    public String url() {
        return this.url;
    }

    public String mimeType() {
        return this.mimeType;
    }

    @Override
    public AudioSourceManager getSourceManager() {
        return this.sourceManager;
    }

    @Override
    protected AudioTrack makeShallowClone() {
        return new HttpAudioTrack(this.trackInfo, this.sourceManager, this.url, this.mimeType, this.contentLength, this.refresh, this.guard, this.headers);
    }
}

