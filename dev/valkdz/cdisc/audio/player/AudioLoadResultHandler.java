/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.player;

import dev.valkdz.cdisc.audio.player.AudioPlaylist;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.LoadException;

public interface AudioLoadResultHandler {
    public void trackLoaded(AudioTrack var1);

    public void playlistLoaded(AudioPlaylist var1);

    public void noMatches();

    public void loadFailed(LoadException var1);
}

