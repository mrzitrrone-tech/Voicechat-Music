/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.spotify;

import dev.valkdz.cdisc.audio.player.AudioSourceManager;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.AudioTrackInfo;
import dev.valkdz.cdisc.audio.player.LazyTrack;
import dev.valkdz.cdisc.audio.source.spotify.SpotifyBridge;

public final class SpotifyEntryTrack
extends LazyTrack {
    private static final AudioSourceManager SOURCE = AudioSourceManager.named("spotify");
    private final LazyTrack.Resolver resolver;

    public SpotifyEntryTrack(SpotifyBridge.Entry entry, LazyTrack.Resolver resolver) {
        this(new AudioTrackInfo(entry.title(), entry.artist(), entry.durationMs(), entry.trackId(), false, entry.spotifyUrl()), resolver);
    }

    private SpotifyEntryTrack(AudioTrackInfo info, LazyTrack.Resolver resolver) {
        super(info, SOURCE, resolver);
        this.resolver = resolver;
    }

    @Override
    protected AudioTrack makeShallowClone() {
        return new SpotifyEntryTrack(this.trackInfo, this.resolver);
    }
}

