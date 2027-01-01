/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.block.Block
 */
package dev.valkdz.cdisc.api;

import dev.valkdz.cdisc.api.NowPlaying;
import dev.valkdz.cdisc.api.QueueControl;
import java.util.Optional;
import org.bukkit.block.Block;

public interface JukeboxControl {
    public Block block();

    public boolean isActive();

    public boolean isPaused();

    public Optional<NowPlaying> nowPlaying();

    public int queueSize();

    public QueueControl queue();

    public void play(String var1);

    public void resumeQueue();

    public void stop();

    public void pause();

    public void resume();

    public void skip();

    public void previous();

    public void seek(long var1);

    public Repeat repeat();

    public void repeat(Repeat var1);

    public boolean shuffle();

    public void shuffle(boolean var1);

    public int volume();

    public void volume(int var1);

    public static enum Repeat {
        OFF,
        QUEUE,
        TRACK;

    }
}

