/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.soundcloud;

import dev.valkdz.cdisc.audio.player.AudioSourceManager;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.AudioTrackInfo;
import dev.valkdz.cdisc.audio.player.HttpStream;
import dev.valkdz.cdisc.audio.player.Playback;
import dev.valkdz.cdisc.audio.source.hls.HlsPlaylist;
import dev.valkdz.cdisc.audio.source.hls.HlsStream;
import dev.valkdz.cdisc.audio.source.soundcloud.SoundCloudSourceManager;

public final class SoundCloudAudioTrack
extends AudioTrack {
    private final SoundCloudSourceManager sourceManager;
    private final String protocol;
    private final String mimeType;
    private final String authorization;

    SoundCloudAudioTrack(AudioTrackInfo trackInfo, SoundCloudSourceManager sourceManager, String protocol, String mimeType, String authorization) {
        super(trackInfo);
        this.sourceManager = sourceManager;
        this.protocol = protocol;
        this.mimeType = mimeType;
        this.authorization = authorization;
    }

    @Override
    public void process(Playback playback) throws Exception {
        String url = this.sourceManager.streamUrl(this.trackInfo.identifier, this.authorization);
        if ("hls".equals(this.protocol)) {
            HlsPlaylist playlist = HlsPlaylist.fetch(url, new String[0]);
            int index = playlist.indexAt(playback.startMs());
            playback.decode(new HlsStream(playlist, index), this.mimeType, playlist.segments().get(index).startMs());
            return;
        }
        playback.decode(new HttpStream(url, -1L, 0L, () -> this.sourceManager.streamUrl(this.trackInfo.identifier, this.authorization), new String[0]), this.mimeType);
    }

    @Override
    public AudioSourceManager getSourceManager() {
        return this.sourceManager;
    }

    @Override
    protected AudioTrack makeShallowClone() {
        return new SoundCloudAudioTrack(this.trackInfo, this.sourceManager, this.protocol, this.mimeType, this.authorization);
    }
}

