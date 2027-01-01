/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.block.Block
 *  org.bukkit.command.CommandSender
 *  org.bukkit.entity.HumanEntity
 *  org.bukkit.entity.Player
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.Listener
 *  org.bukkit.event.inventory.ClickType
 *  org.bukkit.event.inventory.InventoryAction
 *  org.bukkit.event.inventory.InventoryClickEvent
 *  org.bukkit.event.inventory.InventoryCloseEvent
 *  org.bukkit.event.inventory.InventoryDragEvent
 *  org.bukkit.inventory.Inventory
 *  org.bukkit.inventory.InventoryHolder
 *  org.bukkit.inventory.ItemStack
 */
package dev.valkdz.cdisc.gui;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.disc.ItemUtils;
import dev.valkdz.cdisc.gui.ConfirmGuiHolder;
import dev.valkdz.cdisc.gui.QueueGuiHolder;
import dev.valkdz.cdisc.gui.QueueGuiManager;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import dev.valkdz.cdisc.jukebox.queue.DiscQueue;
import dev.valkdz.cdisc.permission.Action;
import java.util.Iterator;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

public class QueueGuiListener
implements Listener {
    private final Main plugin;

    public QueueGuiListener(Main plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        boolean topClicked;
        boolean alive;
        InventoryHolder inventoryHolder = e.getInventory().getHolder();
        if (inventoryHolder instanceof ConfirmGuiHolder) {
            ConfirmGuiHolder confirm = (ConfirmGuiHolder)inventoryHolder;
            this.handleConfirm(e, confirm);
            return;
        }
        inventoryHolder = e.getInventory().getHolder();
        if (!(inventoryHolder instanceof QueueGuiHolder)) {
            return;
        }
        QueueGuiHolder holder = (QueueGuiHolder)inventoryHolder;
        HumanEntity humanEntity = e.getWhoClicked();
        if (!(humanEntity instanceof Player)) {
            return;
        }
        Player player = (Player)humanEntity;
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        Block block = holder.getBlock();
        boolean bl = alive = apm.hasActiveSession(block) || apm.getQueue(block) != null;
        if (!alive || apm.getGeneration(block) != holder.getGeneration()) {
            e.setCancelled(true);
            player.closeInventory();
            return;
        }
        boolean playing = apm.hasActiveSession(block);
        int raw = e.getRawSlot();
        boolean bl2 = topClicked = raw < e.getView().getTopInventory().getSize();
        if (topClicked) {
            if (QueueGuiManager.isFillerSlot(raw)) {
                e.setCancelled(true);
                return;
            }
            if (QueueGuiManager.isControlSlot(raw)) {
                e.setCancelled(true);
                this.handleControl(raw, player, block);
                return;
            }
            DiscQueue queue = apm.getQueue(block);
            int qIndex = QueueGuiManager.queueIndexOf(raw);
            if (playing && queue != null && qIndex == queue.getCurrentIndex()) {
                e.setCancelled(true);
                return;
            }
            ItemStack cursor = e.getCursor();
            ItemStack cell = e.getCurrentItem();
            if (ItemUtils.isLocked(cell)) {
                boolean emptyCursor;
                e.setCancelled(true);
                boolean bl3 = emptyCursor = cursor == null || cursor.getType().isAir();
                if (e.getClick() == ClickType.LEFT && emptyCursor) {
                    if (qIndex >= 0) {
                        this.plugin.getQueueGuiManager().openPlayConfirm(player, block, qIndex);
                    }
                } else if ((e.getClick() == ClickType.RIGHT && emptyCursor || e.getClick().isShiftClick()) && this.may(player, Action.QUEUE_REMOVE)) {
                    e.getView().getTopInventory().setItem(raw, null);
                    this.plugin.getQueueGuiManager().schedulePersist(block, e.getView().getTopInventory());
                }
                return;
            }
            if (ItemUtils.isCdiscDisc(cursor)) {
                if (this.isPlaceAction(e.getAction()) && this.may(player, Action.QUEUE_ADD)) {
                    this.plugin.getQueueGuiManager().schedulePersist(block, e.getView().getTopInventory());
                } else {
                    e.setCancelled(true);
                }
                return;
            }
            if (ItemUtils.isCdiscDisc(cell)) {
                boolean emptyCursor;
                if (e.getClick() == ClickType.LEFT) {
                    e.setCancelled(true);
                    if (qIndex >= 0) {
                        this.plugin.getQueueGuiManager().openPlayConfirm(player, block, qIndex);
                    }
                    return;
                }
                boolean bl4 = emptyCursor = cursor == null || cursor.getType().isAir();
                if ((e.getClick() == ClickType.RIGHT && emptyCursor || e.getClick().isShiftClick()) && this.may(player, Action.QUEUE_REMOVE)) {
                    this.plugin.getQueueGuiManager().schedulePersist(block, e.getView().getTopInventory());
                    return;
                }
            }
            e.setCancelled(true);
            return;
        }
        if (e.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
            e.setCancelled(true);
            return;
        }
        if (e.getClick().isShiftClick()) {
            e.setCancelled(true);
            if (!this.may(player, Action.QUEUE_ADD)) {
                return;
            }
            this.shiftDiscIntoQueue(e, player);
            this.plugin.getQueueGuiManager().schedulePersist(block, e.getView().getTopInventory());
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof ConfirmGuiHolder) {
            e.setCancelled(true);
            return;
        }
        InventoryHolder inventoryHolder = e.getInventory().getHolder();
        if (!(inventoryHolder instanceof QueueGuiHolder)) {
            return;
        }
        QueueGuiHolder holder = (QueueGuiHolder)inventoryHolder;
        Block block = holder.getBlock();
        DiscQueue queue = this.plugin.getAudioPlayerManager().getQueue(block);
        int topSize = e.getView().getTopInventory().getSize();
        boolean touchesTop = false;
        Iterator iterator = e.getRawSlots().iterator();
        while (iterator.hasNext()) {
            int raw = (Integer)iterator.next();
            if (raw >= topSize) continue;
            touchesTop = true;
            if (!QueueGuiManager.isQueueSlot(raw)) {
                e.setCancelled(true);
                return;
            }
            if (queue == null || QueueGuiManager.queueIndexOf(raw) != queue.getCurrentIndex()) continue;
            e.setCancelled(true);
            return;
        }
        if (touchesTop) {
            Player dragger;
            HumanEntity humanEntity;
            if (!(ItemUtils.isCdiscDisc(e.getOldCursor()) && (humanEntity = e.getWhoClicked()) instanceof Player && this.may(dragger = (Player)humanEntity, Action.QUEUE_ADD))) {
                e.setCancelled(true);
                return;
            }
            this.plugin.getQueueGuiManager().schedulePersist(block, e.getView().getTopInventory());
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        HumanEntity humanEntity = e.getPlayer();
        if (!(humanEntity instanceof Player)) {
            return;
        }
        Player player = (Player)humanEntity;
        InventoryHolder inventoryHolder = e.getInventory().getHolder();
        if (inventoryHolder instanceof QueueGuiHolder) {
            QueueGuiHolder holder = (QueueGuiHolder)inventoryHolder;
            this.plugin.getQueueGuiManager().onClosed(player, holder.getBlock(), e.getInventory());
        } else {
            inventoryHolder = e.getInventory().getHolder();
            if (inventoryHolder instanceof ConfirmGuiHolder) {
                ConfirmGuiHolder confirm = (ConfirmGuiHolder)inventoryHolder;
                this.plugin.getQueueGuiManager().onConfirmClosed(player, confirm.getBlock());
            }
        }
    }

    private boolean may(Player player, Action action) {
        return this.plugin.getPermissions().allows((CommandSender)player, action);
    }

    private void handleControl(int rawSlot, Player player, Block block) {
        switch (rawSlot) {
            case 9: {
                this.plugin.getPlayerGuiManager().open(player, block);
                break;
            }
            case 36: {
                if (!this.may(player, Action.QUEUE_POLICY)) {
                    return;
                }
                DiscQueue queue = this.plugin.getAudioPlayerManager().getOrCreateQueue(block);
                queue.cyclePolicy();
                this.plugin.getQueueGuiManager().refreshControls(player, block);
                break;
            }
            case 45: {
                if (!this.plugin.cdiscConfig().isSpeakerGroupEnabled()) {
                    return;
                }
                if (this.plugin.getSpeakerGroupManager().groupAt(block) != null) {
                    this.plugin.getPairGuiManager().openManage(player, block);
                    break;
                }
                this.plugin.getPairGuiManager().promptForName(player, block);
                break;
            }
        }
    }

    private void shiftDiscIntoQueue(InventoryClickEvent e, Player player) {
        ItemStack clicked = e.getCurrentItem();
        if (!ItemUtils.isCdiscDisc(clicked)) {
            return;
        }
        Inventory top = e.getView().getTopInventory();
        for (int slot : QueueGuiManager.QUEUE_SLOTS) {
            if (top.getItem(slot) != null) continue;
            ItemStack one = clicked.clone();
            one.setAmount(1);
            top.setItem(slot, one);
            if (clicked.getAmount() > 1) {
                clicked.setAmount(clicked.getAmount() - 1);
                e.setCurrentItem(clicked);
            } else {
                e.setCurrentItem(null);
            }
            return;
        }
    }

    private boolean isPlaceAction(InventoryAction action) {
        return action == InventoryAction.PLACE_ALL || action == InventoryAction.PLACE_ONE || action == InventoryAction.PLACE_SOME || action == InventoryAction.SWAP_WITH_CURSOR;
    }

    private void handleConfirm(InventoryClickEvent e, ConfirmGuiHolder confirm) {
        e.setCancelled(true);
        HumanEntity humanEntity = e.getWhoClicked();
        if (!(humanEntity instanceof Player)) {
            return;
        }
        Player player = (Player)humanEntity;
        int raw = e.getRawSlot();
        Block block = confirm.getBlock();
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        if (raw == 2) {
            if (apm.getGeneration(block) == confirm.getGeneration()) {
                apm.playQueueEntry(block, confirm.getQueueIndex());
            }
            this.plugin.getQueueGuiManager().open(player, block);
        } else if (raw == 6) {
            this.plugin.getQueueGuiManager().open(player, block);
        }
    }
}

