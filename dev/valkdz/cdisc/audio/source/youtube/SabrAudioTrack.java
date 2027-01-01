/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 */
package dev.valkdz.cdisc.audio.source.youtube;

import dev.valkdz.cdisc.audio.player.AudioSourceManager;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.AudioTrackInfo;
import dev.valkdz.cdisc.audio.player.Playback;
import dev.valkdz.cdisc.audio.source.youtube.PoTokenService;
import dev.valkdz.cdisc.audio.source.youtube.SabrSeekableInputStream;
import java.util.function.Supplier;
import org.bukkit.Bukkit;

public final class SabrAudioTrack
extends AudioTrack {
    private final AudioSourceManager sourceManager;
    private final Supplier<SabrSeekableInputStream> streamOpener;
    private final String mimeType;

    public SabrAudioTrack(AudioTrackInfo trackInfo, AudioSourceManager sourceManager, String mimeType, Supplier<SabrSeekableInputStream> streamOpener) {
        super(trackInfo);
        this.sourceManager = sourceManager;
        this.mimeType = mimeType;
        this.streamOpener = streamOpener;
    }

    @Override
    public void process(Playback playback) throws Exception {
        try (SabrSeekableInputStream stream = this.streamOpener.get();){
            playback.decode(stream, this.mimeType);
            String truncation = stream.truncation();
            if (truncation != null) {
                Bukkit.getLogger().warning("[CDisc] " + truncation);
            }
            if (stream.notAttested()) {
                PoTokenService.reportNotAttested();
            }
        }
    }

    public SabrSeekableInputStream openStream() {
        return this.streamOpener.get();
    }

    public String mimeType() {
        return this.mimeType;
    }

    @Override
    public AudioSourceManager getSourceManager() {
        return this.sourceManager;
    }

    @Override
    protected AudioTrack makeShallowClone() {
        return new SabrAudioTrack(this.trackInfo, this.sourceManager, this.mimeType, this.streamOpener);
    }
}

