/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.tiktok;

import dev.valkdz.cdisc.audio.player.AudioSourceManager;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.AudioTrackInfo;
import dev.valkdz.cdisc.audio.player.HttpStream;
import dev.valkdz.cdisc.audio.player.Playback;
import dev.valkdz.cdisc.audio.source.tiktok.TikTokItem;
import dev.valkdz.cdisc.audio.source.tiktok.TikTokSourceManager;

public final class TikTokAudioTrack
extends AudioTrack {
    private final TikTokSourceManager sourceManager;

    public TikTokAudioTrack(AudioTrackInfo trackInfo, TikTokSourceManager sourceManager) {
        super(trackInfo);
        this.sourceManager = sourceManager;
    }

    @Override
    public void process(Playback playback) throws Exception {
        TikTokItem item = this.sourceManager.reader().read(this.trackInfo.identifier);
        playback.decode(new HttpStream(item.mediaUrl(), -1L, "User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/139.0.0.0 Safari/537.36"), item.mimeType());
    }

    @Override
    public AudioSourceManager getSourceManager() {
        return this.sourceManager;
    }

    @Override
    protected AudioTrack makeShallowClone() {
        return new TikTokAudioTrack(this.trackInfo, this.sourceManager);
    }
}

