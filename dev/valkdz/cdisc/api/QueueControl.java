/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.block.Block
 */
package dev.valkdz.cdisc.api;

import dev.valkdz.cdisc.api.QueueEntry;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.bukkit.block.Block;

public interface QueueControl {
    public Block block();

    public int capacity();

    public int size();

    public List<QueueEntry> entries();

    public Optional<QueueEntry> entry(int var1);

    public int currentSlot();

    public boolean addsRealDiscs();

    public CompletableFuture<List<QueueEntry>> add(String var1);

    public CompletableFuture<List<QueueEntry>> add(String var1, String var2, String var3);

    public CompletableFuture<Boolean> remove(int var1);

    public CompletableFuture<Boolean> move(int var1, int var2);

    public CompletableFuture<Integer> clear();

    public void play(int var1);

    public AfterPlay afterPlay();

    public void afterPlay(AfterPlay var1);

    public boolean crossfade();

    public void crossfade(boolean var1);

    public static enum AfterPlay {
        KEEP,
        EJECT,
        MOVE_TO_END;

    }
}

