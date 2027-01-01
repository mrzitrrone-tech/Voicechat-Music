/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Location
 *  org.bukkit.Material
 *  org.bukkit.block.Block
 *  org.bukkit.entity.Player
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.EventPriority
 *  org.bukkit.event.Listener
 *  org.bukkit.event.block.Action
 *  org.bukkit.event.block.BlockBreakEvent
 *  org.bukkit.event.block.BlockExplodeEvent
 *  org.bukkit.event.entity.EntityExplodeEvent
 *  org.bukkit.event.player.PlayerInteractEvent
 *  org.bukkit.inventory.EquipmentSlot
 */
package dev.valkdz.cdisc.feature.speaker;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.speaker.SpeakerGroup;
import dev.valkdz.cdisc.feature.speaker.SpeakerGroupManager;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

public final class SpeakerProtectionListener
implements Listener {
    private final Main plugin;

    public SpeakerProtectionListener(Main plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority=EventPriority.LOW, ignoreCancelled=true)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block block = e.getClickedBlock();
        if (block == null || block.getType() != Material.JUKEBOX) {
            return;
        }
        if (!this.plugin.getSpeakerGroupManager().isSpeaker(block)) {
            return;
        }
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) {
            return;
        }
        SpeakerGroup group = this.plugin.getSpeakerGroupManager().groupAt(block);
        Player player = e.getPlayer();
        player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, "speaker.is_speaker", group == null ? "?" : group.name()));
    }

    @EventHandler(priority=EventPriority.LOW, ignoreCancelled=true)
    public void onBreak(BlockBreakEvent e) {
        Block block = e.getBlock();
        if (block.getType() != Material.JUKEBOX) {
            return;
        }
        SpeakerGroupManager groups = this.plugin.getSpeakerGroupManager();
        SpeakerGroup group = groups.groupAt(block);
        if (group == null) {
            return;
        }
        Player player = e.getPlayer();
        if (!groups.canManage(player, group)) {
            e.setCancelled(true);
            player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, "speaker.protected", group.name()));
            return;
        }
        boolean wasMain = group.isMain(block.getLocation());
        String name = group.name();
        this.releaseMember(group, block);
        player.sendMessage("\u00a7e" + this.plugin.getMessageManager().get(player, wasMain ? "speaker.main_broken" : "speaker.speaker_broken", name));
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void onBlockExplode(BlockExplodeEvent e) {
        this.releaseExploded(e.blockList());
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void onEntityExplode(EntityExplodeEvent e) {
        this.releaseExploded(e.blockList());
    }

    private void releaseExploded(List<Block> blocks) {
        SpeakerGroupManager groups = this.plugin.getSpeakerGroupManager();
        for (Block block : List.copyOf(blocks)) {
            SpeakerGroup group;
            if (block.getType() != Material.JUKEBOX || (group = groups.groupAt(block)) == null) continue;
            this.releaseMember(group, block);
        }
    }

    private void releaseMember(SpeakerGroup group, Block block) {
        SpeakerGroupManager groups = this.plugin.getSpeakerGroupManager();
        Block main = group.main().getBlock();
        if (group.isMain(block.getLocation())) {
            for (Location speaker : group.speakers()) {
                this.plugin.getAudioPlayerManager().detachSpeakerLive(main, speaker.getBlock());
            }
        } else {
            this.plugin.getAudioPlayerManager().detachSpeakerLive(main, block);
        }
        groups.onMemberRemoved(block);
    }
}

