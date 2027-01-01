/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.feature.lyrics;

import dev.valkdz.cdisc.feature.lyrics.LyricsQuery;
import dev.valkdz.cdisc.feature.lyrics.SyncedLyrics;

public interface LyricsProvider {
    public String id();

    public SyncedLyrics fetch(LyricsQuery var1) throws Exception;
}

