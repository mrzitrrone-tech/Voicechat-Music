/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.feature.broadcast;

import dev.valkdz.cdisc.audio.player.AudioSourceManager;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.AudioTrackInfo;
import dev.valkdz.cdisc.audio.player.Playback;
import java.util.Locale;

public final class BroadcastTrack
extends AudioTrack {
    public static final String PREFIX = "broadcast:";
    public static final int MAX_NAME = 32;
    private static final AudioSourceManager SOURCE = AudioSourceManager.named("broadcast");

    public BroadcastTrack(String address, String title, String author) {
        this(new AudioTrackInfo(title != null ? title : BroadcastTrack.nameOf(address), author != null ? author : "", Long.MAX_VALUE, address, true, address));
    }

    private BroadcastTrack(AudioTrackInfo info) {
        super(info);
    }

    public static boolean isAddress(String query) {
        return query != null && query.trim().toLowerCase(Locale.ROOT).startsWith(PREFIX);
    }

    public static String nameOf(String address) {
        if (!BroadcastTrack.isAddress(address)) {
            return null;
        }
        String name = address.trim().substring(PREFIX.length()).replace("&", "").replace("\u00a7", "").trim();
        return name.isEmpty() || name.length() > 32 ? null : name;
    }

    @Override
    public void process(Playback playback) throws Exception {
        playback.idle();
    }

    @Override
    public boolean isSeekable() {
        return false;
    }

    @Override
    public AudioSourceManager getSourceManager() {
        return SOURCE;
    }

    @Override
    protected AudioTrack makeShallowClone() {
        return new BroadcastTrack(this.getInfo());
    }
}

