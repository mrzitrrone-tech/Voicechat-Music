/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.inventory.Inventory
 *  org.bukkit.inventory.InventoryHolder
 *  org.bukkit.inventory.ItemStack
 */
package dev.valkdz.cdisc.gui;

import dev.valkdz.cdisc.audio.player.AudioTrack;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

public final class PlaylistGuiHolder
implements InventoryHolder {
    private final String query;
    private final String playlistName;
    private final List<AudioTrack> tracks;
    private final Map<Integer, ItemStack> placed = new HashMap<Integer, ItemStack>();
    private int page;
    private Inventory inventory;

    public PlaylistGuiHolder(String query, String playlistName, List<AudioTrack> tracks) {
        this.query = query;
        this.playlistName = playlistName;
        this.tracks = tracks;
    }

    public String getQuery() {
        return this.query;
    }

    public String getPlaylistName() {
        return this.playlistName;
    }

    public List<AudioTrack> getTracks() {
        return this.tracks;
    }

    public int getPage() {
        return this.page;
    }

    public void setPage(int page) {
        this.page = Math.max(0, Math.min(page, this.lastPage()));
    }

    public int lastPage() {
        return Math.max(0, (this.tracks.size() - 1) / 45);
    }

    public boolean hasPages() {
        return this.lastPage() > 0;
    }

    public int slotsOnPage() {
        int remaining = this.tracks.size() - this.page * 45;
        return Math.max(0, Math.min(45, remaining));
    }

    public int trackIndexAt(int slot) {
        if (slot < 0 || slot >= this.slotsOnPage()) {
            return -1;
        }
        return this.page * 45 + slot;
    }

    public ItemStack placedAt(int trackIndex) {
        return this.placed.get(trackIndex);
    }

    public void place(int trackIndex, ItemStack disc) {
        if (disc == null || disc.getType().isAir()) {
            this.placed.remove(trackIndex);
        } else {
            this.placed.put(trackIndex, disc);
        }
    }

    public Map<Integer, ItemStack> allPlaced() {
        return this.placed;
    }

    public int firstEmpty() {
        for (int i = 0; i < this.tracks.size(); ++i) {
            if (this.placed.containsKey(i)) continue;
            return i;
        }
        return -1;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @NotNull
    public Inventory getInventory() {
        return this.inventory;
    }
}

