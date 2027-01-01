/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Material
 *  org.bukkit.block.Block
 *  org.bukkit.block.BlockState
 *  org.bukkit.block.Jukebox
 *  org.bukkit.entity.Player
 *  org.bukkit.event.Event$Result
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.EventPriority
 *  org.bukkit.event.Listener
 *  org.bukkit.event.block.Action
 *  org.bukkit.event.entity.EntityPickupItemEvent
 *  org.bukkit.event.entity.ItemSpawnEvent
 *  org.bukkit.event.inventory.ClickType
 *  org.bukkit.event.inventory.InventoryClickEvent
 *  org.bukkit.event.inventory.InventoryDragEvent
 *  org.bukkit.event.inventory.InventoryMoveItemEvent
 *  org.bukkit.event.player.PlayerInteractEvent
 *  org.bukkit.inventory.EquipmentSlot
 *  org.bukkit.inventory.PlayerInventory
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.jukebox;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.disc.ItemUtils;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import dev.valkdz.cdisc.jukebox.queue.DiscQueue;
import dev.valkdz.cdisc.util.Tasks;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Jukebox;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;

public final class LockedDiscGuard
implements Listener {
    private final Main plugin;

    public LockedDiscGuard(Main plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority=EventPriority.LOWEST, ignoreCancelled=true)
    public void onSpawn(ItemSpawnEvent e) {
        if (ItemUtils.isLocked(e.getEntity().getItemStack())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority=EventPriority.LOWEST, ignoreCancelled=true)
    public void onHopper(InventoryMoveItemEvent e) {
        if (ItemUtils.isLocked(e.getItem())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority=EventPriority.LOWEST, ignoreCancelled=true)
    public void onPickup(EntityPickupItemEvent e) {
        if (!ItemUtils.isLocked(e.getItem().getItemStack())) {
            return;
        }
        e.setCancelled(true);
        e.getItem().remove();
    }

    @EventHandler(priority=EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        PlayerInventory own;
        if (ItemUtils.isLocked(e.getCursor())) {
            e.setCancelled(true);
            e.getWhoClicked().setItemOnCursor(null);
        }
        if (e.getClickedInventory() instanceof PlayerInventory && ItemUtils.isLocked(e.getCurrentItem())) {
            e.setCancelled(true);
            e.setCurrentItem(null);
        }
        if (e.getClick() == ClickType.NUMBER_KEY && ItemUtils.isLocked((own = e.getWhoClicked().getInventory()).getItem(e.getHotbarButton()))) {
            e.setCancelled(true);
            own.setItem(e.getHotbarButton(), null);
        }
    }

    @EventHandler(priority=EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent e) {
        if (!ItemUtils.isLocked(e.getOldCursor())) {
            return;
        }
        e.setCancelled(true);
        e.getWhoClicked().setItemOnCursor(null);
    }

    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void onEject(PlayerInteractEvent e) {
        boolean handsFull;
        Jukebox jukebox;
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block block = e.getClickedBlock();
        if (block == null || block.getType() != Material.JUKEBOX) {
            return;
        }
        BlockState blockState = block.getState();
        if (!(blockState instanceof Jukebox) || !ItemUtils.isLocked((jukebox = (Jukebox)blockState).getRecord())) {
            return;
        }
        Player player = e.getPlayer();
        boolean bl = handsFull = !player.getInventory().getItemInMainHand().getType().isAir() || !player.getInventory().getItemInOffHand().getType().isAir();
        if (player.isSneaking() && handsFull) {
            return;
        }
        e.setUseInteractedBlock(Event.Result.DENY);
        if (e.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Tasks.region((Plugin)this.plugin, block, () -> {
            PlaybackManager apm = this.plugin.getAudioPlayerManager();
            DiscQueue queue = apm.getQueue(block);
            if (queue != null) {
                queue.setCurrentIndex(-1);
            }
            this.plugin.getJukeboxListener().clearPhysicalRecord(block);
            if (apm.hasActiveSession(block)) {
                apm.stopPlaying(block, apm.getGeneration(block));
            }
            this.plugin.getQueueGuiManager().refreshOpen(block);
        });
    }
}

