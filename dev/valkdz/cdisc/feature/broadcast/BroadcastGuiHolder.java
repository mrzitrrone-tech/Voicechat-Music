/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.block.Block
 *  org.bukkit.inventory.Inventory
 *  org.bukkit.inventory.InventoryHolder
 */
package dev.valkdz.cdisc.feature.broadcast;

import java.util.List;
import java.util.UUID;
import org.bukkit.block.Block;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

public final class BroadcastGuiHolder
implements InventoryHolder {
    private final View view;
    private final Block jukebox;
    private final UUID mic;
    private final List<UUID> targets;
    private Inventory inventory;

    public BroadcastGuiHolder(View view, Block jukebox, UUID mic, List<UUID> targets) {
        this.view = view;
        this.jukebox = jukebox;
        this.mic = mic;
        this.targets = targets == null ? List.of() : List.copyOf(targets);
    }

    public View view() {
        return this.view;
    }

    public Block jukebox() {
        return this.jukebox;
    }

    public UUID mic() {
        return this.mic;
    }

    public List<UUID> targets() {
        return this.targets;
    }

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    public Inventory getInventory() {
        return this.inventory;
    }

    public static enum View {
        STATION,
        MIC,
        LEVER,
        BLOCK,
        PASS;

    }
}

