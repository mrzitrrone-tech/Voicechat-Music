/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.entity.HumanEntity
 *  org.bukkit.entity.Player
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.Listener
 *  org.bukkit.event.inventory.InventoryAction
 *  org.bukkit.event.inventory.InventoryClickEvent
 *  org.bukkit.event.inventory.InventoryCloseEvent
 *  org.bukkit.event.inventory.InventoryDragEvent
 *  org.bukkit.event.player.PlayerQuitEvent
 *  org.bukkit.inventory.Inventory
 *  org.bukkit.inventory.InventoryHolder
 *  org.bukkit.inventory.ItemStack
 */
package dev.valkdz.cdisc.gui;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.disc.ItemUtils;
import dev.valkdz.cdisc.feature.library.TrackLibrary;
import dev.valkdz.cdisc.gui.LibraryGuiHolder;
import dev.valkdz.cdisc.gui.LibraryGuiManager;
import java.util.Iterator;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

public final class LibraryGuiListener
implements Listener {
    private final Main plugin;

    public LibraryGuiListener(Main plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        InventoryHolder inventoryHolder = e.getInventory().getHolder();
        if (!(inventoryHolder instanceof LibraryGuiHolder)) {
            return;
        }
        LibraryGuiHolder holder = (LibraryGuiHolder)inventoryHolder;
        HumanEntity humanEntity = e.getWhoClicked();
        if (!(humanEntity instanceof Player)) {
            return;
        }
        Player player = (Player)humanEntity;
        LibraryGuiManager screens = this.plugin.getLibraryGuiManager();
        Inventory top = e.getView().getTopInventory();
        int raw = e.getRawSlot();
        if (raw >= top.getSize()) {
            boolean shiftedDisc;
            boolean bl = shiftedDisc = e.getClick().isShiftClick() && ItemUtils.isDisc(e.getCurrentItem());
            if (!shiftedDisc && e.getAction() != InventoryAction.COLLECT_TO_CURSOR && e.getAction() != InventoryAction.MOVE_TO_OTHER_INVENTORY) {
                return;
            }
            e.setCancelled(true);
            if (!shiftedDisc) {
                return;
            }
            ItemStack disc = e.getCurrentItem().clone();
            if (screens.writeSelected(player, holder, disc)) {
                e.setCurrentItem(disc);
            }
            return;
        }
        e.setCancelled(true);
        switch (raw) {
            case 45: {
                player.closeInventory();
                break;
            }
            case 46: {
                screens.turn(player, holder, -1);
                break;
            }
            case 52: {
                screens.turn(player, holder, 1);
                break;
            }
            case 49: {
                ItemStack cursor = e.getCursor();
                if (cursor == null || cursor.getType().isAir()) {
                    return;
                }
                if (!ItemUtils.isDisc(cursor)) {
                    player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, "library.discs_only", new Object[0]));
                    return;
                }
                ItemStack disc = cursor.clone();
                if (!screens.writeSelected(player, holder, disc)) break;
                e.getView().setCursor(disc);
                break;
            }
            default: {
                TrackLibrary.Track track = holder.trackAt(raw);
                if (track == null) {
                    return;
                }
                if (e.getClick().isShiftClick()) {
                    screens.remove(player, holder, track);
                    break;
                }
                screens.select(player, holder, track);
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getInventory().getHolder() instanceof LibraryGuiHolder)) {
            return;
        }
        int size = e.getView().getTopInventory().getSize();
        Iterator iterator = e.getRawSlots().iterator();
        while (iterator.hasNext()) {
            int slot = (Integer)iterator.next();
            if (slot >= size) continue;
            e.setCancelled(true);
            return;
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        InventoryHolder inventoryHolder = e.getInventory().getHolder();
        if (inventoryHolder instanceof LibraryGuiHolder) {
            LibraryGuiHolder holder = (LibraryGuiHolder)inventoryHolder;
            inventoryHolder = e.getPlayer();
            if (inventoryHolder instanceof Player) {
                Player player = (Player)inventoryHolder;
                this.plugin.getLibraryGuiManager().closed(player, holder);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        this.plugin.getTrackLibrary().unload(e.getPlayer().getUniqueId());
    }
}

