/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.block.Block
 */
package dev.valkdz.cdisc.feature.broadcast;

import dev.valkdz.cdisc.feature.broadcast.MicColor;
import dev.valkdz.cdisc.feature.broadcast.Microphone;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.bukkit.block.Block;

public final class BroadcastStation {
    public static final int MAX_MICS = 6;
    private final Block jukebox;
    private final String name;
    private final UUID host;
    private final String hostName;
    private final List<Microphone> mics = new CopyOnWriteArrayList<Microphone>();
    private volatile List<UUID> anchorIds = List.of();

    public BroadcastStation(Block jukebox, String name, UUID host, String hostName) {
        this.jukebox = jukebox;
        this.name = name;
        this.host = host;
        this.hostName = hostName;
    }

    public Block jukebox() {
        return this.jukebox;
    }

    public String name() {
        return this.name;
    }

    public UUID host() {
        return this.host;
    }

    public String hostName() {
        return this.hostName;
    }

    public List<Microphone> mics() {
        return this.mics;
    }

    public Microphone mic(UUID id) {
        for (Microphone mic : this.mics) {
            if (!mic.id().equals(id)) continue;
            return mic;
        }
        return null;
    }

    public boolean full() {
        return this.mics.size() >= 6;
    }

    public MicColor freeColor() {
        EnumSet<MicColor> free = EnumSet.allOf(MicColor.class);
        for (Microphone mic : this.mics) {
            free.remove((Object)mic.color());
        }
        return free.isEmpty() ? null : (MicColor)((Object)free.iterator().next());
    }

    List<UUID> anchorIds() {
        return this.anchorIds;
    }

    void setAnchorIds(List<UUID> ids) {
        this.anchorIds = List.copyOf(ids);
    }
}

