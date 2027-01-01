/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.block.Block
 *  org.bukkit.inventory.Inventory
 *  org.bukkit.inventory.InventoryHolder
 */
package dev.valkdz.cdisc.gui;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.block.Block;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

public final class PairGuiHolder
implements InventoryHolder {
    private final Mode mode;
    private final Block anchor;
    private final Block subject;
    private final List<Block> targets = new ArrayList<Block>();
    private Inventory inventory;

    public PairGuiHolder(Mode mode, Block anchor) {
        this(mode, anchor, null);
    }

    public PairGuiHolder(Mode mode, Block anchor, Block subject) {
        this.mode = mode;
        this.anchor = anchor;
        this.subject = subject;
    }

    public Block getSubject() {
        return this.subject;
    }

    public Mode getMode() {
        return this.mode;
    }

    public Block getAnchor() {
        return this.anchor;
    }

    public void setTargets(List<Block> blocks) {
        this.targets.clear();
        this.targets.addAll(blocks);
    }

    public Block targetAt(int index) {
        return index < 0 || index >= this.targets.size() ? null : this.targets.get(index);
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @NotNull
    public Inventory getInventory() {
        return this.inventory;
    }

    public static enum Mode {
        MANAGE,
        PICKER,
        SETTINGS;

    }
}

