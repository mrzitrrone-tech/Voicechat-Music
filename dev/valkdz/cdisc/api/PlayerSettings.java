/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.entity.Player
 */
package dev.valkdz.cdisc.api;

import java.util.List;
import org.bukkit.entity.Player;

public interface PlayerSettings {
    public Player player();

    public String lyrics();

    public void lyrics(String var1);

    public List<String> lyricsModes();

    public boolean trackMessages();

    public void trackMessages(boolean var1);

    public boolean lyricsScoreboard();

    public void lyricsScoreboard(boolean var1);
}

