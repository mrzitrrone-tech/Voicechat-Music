/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.player;

import dev.valkdz.cdisc.audio.player.AudioPlayer;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.AudioTrackEndReason;
import dev.valkdz.cdisc.audio.player.LoadException;

public abstract class AudioEventAdapter {
    public void onTrackStart(AudioPlayer player, AudioTrack track) {
    }

    public void onTrackEnd(AudioPlayer player, AudioTrack track, AudioTrackEndReason reason) {
    }

    public void onTrackException(AudioPlayer player, AudioTrack track, LoadException exception) {
    }

    public void onTrackStuck(AudioPlayer player, AudioTrack track, long thresholdMs) {
    }
}

