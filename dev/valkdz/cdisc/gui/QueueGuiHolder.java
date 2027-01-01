/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.block.Block
 *  org.bukkit.inventory.Inventory
 *  org.bukkit.inventory.InventoryHolder
 *  org.bukkit.inventory.ItemStack
 */
package dev.valkdz.cdisc.gui;

import dev.valkdz.cdisc.gui.QueueGuiManager;
import org.bukkit.block.Block;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

public class QueueGuiHolder
implements InventoryHolder {
    private final Block block;
    private final int generation;
    private Inventory inventory;
    private final ItemStack[] shown = new ItemStack[QueueGuiManager.QUEUE_SLOTS.length];

    public QueueGuiHolder(Block block, int generation) {
        this.block = block;
        this.generation = generation;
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

    public ItemStack[] shown() {
        return this.shown;
    }
}

