/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.player;

import dev.valkdz.cdisc.audio.player.AudioSourceManager;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.AudioTrackInfo;
import dev.valkdz.cdisc.audio.player.LoadException;
import dev.valkdz.cdisc.audio.player.Playback;

public class LazyTrack
extends AudioTrack {
    private final AudioSourceManager sourceManager;
    private final Resolver resolver;

    public LazyTrack(AudioTrackInfo trackInfo, AudioSourceManager sourceManager, Resolver resolver) {
        super(trackInfo);
        this.sourceManager = sourceManager;
        this.resolver = resolver;
    }

    @Override
    public void process(Playback playback) throws Exception {
        AudioTrack resolved = this.resolver.resolve(this.trackInfo);
        if (resolved == null) {
            throw new LoadException("Nothing could be found to play \"" + this.trackInfo.title + "\"");
        }
        resolved.process(playback);
    }

    @Override
    public AudioSourceManager getSourceManager() {
        return this.sourceManager;
    }

    @Override
    protected AudioTrack makeShallowClone() {
        return new LazyTrack(this.trackInfo, this.sourceManager, this.resolver);
    }

    public static interface Resolver {
        public AudioTrack resolve(AudioTrackInfo var1) throws Exception;
    }
}

