/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Keyed
 *  org.bukkit.Material
 *  org.bukkit.Tag
 *  org.bukkit.World
 *  org.bukkit.block.Beacon
 *  org.bukkit.block.Block
 *  org.bukkit.block.BlockFace
 *  org.bukkit.block.BlockState
 */
package dev.valkdz.cdisc.jukebox;

import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Beacon;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;

public final class BeaconUtils {
    public static final int MAX_RANGE_LEVEL = 3;

    private BeaconUtils() {
    }

    public static int beaconTierBelow(Block jukebox) {
        BlockState blockState;
        if (jukebox == null) {
            return 0;
        }
        Block below = jukebox.getRelative(BlockFace.DOWN);
        if (below.getType() == Material.BEACON && (blockState = below.getState()) instanceof Beacon) {
            Beacon beacon = (Beacon)blockState;
            return beacon.getTier();
        }
        return BeaconUtils.pyramidTierBelow(jukebox);
    }

    private static int pyramidTierBelow(Block apex) {
        int y;
        World world = apex.getWorld();
        int bx = apex.getX();
        int by = apex.getY();
        int bz = apex.getZ();
        int tier = 0;
        int layer = 1;
        while (layer <= 4 && (y = by - layer) >= world.getMinHeight()) {
            boolean complete = true;
            block1: for (int x = bx - layer; x <= bx + layer && complete; ++x) {
                for (int z = bz - layer; z <= bz + layer; ++z) {
                    if (Tag.BEACON_BASE_BLOCKS.isTagged((Keyed)world.getBlockAt(x, y, z).getType())) continue;
                    complete = false;
                    continue block1;
                }
            }
            if (!complete) break;
            tier = layer++;
        }
        return tier;
    }

    public static int maxRangeLevel(int beaconTier) {
        return Math.min(Math.max(beaconTier, 0), 3);
    }
}

