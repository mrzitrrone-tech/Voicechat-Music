/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.twitch;

import dev.valkdz.cdisc.audio.player.AudioSourceManager;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.AudioTrackInfo;
import dev.valkdz.cdisc.audio.player.Playback;
import dev.valkdz.cdisc.audio.source.hls.HlsStream;
import dev.valkdz.cdisc.audio.source.twitch.TwitchSourceManager;

public final class TwitchStreamTrack
extends AudioTrack {
    private final TwitchSourceManager sourceManager;
    private final String channelName;

    public TwitchStreamTrack(AudioTrackInfo trackInfo, TwitchSourceManager sourceManager, String channelName) {
        super(trackInfo);
        this.sourceManager = sourceManager;
        this.channelName = channelName;
    }

    @Override
    public void process(Playback playback) throws Exception {
        String playlist = this.sourceManager.mediaPlaylist(this.channelName);
        playback.decode(HlsStream.live(playlist, () -> this.sourceManager.mediaPlaylist(this.channelName), null, new String[0]), null);
    }

    @Override
    public AudioSourceManager getSourceManager() {
        return this.sourceManager;
    }

    @Override
    protected AudioTrack makeShallowClone() {
        return new TwitchStreamTrack(this.trackInfo, this.sourceManager, this.channelName);
    }
}

