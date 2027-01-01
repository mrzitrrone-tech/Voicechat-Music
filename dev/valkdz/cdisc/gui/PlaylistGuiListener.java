/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.HumanEntity
 *  org.bukkit.entity.Player
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.Listener
 *  org.bukkit.event.inventory.InventoryClickEvent
 *  org.bukkit.event.inventory.InventoryCloseEvent
 *  org.bukkit.event.inventory.InventoryDragEvent
 *  org.bukkit.inventory.Inventory
 *  org.bukkit.inventory.InventoryHolder
 *  org.bukkit.inventory.ItemStack
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.gui;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.gui.PlaylistGuiHolder;
import dev.valkdz.cdisc.gui.PlaylistGuiManager;
import dev.valkdz.cdisc.util.Tasks;
import java.util.Iterator;
import org.bukkit.entity.Entity;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

public final class PlaylistGuiListener
implements Listener {
    private final Main plugin;

    public PlaylistGuiListener(Main plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        boolean topClicked;
        InventoryHolder inventoryHolder = e.getInventory().getHolder();
        if (!(inventoryHolder instanceof PlaylistGuiHolder)) {
            return;
        }
        PlaylistGuiHolder holder = (PlaylistGuiHolder)inventoryHolder;
        HumanEntity humanEntity = e.getWhoClicked();
        if (!(humanEntity instanceof Player)) {
            return;
        }
        Player player = (Player)humanEntity;
        Inventory top = e.getView().getTopInventory();
        int raw = e.getRawSlot();
        boolean bl = topClicked = raw < top.getSize();
        if (!topClicked) {
            if (!e.getClick().isShiftClick()) {
                return;
            }
            e.setCancelled(true);
            this.shiftIn(player, holder, top, e.getCurrentItem());
            return;
        }
        if (raw >= 45) {
            e.setCancelled(true);
            this.handleControl(player, holder, top, raw);
            return;
        }
        if (holder.trackIndexAt(raw) < 0) {
            e.setCancelled(true);
            return;
        }
        ItemStack cursor = e.getCursor();
        if (cursor != null && !cursor.getType().isAir() && !PlaylistGuiManager.isBlankDisc(cursor)) {
            e.setCancelled(true);
            player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, "playlist.blank_only", new Object[0]));
            return;
        }
        Tasks.entity((Plugin)this.plugin, (Entity)player, () -> this.plugin.getPlaylistGuiManager().harvest(holder, top));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        InventoryHolder inventoryHolder = e.getInventory().getHolder();
        if (!(inventoryHolder instanceof PlaylistGuiHolder)) {
            return;
        }
        PlaylistGuiHolder holder = (PlaylistGuiHolder)inventoryHolder;
        Inventory top = e.getView().getTopInventory();
        Iterator iterator = e.getRawSlots().iterator();
        while (iterator.hasNext()) {
            int slot = (Integer)iterator.next();
            if (slot >= top.getSize() || slot < 45 && holder.trackIndexAt(slot) >= 0) continue;
            e.setCancelled(true);
            return;
        }
        if (!PlaylistGuiManager.isBlankDisc(e.getOldCursor())) {
            e.setCancelled(true);
            return;
        }
        Tasks.entity((Plugin)this.plugin, (Entity)e.getWhoClicked(), () -> this.plugin.getPlaylistGuiManager().harvest(holder, top));
    }

    private void shiftIn(Player player, PlaylistGuiHolder holder, Inventory top, ItemStack clicked) {
        int index;
        if (!PlaylistGuiManager.isBlankDisc(clicked)) {
            return;
        }
        this.plugin.getPlaylistGuiManager().harvest(holder, top);
        int moved = 0;
        int amount = clicked.getAmount();
        while (amount > 0 && (index = holder.firstEmpty()) >= 0) {
            ItemStack single = clicked.clone();
            single.setAmount(1);
            holder.place(index, single);
            --amount;
            ++moved;
        }
        if (moved == 0) {
            player.sendMessage("\u00a7e" + this.plugin.getMessageManager().get(player, "playlist.all_covered", new Object[0]));
            return;
        }
        clicked.setAmount(amount);
        this.plugin.getPlaylistGuiManager().render(player, holder, top);
    }

    private void handleControl(Player player, PlaylistGuiHolder holder, Inventory top, int raw) {
        switch (raw) {
            case 45: {
                player.closeInventory();
                break;
            }
            case 48: {
                if (holder.getPage() <= 0) {
                    return;
                }
                this.plugin.getPlaylistGuiManager().harvest(holder, top);
                holder.setPage(holder.getPage() - 1);
                this.plugin.getPlaylistGuiManager().render(player, holder, top);
                break;
            }
            case 50: {
                if (holder.getPage() >= holder.lastPage()) {
                    return;
                }
                this.plugin.getPlaylistGuiManager().harvest(holder, top);
                holder.setPage(holder.getPage() + 1);
                this.plugin.getPlaylistGuiManager().render(player, holder, top);
                break;
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        InventoryHolder inventoryHolder = e.getInventory().getHolder();
        if (!(inventoryHolder instanceof PlaylistGuiHolder)) {
            return;
        }
        PlaylistGuiHolder holder = (PlaylistGuiHolder)inventoryHolder;
        HumanEntity humanEntity = e.getPlayer();
        if (!(humanEntity instanceof Player)) {
            return;
        }
        Player player = (Player)humanEntity;
        this.plugin.getPlaylistGuiManager().harvest(holder, e.getInventory());
        this.plugin.getPlaylistGuiManager().writeAndReturn(player, holder);
    }
}

