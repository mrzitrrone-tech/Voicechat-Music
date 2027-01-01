/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.api;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.api.PlayerSettings;
import dev.valkdz.cdisc.config.PlayerPrefs;
import dev.valkdz.cdisc.feature.lyrics.LyricsMode;
import dev.valkdz.cdisc.feature.lyrics.LyricsPrefs;
import dev.valkdz.cdisc.util.Tasks;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

final class ApiPlayer
implements PlayerSettings {
    private final Main plugin;
    private final Player player;

    ApiPlayer(Main plugin, Player player) {
        this.plugin = plugin;
        this.player = player;
    }

    private void onPlayer(Runnable work) {
        Main cdisc = Main.getInstance();
        if (cdisc == null || !cdisc.isEnabled()) {
            throw new IllegalStateException("CDisc is not enabled");
        }
        Tasks.onEntity((Plugin)this.plugin, (Entity)this.player, work);
    }

    @Override
    public Player player() {
        return this.player;
    }

    @Override
    public String lyrics() {
        return LyricsPrefs.mode(this.player).key();
    }

    @Override
    public void lyrics(String mode) {
        LyricsMode chosen = null;
        for (LyricsMode candidate : LyricsMode.values()) {
            if (!candidate.key().equalsIgnoreCase(mode == null ? "" : mode.trim())) continue;
            chosen = candidate;
        }
        if (chosen == null) {
            throw new IllegalArgumentException("unknown lyrics mode " + mode + "; use one of " + String.valueOf(this.lyricsModes()));
        }
        LyricsMode picked = chosen;
        this.onPlayer(() -> this.plugin.getPlayerActions().chooseLyrics(this.player, picked));
    }

    @Override
    public List<String> lyricsModes() {
        ArrayList<String> out = new ArrayList<String>();
        for (LyricsMode mode : LyricsMode.values()) {
            out.add(mode.key().toLowerCase(Locale.ROOT));
        }
        return out;
    }

    @Override
    public boolean trackMessages() {
        return PlayerPrefs.showsTrackMessages(this.player);
    }

    @Override
    public void trackMessages(boolean on) {
        this.onPlayer(() -> PlayerPrefs.setTrackMessages(this.player, on));
    }

    @Override
    public boolean lyricsScoreboard() {
        return PlayerPrefs.showsLyricsScoreboard(this.player);
    }

    @Override
    public void lyricsScoreboard(boolean on) {
        this.onPlayer(() -> PlayerPrefs.setLyricsScoreboard(this.player, on));
    }
}

