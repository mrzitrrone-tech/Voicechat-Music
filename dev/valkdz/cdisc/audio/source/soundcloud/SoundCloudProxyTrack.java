/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.soundcloud;

import dev.valkdz.cdisc.audio.player.AudioSourceManager;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.AudioTrackInfo;
import dev.valkdz.cdisc.audio.player.HttpStream;
import dev.valkdz.cdisc.audio.player.LoadException;
import dev.valkdz.cdisc.audio.player.Playback;
import dev.valkdz.cdisc.audio.source.soundcloud.SoundCloudProxySourceManager;

public final class SoundCloudProxyTrack
extends AudioTrack {
    private static final long FRESH_MS = 300000L;
    private final SoundCloudProxySourceManager sourceManager;
    private final String streamUrl;
    private final String mimeType;
    private final long resolvedAt = System.currentTimeMillis();

    SoundCloudProxyTrack(AudioTrackInfo trackInfo, SoundCloudProxySourceManager sourceManager, String streamUrl, String mimeType) {
        super(trackInfo);
        this.sourceManager = sourceManager;
        this.streamUrl = streamUrl;
        this.mimeType = mimeType;
    }

    @Override
    public void process(Playback playback) throws Exception {
        String url = this.streamUrl;
        String mime = this.mimeType;
        if (url == null || System.currentTimeMillis() - this.resolvedAt > 300000L) {
            SoundCloudProxySourceManager.Resolved fresh = this.sourceManager.resolve(this.trackInfo.identifier);
            if (fresh == null) {
                throw new LoadException("This SoundCloud link is not a track");
            }
            url = fresh.streamUrl();
            mime = fresh.mimeType();
        }
        playback.decode(new HttpStream(url, -1L, new String[0]), mime);
    }

    @Override
    public AudioSourceManager getSourceManager() {
        return this.sourceManager;
    }

    @Override
    protected AudioTrack makeShallowClone() {
        return new SoundCloudProxyTrack(this.trackInfo, this.sourceManager, this.streamUrl, this.mimeType);
    }
}

