/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.block.Block
 */
package dev.valkdz.cdisc.api;

import org.bukkit.block.Block;

public record NowPlaying(Block jukebox, String title, String author, String uri, long positionMs, long durationMs, boolean paused, boolean live) {
}

