/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.Location
 *  org.bukkit.Material
 *  org.bukkit.OfflinePlayer
 *  org.bukkit.block.Block
 *  org.bukkit.entity.HumanEntity
 *  org.bukkit.entity.Player
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.Listener
 *  org.bukkit.event.inventory.InventoryClickEvent
 *  org.bukkit.event.inventory.InventoryDragEvent
 *  org.bukkit.inventory.Inventory
 *  org.bukkit.inventory.InventoryHolder
 *  org.bukkit.inventory.ItemStack
 *  org.bukkit.inventory.meta.ItemMeta
 *  org.bukkit.inventory.meta.SkullMeta
 */
package dev.valkdz.cdisc.feature.broadcast;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.broadcast.BroadcastGuiHolder;
import dev.valkdz.cdisc.feature.broadcast.BroadcastManager;
import dev.valkdz.cdisc.feature.broadcast.BroadcastStation;
import dev.valkdz.cdisc.feature.broadcast.Microphone;
import dev.valkdz.cdisc.feature.broadcast.MicrophoneItems;
import dev.valkdz.cdisc.gui.GuiHeads;
import dev.valkdz.cdisc.gui.Icons;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

public final class BroadcastGui
implements Listener {
    private static final int STATION_INFO = 0;
    private static final int STATION_FIRST_MIC = 1;
    private static final int STATION_BACK = 9;
    private static final int STATION_NEW_HANDHELD = 11;
    private static final int STATION_NEW_BLOCK = 13;
    private static final int EXIT = 17;
    private static final int MIC_INFO = 0;
    private static final int MIC_VOLUME = 2;
    private static final int MIC_MUTE = 3;
    private static final int MIC_HOLDER = 5;
    private static final int MIC_REMOVE = 7;
    private static final int MIC_BACK = 9;
    private static final int LEVER_VOLUME = 1;
    private static final int LEVER_MUTE = 2;
    private static final int LEVER_PASS = 3;
    private static final int LEVER_TO_BLOCK = 4;
    private static final int LEVER_RETURN = 5;
    private static final int LEVER_EXIT = 7;
    private static final int GUEST_MUTE = 2;
    private static final int GUEST_RETURN = 4;
    private static final int GUEST_EXIT = 6;
    private static final int BLOCK_INFO = 0;
    private static final int BLOCK_VOLUME = 2;
    private static final int BLOCK_MUTE = 3;
    private static final int BLOCK_GUEST_MUTE = 4;
    private static final int BLOCK_TO_HANDHELD = 5;
    private static final int BLOCK_REMOVE = 6;
    private static final int BLOCK_EXIT = 8;
    private static final int PASS_SIZE = 54;
    private static final int PASS_BACK = 45;
    private static final int PASS_EXIT = 53;
    private static final int VOLUME_STEP = 10;
    private final Main plugin;

    public BroadcastGui(Main plugin) {
        this.plugin = plugin;
    }

    private BroadcastManager manager() {
        return this.plugin.getBroadcastManager();
    }

    private String msg(Player player, String key, Object ... args) {
        return this.plugin.getMessageManager().get(player, key, args);
    }

    public void openStation(Player player, Block jukebox) {
        BroadcastStation station = this.manager().station(jukebox);
        if (!this.manager().canControl(player, station)) {
            player.sendMessage("\u00a7c" + this.msg(player, "broadcast.not_host", new Object[0]));
            return;
        }
        BroadcastGuiHolder holder = new BroadcastGuiHolder(BroadcastGuiHolder.View.STATION, jukebox, null, null);
        Inventory inventory = this.create(player, holder, 18, this.msg(player, "broadcast.gui.title", station.name()));
        inventory.setItem(0, BroadcastGui.item(Material.LECTERN, this.msg(player, "broadcast.gui.info", station.name()), this.msg(player, "broadcast.gui.info_host", station.hostName()), this.msg(player, "broadcast.gui.info_count", station.mics().size(), 6)));
        List<Microphone> mics = station.mics();
        for (int i = 0; i < 6; ++i) {
            inventory.setItem(1 + i, i < mics.size() ? this.micItem(player, mics.get(i), this.msg(player, "broadcast.gui.open_hint", new Object[0])) : BroadcastGui.item(Icons.pane(player, Material.LIGHT_GRAY_STAINED_GLASS_PANE), this.msg(player, "broadcast.gui.free_slot", new Object[0]), new String[0]));
        }
        inventory.setItem(9, BroadcastGui.item(Icons.pick(player, GuiHeads.BACK, Material.ARROW), this.msg(player, "broadcast.gui.back", new Object[0]), new String[0]));
        inventory.setItem(11, BroadcastGui.item(Material.LEVER, this.msg(player, "broadcast.gui.new_handheld", new Object[0]), this.msg(player, "broadcast.gui.new_handheld_lore", new Object[0])));
        inventory.setItem(13, BroadcastGui.item(Material.NOTE_BLOCK, this.msg(player, "broadcast.gui.new_block", new Object[0]), this.msg(player, "broadcast.gui.new_block_lore", this.plugin.cdiscConfig().getBroadcastBlockRange())));
        inventory.setItem(17, this.exit(player));
        player.openInventory(inventory);
    }

    public void openMic(Player player, BroadcastStation station, Microphone mic) {
        if (!this.manager().canControl(player, station) || !this.manager().isLive(station, mic)) {
            this.openStation(player, station.jukebox());
            return;
        }
        BroadcastGuiHolder holder = new BroadcastGuiHolder(BroadcastGuiHolder.View.MIC, station.jukebox(), mic.id(), null);
        Inventory inventory = this.create(player, holder, 18, this.micName(player, mic));
        inventory.setItem(0, this.micItem(player, mic, null));
        inventory.setItem(2, this.volumeItem(player, mic));
        inventory.setItem(3, BroadcastGui.item(mic.muted() ? Material.GRAY_DYE : Material.LIME_DYE, this.msg(player, mic.muted() ? "broadcast.gui.muted" : "broadcast.gui.live", new Object[0]), this.msg(player, "broadcast.gui.mute_hint", new Object[0])));
        if (mic.mode() == Microphone.Mode.HANDHELD) {
            UUID holderId = mic.holder();
            if (holderId == null) {
                inventory.setItem(5, BroadcastGui.item(Material.LEVER, this.msg(player, "broadcast.gui.take", new Object[0]), new String[0]));
            } else if (!holderId.equals(player.getUniqueId())) {
                inventory.setItem(5, BroadcastGui.item(Material.LEAD, this.msg(player, "broadcast.gui.take_back", new Object[0]), this.msg(player, "broadcast.gui.holder", BroadcastGui.nameOf(holderId))));
            }
        } else {
            inventory.setItem(5, BroadcastGui.item(Material.LEVER, this.msg(player, "broadcast.gui.to_handheld", new Object[0]), this.msg(player, "broadcast.gui.to_handheld_lore", new Object[0])));
        }
        inventory.setItem(7, BroadcastGui.item(Material.RED_CONCRETE, this.msg(player, "broadcast.gui.remove", new Object[0]), new String[0]));
        inventory.setItem(9, BroadcastGui.item(Icons.pick(player, GuiHeads.BACK, Material.ARROW), this.msg(player, "broadcast.gui.back", new Object[0]), new String[0]));
        inventory.setItem(17, this.exit(player));
        player.openInventory(inventory);
    }

    public void openLever(Player player, BroadcastStation station, Microphone mic) {
        BroadcastGuiHolder holder = new BroadcastGuiHolder(BroadcastGuiHolder.View.LEVER, station.jukebox(), mic.id(), null);
        Inventory inventory = this.create(player, holder, 9, this.msg(player, "broadcast.gui.lever_title", new Object[0]));
        ItemStack giveBack = BroadcastGui.item(Material.JUKEBOX, this.msg(player, "broadcast.gui.give_back", new Object[0]), this.msg(player, "broadcast.gui.give_back_lore", new Object[0]));
        if (this.manager().canControl(player, station)) {
            inventory.setItem(1, this.volumeItem(player, mic));
            inventory.setItem(2, this.muteItem(player, mic));
            inventory.setItem(3, BroadcastGui.item(Material.ENDER_PEARL, this.msg(player, "broadcast.gui.pass", new Object[0]), this.msg(player, "broadcast.gui.pass_lore", this.plugin.cdiscConfig().getBroadcastHandheldRange())));
            inventory.setItem(4, BroadcastGui.item(Material.NOTE_BLOCK, this.msg(player, "broadcast.gui.to_block", new Object[0]), this.msg(player, "broadcast.gui.to_block_lore", this.plugin.cdiscConfig().getBroadcastBlockRange())));
            inventory.setItem(5, giveBack);
            inventory.setItem(7, this.exit(player));
        } else {
            inventory.setItem(2, this.muteItem(player, mic));
            inventory.setItem(4, giveBack);
            inventory.setItem(6, this.exit(player));
        }
        player.openInventory(inventory);
    }

    public void openBlock(Player player, BroadcastStation station, Microphone mic) {
        BroadcastGuiHolder holder = new BroadcastGuiHolder(BroadcastGuiHolder.View.BLOCK, station.jukebox(), mic.id(), null);
        Inventory inventory = this.create(player, holder, 9, this.micName(player, mic));
        inventory.setItem(0, this.micItem(player, mic, null));
        if (this.manager().canControl(player, station)) {
            inventory.setItem(2, this.volumeItem(player, mic));
            inventory.setItem(3, this.muteItem(player, mic));
            inventory.setItem(5, BroadcastGui.item(Material.LEVER, this.msg(player, "broadcast.gui.to_handheld", new Object[0]), this.msg(player, "broadcast.gui.to_handheld_lore", new Object[0])));
            inventory.setItem(6, BroadcastGui.item(Material.RED_CONCRETE, this.msg(player, "broadcast.gui.remove", new Object[0]), new String[0]));
        } else {
            inventory.setItem(4, this.muteItem(player, mic));
        }
        inventory.setItem(8, this.exit(player));
        player.openInventory(inventory);
    }

    public void openPass(Player player, BroadcastStation station, Microphone mic) {
        List<Player> targets = this.manager().passTargets(player, station);
        ArrayList<UUID> ids = new ArrayList<UUID>();
        for (Player target : targets) {
            if (ids.size() >= 45) break;
            ids.add(target.getUniqueId());
        }
        BroadcastGuiHolder holder = new BroadcastGuiHolder(BroadcastGuiHolder.View.PASS, station.jukebox(), mic.id(), ids);
        Inventory inventory = this.create(player, holder, 54, this.msg(player, "broadcast.gui.pass_title", new Object[0]));
        for (int i = 0; i < ids.size(); ++i) {
            Player target = Bukkit.getPlayer((UUID)((UUID)ids.get(i)));
            if (target == null) continue;
            inventory.setItem(i, BroadcastGui.head(target));
        }
        if (ids.isEmpty()) {
            inventory.setItem(22, BroadcastGui.item(Material.BARRIER, this.msg(player, "broadcast.gui.pass_nobody", new Object[0]), new String[0]));
        }
        inventory.setItem(45, BroadcastGui.item(Icons.pick(player, GuiHeads.BACK, Material.ARROW), this.msg(player, "broadcast.gui.back", new Object[0]), new String[0]));
        inventory.setItem(53, this.exit(player));
        player.openInventory(inventory);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        InventoryHolder inventoryHolder = event.getInventory().getHolder();
        if (!(inventoryHolder instanceof BroadcastGuiHolder)) {
            return;
        }
        BroadcastGuiHolder holder = (BroadcastGuiHolder)inventoryHolder;
        event.setCancelled(true);
        if (event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }
        HumanEntity humanEntity = event.getWhoClicked();
        if (!(humanEntity instanceof Player)) {
            return;
        }
        Player player = (Player)humanEntity;
        BroadcastStation station = this.manager().station(holder.jukebox());
        if (station == null) {
            player.closeInventory();
            player.sendMessage("\u00a7c" + this.msg(player, "broadcast.ended_short", new Object[0]));
            return;
        }
        Microphone mic = holder.mic() == null ? null : station.mic(holder.mic());
        int slot = event.getSlot();
        switch (holder.view()) {
            case STATION: {
                this.onStation(player, station, slot);
                break;
            }
            case MIC: {
                if (mic == null) break;
                this.onMic(player, station, mic, slot, event.isRightClick());
                break;
            }
            case LEVER: {
                if (mic == null) break;
                this.onLever(player, station, mic, slot, event.isRightClick());
                break;
            }
            case BLOCK: {
                if (mic == null) break;
                this.onBlock(player, station, mic, slot, event.isRightClick());
                break;
            }
            case PASS: {
                if (mic == null) break;
                this.onPass(player, station, mic, holder, slot);
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof BroadcastGuiHolder) {
            event.setCancelled(true);
        }
    }

    private void onStation(Player player, BroadcastStation station, int slot) {
        if (!this.manager().canControl(player, station)) {
            return;
        }
        int index = slot - 1;
        if (index >= 0 && index < 6) {
            if (index < station.mics().size()) {
                this.openMic(player, station, station.mics().get(index));
            }
            return;
        }
        switch (slot) {
            case 9: {
                this.plugin.getPlayerGuiManager().open(player, station.jukebox());
                break;
            }
            case 11: {
                if (!this.manager().createHandheld(player, station)) break;
                this.openStation(player, station.jukebox());
                break;
            }
            case 13: {
                player.closeInventory();
                this.manager().beginBlockSelection(player, station);
                break;
            }
            case 17: {
                player.closeInventory();
                break;
            }
        }
    }

    private void onMic(Player player, BroadcastStation station, Microphone mic, int slot, boolean right) {
        if (!this.manager().canControl(player, station)) {
            return;
        }
        switch (slot) {
            case 2: {
                this.manager().setVolume(station, mic, mic.volume() + (right ? -10 : 10));
                this.openMic(player, station, mic);
                break;
            }
            case 3: {
                this.manager().toggleMute(station, mic);
                this.openMic(player, station, mic);
                break;
            }
            case 5: {
                if (mic.mode() == Microphone.Mode.BLOCK) {
                    player.closeInventory();
                    this.manager().makeHandheld(player, station, mic);
                    return;
                }
                if (mic.holder() == null) {
                    this.manager().takeFor(player, station, mic);
                } else if (!mic.holder().equals(player.getUniqueId())) {
                    this.manager().forceReturn(station, mic);
                }
                this.openMic(player, station, mic);
                break;
            }
            case 7: {
                this.manager().removeMic(station, mic);
                this.openStation(player, station.jukebox());
                break;
            }
            case 9: {
                this.openStation(player, station.jukebox());
                break;
            }
            case 17: {
                player.closeInventory();
                break;
            }
        }
    }

    private void onLever(Player player, BroadcastStation station, Microphone mic, int slot, boolean right) {
        if (!player.getUniqueId().equals(mic.holder())) {
            player.closeInventory();
            return;
        }
        if (this.manager().canControl(player, station)) {
            switch (slot) {
                case 1: {
                    this.manager().setVolume(station, mic, mic.volume() + (right ? -10 : 10));
                    this.openLever(player, station, mic);
                    break;
                }
                case 2: {
                    this.manager().toggleMute(station, mic);
                    this.openLever(player, station, mic);
                    break;
                }
                case 3: {
                    this.openPass(player, station, mic);
                    break;
                }
                case 4: {
                    player.closeInventory();
                    this.manager().beginMoveToBlock(player, station, mic);
                    break;
                }
                case 5: {
                    player.closeInventory();
                    this.manager().returnToJukebox(player, station, mic);
                    break;
                }
                case 7: {
                    player.closeInventory();
                    break;
                }
            }
            return;
        }
        switch (slot) {
            case 2: {
                this.manager().toggleMute(station, mic);
                this.openLever(player, station, mic);
                break;
            }
            case 4: {
                player.closeInventory();
                this.manager().returnToJukebox(player, station, mic);
                break;
            }
            case 6: {
                player.closeInventory();
                break;
            }
        }
    }

    private void onBlock(Player player, BroadcastStation station, Microphone mic, int slot, boolean right) {
        if (mic.mode() != Microphone.Mode.BLOCK) {
            player.closeInventory();
            return;
        }
        if (slot == 8) {
            player.closeInventory();
            return;
        }
        if (!this.manager().canControl(player, station)) {
            if (slot == 4) {
                this.manager().toggleMute(station, mic);
                this.openBlock(player, station, mic);
            }
            return;
        }
        switch (slot) {
            case 2: {
                this.manager().setVolume(station, mic, mic.volume() + (right ? -10 : 10));
                this.openBlock(player, station, mic);
                break;
            }
            case 3: {
                this.manager().toggleMute(station, mic);
                this.openBlock(player, station, mic);
                break;
            }
            case 5: {
                player.closeInventory();
                this.manager().makeHandheld(player, station, mic);
                break;
            }
            case 6: {
                player.closeInventory();
                this.manager().removeMic(station, mic);
                break;
            }
        }
    }

    private void onPass(Player player, BroadcastStation station, Microphone mic, BroadcastGuiHolder holder, int slot) {
        if (slot == 45) {
            this.openLever(player, station, mic);
            return;
        }
        if (slot == 53) {
            player.closeInventory();
            return;
        }
        if (slot < 0 || slot >= holder.targets().size()) {
            return;
        }
        Player target = Bukkit.getPlayer((UUID)holder.targets().get(slot));
        player.closeInventory();
        if (target == null) {
            player.sendMessage("\u00a7c" + this.msg(player, "broadcast.pass_gone", new Object[0]));
            return;
        }
        this.manager().pass(player, station, mic, target);
    }

    private Inventory create(Player player, BroadcastGuiHolder holder, int size, String title) {
        Inventory inventory = Bukkit.createInventory((InventoryHolder)holder, (int)size, (String)title);
        holder.setInventory(inventory);
        ItemStack filler = BroadcastGui.item(Icons.pane(player, Material.BLACK_STAINED_GLASS_PANE), " ", new String[0]);
        for (int slot = 0; slot < size; ++slot) {
            inventory.setItem(slot, filler);
        }
        return inventory;
    }

    private String micName(Player player, Microphone mic) {
        return this.msg(player, "broadcast.item.name", mic.color().chat(), MicrophoneItems.label(this.plugin, player, mic));
    }

    private ItemStack micItem(Player player, Microphone mic, String hint) {
        ArrayList<String> lore = new ArrayList<String>();
        if (mic.mode() == Microphone.Mode.HANDHELD) {
            lore.add(this.msg(player, "broadcast.gui.mode_handheld", new Object[0]));
            lore.add(mic.holder() == null ? this.msg(player, "broadcast.gui.holder_none", new Object[0]) : this.msg(player, "broadcast.gui.holder", BroadcastGui.nameOf(mic.holder())));
        } else {
            Location at = mic.block();
            lore.add(this.msg(player, "broadcast.gui.mode_block", at.getBlockX() + " " + at.getBlockY() + " " + at.getBlockZ()));
        }
        lore.add(this.msg(player, "broadcast.gui.volume", mic.volume()));
        lore.add(this.msg(player, mic.muted() ? "broadcast.gui.muted" : "broadcast.gui.live", new Object[0]));
        if (hint != null) {
            lore.add(hint);
        }
        return BroadcastGui.item(mic.color().wool(), this.micName(player, mic), lore.toArray(new String[0]));
    }

    private ItemStack volumeItem(Player player, Microphone mic) {
        return BroadcastGui.item(Material.NOTE_BLOCK, this.msg(player, "broadcast.gui.volume", mic.volume()), this.msg(player, "broadcast.gui.volume_hint", new Object[0]));
    }

    private ItemStack muteItem(Player player, Microphone mic) {
        return BroadcastGui.item(mic.muted() ? Material.GRAY_DYE : Material.LIME_DYE, this.msg(player, mic.muted() ? "broadcast.gui.muted" : "broadcast.gui.live", new Object[0]), this.msg(player, "broadcast.gui.mute_hint", new Object[0]));
    }

    private ItemStack exit(Player player) {
        return BroadcastGui.item(Material.BARRIER, this.msg(player, "gui.exit.name", new Object[0]), new String[0]);
    }

    private static String nameOf(UUID id) {
        Player online = Bukkit.getPlayer((UUID)id);
        if (online != null) {
            return online.getName();
        }
        String name = Bukkit.getOfflinePlayer((UUID)id).getName();
        return name == null ? "?" : name;
    }

    private static ItemStack head(Player target) {
        ItemStack item = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta itemMeta = item.getItemMeta();
        if (itemMeta instanceof SkullMeta) {
            SkullMeta meta = (SkullMeta)itemMeta;
            meta.setOwningPlayer((OfflinePlayer)target);
            meta.setDisplayName("\u00a7f" + target.getName());
            item.setItemMeta((ItemMeta)meta);
        }
        return item;
    }

    private static ItemStack item(Material material, String name, String ... lore) {
        return BroadcastGui.item(new ItemStack(material), name, lore);
    }

    private static ItemStack item(ItemStack item, String name, String ... lore) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(name);
        if (lore.length > 0) {
            meta.setLore(List.of(lore));
        }
        item.setItemMeta(meta);
        return item;
    }
}

