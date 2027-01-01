/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.Keyed
 *  org.bukkit.Material
 *  org.bukkit.NamespacedKey
 *  org.bukkit.Tag
 *  org.bukkit.block.Block
 *  org.bukkit.block.BlockFace
 *  org.bukkit.block.Container
 *  org.bukkit.block.data.BlockData
 *  org.bukkit.block.data.type.Chest
 *  org.bukkit.block.data.type.Chest$Type
 *  org.bukkit.inventory.ItemStack
 */
package dev.valkdz.cdisc.jukebox;

import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Chest;
import org.bukkit.inventory.ItemStack;

public final class ChestPlaylist {
    public static final long HOLD_PERIOD_TICKS = 100L;
    private static final Tag<Material> CONTAINERS = ChestPlaylist.lookup("blocks");
    private static final Tag<Material> CONTAINER_ITEMS = ChestPlaylist.lookup("items");

    private ChestPlaylist() {
    }

    private static Tag<Material> lookup(String registry) {
        try {
            return Bukkit.getTag((String)registry, (NamespacedKey)NamespacedKey.minecraft((String)"jukebox_containers"), Material.class);
        }
        catch (RuntimeException e) {
            return null;
        }
    }

    public static boolean supported() {
        return CONTAINERS != null;
    }

    public static boolean feeds(Block jukebox) {
        Chest chest;
        if (!ChestPlaylist.coveredByChest(jukebox)) {
            return false;
        }
        Block above = jukebox.getRelative(BlockFace.UP);
        BlockData blockData = above.getBlockData();
        if (blockData instanceof Chest && (chest = (Chest)blockData).getType() != Chest.Type.SINGLE) {
            return false;
        }
        return above.getState() instanceof Container;
    }

    public static boolean coveredByChest(Block jukebox) {
        return CONTAINERS != null && jukebox.getType() == Material.JUKEBOX && CONTAINERS.isTagged((Keyed)jukebox.getRelative(BlockFace.UP).getType());
    }

    public static boolean isContainer(ItemStack item) {
        return CONTAINER_ITEMS != null && item != null && CONTAINER_ITEMS.isTagged((Keyed)item.getType());
    }

    public static double dropHeight(Block jukebox) {
        return ChestPlaylist.feeds(jukebox) ? 2.2 : 1.0;
    }
}

