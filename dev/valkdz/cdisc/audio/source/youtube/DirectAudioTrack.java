/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.youtube;

import dev.valkdz.cdisc.audio.player.AudioSourceManager;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.AudioTrackInfo;
import dev.valkdz.cdisc.audio.player.HttpAudioTrack;
import dev.valkdz.cdisc.audio.player.HttpStream;
import dev.valkdz.cdisc.audio.player.Playback;
import dev.valkdz.cdisc.audio.source.youtube.PrerollStream;
import java.util.concurrent.Callable;

public final class DirectAudioTrack
extends HttpAudioTrack {
    private static final long PREVIEW_CHUNK = 262144L;
    private final AudioSourceManager sourceManager;
    private final String url;
    private final String mimeType;
    private final long contentLength;
    private final Callable<String> refresh;
    private final String previewUrl;
    private final long usableAt;

    public DirectAudioTrack(AudioTrackInfo trackInfo, AudioSourceManager sourceManager, String url, String mimeType, long contentLength, Callable<String> refresh) {
        this(trackInfo, sourceManager, url, mimeType, contentLength, refresh, null, 0L);
    }

    DirectAudioTrack(AudioTrackInfo trackInfo, AudioSourceManager sourceManager, String url, String mimeType, long contentLength, Callable<String> refresh, String previewUrl, long usableAt) {
        super(trackInfo, sourceManager, url, mimeType, contentLength, refresh, null, new String[0]);
        this.sourceManager = sourceManager;
        this.url = url;
        this.mimeType = mimeType;
        this.contentLength = contentLength;
        this.refresh = refresh;
        this.previewUrl = previewUrl;
        this.usableAt = usableAt;
    }

    @Override
    public void process(Playback playback) throws Exception {
        if (this.previewUrl == null || System.currentTimeMillis() >= this.usableAt) {
            super.process(playback);
            return;
        }
        HttpStream preview = new HttpStream(this.previewUrl, this.contentLength, 262144L, null, new String[0]);
        playback.decode(new PrerollStream(preview, this.stream(), this.usableAt), this.mimeType);
    }

    @Override
    protected AudioTrack makeShallowClone() {
        return new DirectAudioTrack(this.trackInfo, this.sourceManager, this.url, this.mimeType, this.contentLength, this.refresh, this.previewUrl, this.usableAt);
    }
}

