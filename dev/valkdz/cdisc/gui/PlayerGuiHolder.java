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

public class PlayerGuiHolder
implements InventoryHolder {
    private final Block block;
    private final int generation;
    private final boolean local;
    private final View view;
    private Inventory inventory;

    public PlayerGuiHolder(Block block, int generation, boolean local, View view) {
        this.block = block;
        this.generation = generation;
        this.local = local;
        this.view = view;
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

    public View getView() {
        return this.view;
    }

    public boolean isAdvanced() {
        return this.view == View.ADVANCED;
    }

    public boolean isLocal() {
        return this.local;
    }

    public static enum View {
        MAIN,
        ADVANCED,
        THEMES;

    }
}

