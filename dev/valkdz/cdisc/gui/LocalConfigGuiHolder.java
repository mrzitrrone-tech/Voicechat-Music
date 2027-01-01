/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.inventory.Inventory
 *  org.bukkit.inventory.InventoryHolder
 */
package dev.valkdz.cdisc.gui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

public final class LocalConfigGuiHolder
implements InventoryHolder {
    private final Mode mode;
    private final String file;
    private final int page;
    private final boolean clearArmed;
    private Inventory inventory;

    public LocalConfigGuiHolder(Mode mode, String file, int page, boolean clearArmed) {
        this.mode = mode;
        this.file = file;
        this.page = page;
        this.clearArmed = clearArmed;
    }

    public Mode getMode() {
        return this.mode;
    }

    public String getFile() {
        return this.file;
    }

    public int getPage() {
        return this.page;
    }

    public boolean isClearArmed() {
        return this.clearArmed;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @NotNull
    public Inventory getInventory() {
        return this.inventory;
    }

    public static enum Mode {
        MAIN,
        LYRICS;

    }
}

