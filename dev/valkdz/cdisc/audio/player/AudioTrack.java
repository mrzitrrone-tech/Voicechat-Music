/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.player;

import dev.valkdz.cdisc.audio.player.AudioItem;
import dev.valkdz.cdisc.audio.player.AudioSourceManager;
import dev.valkdz.cdisc.audio.player.AudioTrackInfo;
import dev.valkdz.cdisc.audio.player.Playback;
import dev.valkdz.cdisc.audio.player.TrackExecutor;

public abstract class AudioTrack
implements AudioItem {
    protected final AudioTrackInfo trackInfo;
    private volatile Object userData;
    private volatile long startPosition;
    private volatile TrackExecutor executor;

    protected AudioTrack(AudioTrackInfo trackInfo) {
        this.trackInfo = trackInfo;
    }

    public AudioTrackInfo getInfo() {
        return this.trackInfo;
    }

    public String getIdentifier() {
        return this.trackInfo.identifier;
    }

    public long getDuration() {
        return this.trackInfo.length;
    }

    public boolean isSeekable() {
        return !this.trackInfo.isStream;
    }

    public long getPosition() {
        TrackExecutor running = this.executor;
        return running != null ? running.position() : this.startPosition;
    }

    public void setPosition(long positionMs) {
        if (!this.isSeekable()) {
            return;
        }
        TrackExecutor running = this.executor;
        if (running != null) {
            running.seek(Math.max(0L, positionMs));
        } else {
            this.startPosition = Math.max(0L, positionMs);
        }
    }

    long startPosition() {
        return this.startPosition;
    }

    void bind(TrackExecutor executor) {
        this.executor = executor;
    }

    public Object getUserData() {
        return this.userData;
    }

    public void setUserData(Object userData) {
        this.userData = userData;
    }

    public AudioSourceManager getSourceManager() {
        return null;
    }

    public AudioTrack makeClone() {
        AudioTrack clone = this.makeShallowClone();
        clone.userData = this.userData;
        return clone;
    }

    protected abstract AudioTrack makeShallowClone();

    public abstract void process(Playback var1) throws Exception;
}

