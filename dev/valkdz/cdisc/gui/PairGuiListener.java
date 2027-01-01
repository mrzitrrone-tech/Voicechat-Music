/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.ChatColor
 *  org.bukkit.Location
 *  org.bukkit.Material
 *  org.bukkit.block.Block
 *  org.bukkit.entity.HumanEntity
 *  org.bukkit.entity.Player
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.EventPriority
 *  org.bukkit.event.Listener
 *  org.bukkit.event.inventory.InventoryClickEvent
 *  org.bukkit.event.player.AsyncPlayerChatEvent
 *  org.bukkit.event.player.PlayerQuitEvent
 *  org.bukkit.inventory.InventoryHolder
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.gui;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.speaker.SpeakerGroup;
import dev.valkdz.cdisc.feature.speaker.SpeakerGroupManager;
import dev.valkdz.cdisc.feature.speaker.SpeakerSettings;
import dev.valkdz.cdisc.gui.PairGuiHolder;
import dev.valkdz.cdisc.util.Chat;
import dev.valkdz.cdisc.util.Tasks;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.plugin.Plugin;

public final class PairGuiListener
implements Listener {
    private static final int MAX_NAME_LENGTH = 24;
    private final Main plugin;

    public PairGuiListener(Main plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        InventoryHolder inventoryHolder = e.getInventory().getHolder();
        if (!(inventoryHolder instanceof PairGuiHolder)) {
            return;
        }
        PairGuiHolder holder = (PairGuiHolder)inventoryHolder;
        HumanEntity humanEntity = e.getWhoClicked();
        if (!(humanEntity instanceof Player)) {
            return;
        }
        Player player = (Player)humanEntity;
        e.setCancelled(true);
        int raw = e.getRawSlot();
        if (raw < 0 || raw >= e.getView().getTopInventory().getSize()) {
            return;
        }
        switch (holder.getMode()) {
            case MANAGE: {
                this.handleManage(holder, player, raw);
                break;
            }
            case PICKER: {
                this.handlePicker(holder, player, raw);
                break;
            }
            case SETTINGS: {
                this.handleSettings(holder, player, raw, e.isRightClick());
            }
        }
    }

    private void handleSettings(PairGuiHolder holder, Player player, int raw, boolean rightClick) {
        SpeakerSettings updated;
        boolean standalone;
        SpeakerGroupManager groups = this.plugin.getSpeakerGroupManager();
        SpeakerGroup group = groups.groupAt(holder.getAnchor());
        Block subject = holder.getSubject();
        if (subject == null) {
            player.closeInventory();
            return;
        }
        boolean bl = standalone = group == null;
        if (!standalone && !groups.canManage(player, group)) {
            player.closeInventory();
            this.msg(player, "\u00a7c", "speaker.protected", group.name());
            return;
        }
        if (raw == 0) {
            if (standalone) {
                this.plugin.getPlayerGuiManager().open(player, subject);
            } else {
                this.plugin.getPairGuiManager().openManage(player, holder.getAnchor());
            }
            return;
        }
        if (raw == 6) {
            if (standalone || group.isMain(subject.getLocation())) {
                return;
            }
            this.promote(player, group, subject);
            return;
        }
        if (raw == 5) {
            if (standalone || group.isMain(subject.getLocation())) {
                return;
            }
            this.unlink(player, group, subject);
            return;
        }
        if (raw == 1) {
            this.plugin.getPairGuiManager().promptForTag(player, subject);
            return;
        }
        SpeakerSettings settings = SpeakerSettings.of(subject);
        switch (raw) {
            case 2: {
                SpeakerSettings speakerSettings = settings.withChannel(settings.channel().next());
                break;
            }
            case 3: {
                SpeakerSettings speakerSettings;
                if (rightClick) {
                    speakerSettings = settings.quieter();
                    break;
                }
                speakerSettings = settings.louder();
                break;
            }
            case 4: {
                SpeakerSettings speakerSettings = settings.withParticles(!settings.particles());
                break;
            }
            default: {
                SpeakerSettings speakerSettings = updated = null;
            }
        }
        if (updated == null) {
            return;
        }
        SpeakerSettings.store(subject, updated);
        if (standalone) {
            this.plugin.getAudioPlayerManager().applySpeakerSettings(subject);
        } else {
            this.plugin.getAudioPlayerManager().applySpeakerSettings(group.main().getBlock(), subject);
        }
        this.plugin.getPairGuiManager().openSettings(player, holder.getAnchor(), subject);
    }

    private void handleManage(PairGuiHolder holder, Player player, int raw) {
        SpeakerGroupManager groups = this.plugin.getSpeakerGroupManager();
        SpeakerGroup group = groups.groupAt(holder.getAnchor());
        if (group == null) {
            player.closeInventory();
            return;
        }
        if (!groups.canManage(player, group)) {
            player.closeInventory();
            this.msg(player, "\u00a7c", "speaker.protected", group.name());
            return;
        }
        if (raw == 0) {
            this.plugin.getQueueGuiManager().open(player, holder.getAnchor());
            return;
        }
        if (raw == 4) {
            this.plugin.getPairGuiManager().openPicker(player, group.main().getBlock());
            return;
        }
        if (raw == 6) {
            this.dissolve(player, group);
            return;
        }
        Block target = holder.targetAt(raw - 9);
        if (target == null) {
            return;
        }
        this.plugin.getPairGuiManager().openSettings(player, group.main().getBlock(), target);
    }

    private void handlePicker(PairGuiHolder holder, Player player, int raw) {
        if (raw == 0) {
            this.plugin.getPairGuiManager().openManage(player, holder.getAnchor());
            return;
        }
        Block target = holder.targetAt(raw - 9);
        if (target == null) {
            return;
        }
        SpeakerGroupManager groups = this.plugin.getSpeakerGroupManager();
        SpeakerGroup group = groups.groupAt(holder.getAnchor());
        if (group == null) {
            player.closeInventory();
            return;
        }
        if (!groups.canManage(player, group)) {
            player.closeInventory();
            this.msg(player, "\u00a7c", "speaker.protected", group.name());
            return;
        }
        if (target.getType() != Material.JUKEBOX) {
            this.msg(player, "\u00a7c", "command.pair.no_jukebox", new String[0]);
            this.plugin.getPairGuiManager().openPicker(player, holder.getAnchor());
            return;
        }
        if (!this.plugin.getRegionGuard().require(player, target)) {
            this.plugin.getPairGuiManager().openPicker(player, holder.getAnchor());
            return;
        }
        SpeakerGroupManager.PairResult check = groups.canAdd(group, target);
        if (check != SpeakerGroupManager.PairResult.OK) {
            this.reject(player, check, target);
            this.plugin.getPairGuiManager().openPicker(player, holder.getAnchor());
            return;
        }
        groups.addSpeaker(group, target);
        this.plugin.getAudioPlayerManager().attachSpeakerLive(group.main().getBlock(), target);
        this.ok(player, "command.pair.added", group.name(), String.valueOf(group.size()));
        this.plugin.getPairGuiManager().openPicker(player, holder.getAnchor());
    }

    private void promote(Player player, SpeakerGroup group, Block target) {
        this.plugin.getAudioPlayerManager().stopPlaying(group.main().getBlock(), this.plugin.getAudioPlayerManager().getGeneration(group.main().getBlock()));
        this.plugin.getSpeakerGroupManager().promote(group, target);
        this.ok(player, "gui.pair.promoted", new String[0]);
        this.plugin.getPairGuiManager().openManage(player, target);
    }

    private void unlink(Player player, SpeakerGroup group, Block target) {
        this.plugin.getAudioPlayerManager().detachSpeakerLive(group.main().getBlock(), target);
        this.plugin.getSpeakerGroupManager().removeSpeaker(group, target);
        this.ok(player, "command.pair.removed", group.name());
        this.plugin.getPairGuiManager().openManage(player, group.main().getBlock());
    }

    private void dissolve(Player player, SpeakerGroup group) {
        Block main = group.main().getBlock();
        for (Location speaker : group.speakers()) {
            this.plugin.getAudioPlayerManager().detachSpeakerLive(main, speaker.getBlock());
        }
        String name = group.name();
        this.plugin.getSpeakerGroupManager().dissolve(group);
        player.closeInventory();
        this.ok(player, "command.pair.dissolved", name);
    }

    @EventHandler(priority=EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent e) {
        Player player = e.getPlayer();
        Block naming = this.plugin.getPairGuiManager().getAwaitingName(player);
        Block tagging = this.plugin.getPairGuiManager().getAwaitingTag(player);
        if (naming == null && tagging == null) {
            return;
        }
        e.setCancelled(true);
        this.plugin.getPairGuiManager().cancelNaming(player);
        String typed = e.getMessage().trim();
        if (typed.equals(".")) {
            return;
        }
        if (naming != null) {
            Tasks.region((Plugin)this.plugin, naming, () -> this.createNamed(player, naming, typed));
        } else {
            Tasks.region((Plugin)this.plugin, tagging, () -> this.renameSpeaker(player, tagging, typed));
        }
    }

    private void renameSpeaker(Player player, Block block, String typed) {
        if (!player.isOnline()) {
            return;
        }
        String name = ChatColor.stripColor((String)typed);
        if (name.isEmpty() || name.length() > 24) {
            this.msg(player, "\u00a7c", "command.pair.tag_too_long", String.valueOf(24));
            return;
        }
        if (block.getType() != Material.JUKEBOX) {
            this.msg(player, "\u00a7c", "command.pair.no_jukebox", new String[0]);
            return;
        }
        SpeakerGroup group = this.plugin.getSpeakerGroupManager().groupAt(block);
        if (group != null && !this.plugin.getSpeakerGroupManager().canManage(player, group)) {
            this.msg(player, "\u00a7c", "speaker.protected", group.name());
            return;
        }
        SpeakerSettings.store(block, SpeakerSettings.of(block).withTag(name));
        this.ok(player, "command.pair.tag_set", name);
        if (group != null) {
            this.plugin.getPairGuiManager().openSettings(player, group.main().getBlock(), block);
        }
    }

    private void createNamed(Player player, Block block, String typed) {
        if (!player.isOnline()) {
            return;
        }
        String name = ChatColor.stripColor((String)typed);
        if (name.isEmpty() || name.length() > 24) {
            this.msg(player, "\u00a7c", "gui.pair.name_invalid", String.valueOf(24));
            return;
        }
        SpeakerGroupManager groups = this.plugin.getSpeakerGroupManager();
        if (groups.byName(name) != null) {
            this.msg(player, "\u00a7c", "command.pair.name_taken", name);
            return;
        }
        if (block.getType() != Material.JUKEBOX) {
            this.msg(player, "\u00a7c", "command.pair.no_jukebox", new String[0]);
            return;
        }
        if (groups.groupAt(block) != null) {
            this.msg(player, "\u00a7c", "command.pair.already_paired", new String[0]);
            return;
        }
        groups.create(name, player.getUniqueId(), block);
        this.ok(player, "command.pair.created", name);
        this.plugin.getPairGuiManager().openPicker(player, block);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        this.plugin.getPairGuiManager().cancelNaming(e.getPlayer());
    }

    private void reject(Player player, SpeakerGroupManager.PairResult result, Block block) {
        switch (result) {
            case DISABLED: {
                this.msg(player, "\u00a7c", "command.pair.disabled", new String[0]);
                break;
            }
            case ALREADY_PAIRED: {
                SpeakerGroup taken = this.plugin.getSpeakerGroupManager().groupAt(block);
                if (taken == null) {
                    this.msg(player, "\u00a7c", "command.pair.already_paired", new String[0]);
                    break;
                }
                this.msg(player, "\u00a7c", "command.pair.already_paired_by", taken.name());
                break;
            }
            case DIFFERENT_WORLD: {
                this.msg(player, "\u00a7c", "command.pair.different_world", new String[0]);
                break;
            }
            case TOO_FAR: {
                this.msg(player, "\u00a7c", "command.pair.too_far", String.valueOf(this.plugin.cdiscConfig().getSpeakerMaxDistance()));
                break;
            }
            case BUSY: {
                this.msg(player, "\u00a7c", "command.pair.busy", new String[0]);
                break;
            }
            case GROUP_FULL: {
                this.msg(player, "\u00a7c", "command.pair.group_full", String.valueOf(this.plugin.cdiscConfig().getSpeakerMaxPerGroup()));
                break;
            }
            default: {
                this.msg(player, "\u00a7c", "command.pair.add_failed", new String[0]);
            }
        }
    }

    private void msg(Player player, String colour, String key, String ... args) {
        player.sendMessage(colour + this.plugin.getMessageManager().get(player, key, args));
    }

    private void ok(Player player, String key, String ... args) {
        Chat.actionBar(player, "\u00a7a" + this.plugin.getMessageManager().get(player, key, args));
    }
}

