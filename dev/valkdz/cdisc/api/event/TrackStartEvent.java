/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.block.Block
 *  org.bukkit.event.Event
 *  org.bukkit.event.HandlerList
 */
package dev.valkdz.cdisc.api.event;

import org.bukkit.block.Block;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

public class TrackStartEvent
extends Event {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Block jukebox;
    private final String title;
    private final String author;
    private final String uri;
    private final long durationMs;
    private final boolean live;
    private final String source;
    private final Cause cause;

    public TrackStartEvent(Block jukebox, String title, String author, String uri, long durationMs, boolean live, String source, Cause cause) {
        this.jukebox = jukebox;
        this.title = title;
        this.author = author;
        this.uri = uri;
        this.durationMs = durationMs;
        this.live = live;
        this.source = source;
        this.cause = cause;
    }

    public Block getJukebox() {
        return this.jukebox;
    }

    public String getTitle() {
        return this.title;
    }

    public String getAuthor() {
        return this.author;
    }

    public String getUri() {
        return this.uri;
    }

    public long getDurationMs() {
        return this.durationMs;
    }

    public boolean isLive() {
        return this.live;
    }

    public String getSource() {
        return this.source;
    }

    public Cause getCause() {
        return this.cause;
    }

    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }

    public static enum Cause {
        DISC,
        QUEUE,
        CROSSFADE,
        REPEAT;

    }
}

