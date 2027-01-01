/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.inventory.Inventory
 *  org.bukkit.inventory.InventoryHolder
 */
package dev.valkdz.cdisc.gui;

import dev.valkdz.cdisc.feature.library.TrackLibrary;
import java.util.List;
import java.util.UUID;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

public final class LibraryGuiHolder
implements InventoryHolder {
    private final UUID owner;
    private int page;
    private String selected;
    private List<TrackLibrary.Track> shown = List.of();
    private Inventory inventory;

    public LibraryGuiHolder(UUID owner) {
        this.owner = owner;
    }

    public UUID getOwner() {
        return this.owner;
    }

    public int getPage() {
        return this.page;
    }

    public void setPage(int page) {
        this.page = page;
    }

    public String getSelected() {
        return this.selected;
    }

    public void setSelected(String query) {
        this.selected = query;
    }

    public TrackLibrary.Track trackAt(int slot) {
        return slot >= 0 && slot < this.shown.size() ? this.shown.get(slot) : null;
    }

    void show(List<TrackLibrary.Track> tracks) {
        this.shown = List.copyOf(tracks);
    }

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @NotNull
    public Inventory getInventory() {
        return this.inventory;
    }
}

