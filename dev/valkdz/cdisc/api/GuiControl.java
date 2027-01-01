/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.block.Block
 *  org.bukkit.entity.Player
 */
package dev.valkdz.cdisc.api;

import org.bukkit.block.Block;
import org.bukkit.entity.Player;

public interface GuiControl {
    public void open(Player var1, Screen var2, Block var3);

    public void open(Player var1, Screen var2);

    public void openPlaylist(Player var1, String var2);

    public boolean isOpen(Player var1);

    public void close(Player var1);

    public void closeAll(Block var1);

    public static enum Screen {
        PLAYER(true),
        ADVANCED(true),
        QUEUE(true),
        SPEAKERS(true),
        BROADCAST(true),
        LYRICS_LOOK(false),
        SETTINGS(false);

        private final boolean needsJukebox;

        private Screen(boolean needsJukebox) {
            this.needsJukebox = needsJukebox;
        }

        public boolean needsJukebox() {
            return this.needsJukebox;
        }
    }
}

