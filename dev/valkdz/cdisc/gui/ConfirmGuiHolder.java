/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.block.Block
 *  org.bukkit.inventory.Inventory
 *  org.bukkit.inventory.InventoryHolder
 */
package dev.valkdz.cdisc.gui;

import org.bukkit.block.Block;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

public class ConfirmGuiHolder
implements InventoryHolder {
    private final Block block;
    private final int generation;
    private final int queueIndex;
    private Inventory inventory;

    public ConfirmGuiHolder(Block block, int generation, int queueIndex) {
        this.block = block;
        this.generation = generation;
        this.queueIndex = queueIndex;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    public Inventory getInventory() {
        return this.inventory;
    }

    public Block getBlock() {
        return this.block;
    }

    public int getGeneration() {
        return this.generation;
    }

    public int getQueueIndex() {
        return this.queueIndex;
    }
}

