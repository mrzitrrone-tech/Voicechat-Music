/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.player;

import dev.valkdz.cdisc.audio.player.AudioItem;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import java.util.List;

public final class AudioPlaylist
implements AudioItem {
    private final String name;
    private final List<AudioTrack> tracks;
    private final AudioTrack selected;
    private final boolean searchResult;

    public AudioPlaylist(String name, List<AudioTrack> tracks, AudioTrack selected, boolean searchResult) {
        this.name = name;
        this.tracks = tracks;
        this.selected = selected;
        this.searchResult = searchResult;
    }

    public String getName() {
        return this.name;
    }

    public List<AudioTrack> getTracks() {
        return this.tracks;
    }

    public AudioTrack getSelectedTrack() {
        return this.selected;
    }

    public boolean isSearchResult() {
        return this.searchResult;
    }
}

