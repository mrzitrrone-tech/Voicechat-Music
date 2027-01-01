/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.inventory.Inventory
 *  org.bukkit.inventory.InventoryHolder
 */
package dev.valkdz.cdisc.gui;

import java.util.UUID;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

public class LyricsGuiHolder
implements InventoryHolder {
    private final UUID owner;
    private final int page;
    private final int returnPage;
    private final String serverPreset;
    private Inventory inventory;

    public LyricsGuiHolder(UUID owner, int page) {
        this(owner, page, page);
    }

    public LyricsGuiHolder(UUID owner, int page, int returnPage) {
        this(owner, page, returnPage, null);
    }

    public LyricsGuiHolder(UUID owner, int page, int returnPage, String serverPreset) {
        this.owner = owner;
        this.page = page;
        this.returnPage = returnPage;
        this.serverPreset = serverPreset;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    public Inventory getInventory() {
        return this.inventory;
    }

    public UUID getOwner() {
        return this.owner;
    }

    public int getPage() {
        return this.page;
    }

    public int getReturnPage() {
        return this.returnPage;
    }

    public String getServerPreset() {
        return this.serverPreset;
    }
}

