/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.block.Block
 *  org.bukkit.entity.Player
 */
package dev.valkdz.cdisc.gui;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

public final class JukeboxViewers {
    private final Map<Block, UUID> holders = new ConcurrentHashMap<Block, UUID>();

    public boolean heldByOther(Block block, Player player) {
        UUID holder = this.holders.get(block);
        if (holder == null || holder.equals(player.getUniqueId())) {
            return false;
        }
        Player other = Bukkit.getPlayer((UUID)holder);
        return other != null && other.isOnline();
    }

    public boolean isClaimed(Block block) {
        UUID holder = this.holders.get(block);
        if (holder == null) {
            return false;
        }
        Player player = Bukkit.getPlayer((UUID)holder);
        return player != null && player.isOnline();
    }

    public void claim(Block block, Player player) {
        this.holders.put(block, player.getUniqueId());
    }

    public void release(Block block, Player player) {
        this.holders.remove(block, player.getUniqueId());
    }

    public void clear(Block block) {
        this.holders.remove(block);
    }
}

