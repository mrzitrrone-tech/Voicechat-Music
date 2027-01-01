/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.Effect
 *  org.bukkit.Location
 *  org.bukkit.Material
 *  org.bukkit.SoundCategory
 *  org.bukkit.block.Block
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Parrot
 *  org.bukkit.entity.Player
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.EventPriority
 *  org.bukkit.event.Listener
 *  org.bukkit.event.player.PlayerQuitEvent
 *  org.bukkit.plugin.Plugin
 *  org.bukkit.util.BoundingBox
 */
package dev.valkdz.cdisc.jukebox;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.api.event.PlaybackStopEvent;
import dev.valkdz.cdisc.api.event.TrackStartEvent;
import dev.valkdz.cdisc.jukebox.packet.WorldEventPacketInterceptor;
import dev.valkdz.cdisc.util.Chat;
import dev.valkdz.cdisc.util.Tasks;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.SoundCategory;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Parrot;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.BoundingBox;

public class ParrotDance
implements Listener {
    private static final int RECORD_START = 1010;
    private static final int RECORD_STOP = 1011;
    private static final double RANGE = 64.0;
    private static final double PARROT_REACH = 3.0;
    private static final Material SILENT_START_DISC = Material.MUSIC_DISC_PIGSTEP;
    private static final String SILENT_START_SOUND = "minecraft:music_disc.pigstep";
    private static final long MUTE_PERIOD = 4L;
    private static final long MUTE_FOR = 60L;
    private final Main plugin;
    private final Set<Pass> passes = ConcurrentHashMap.newKeySet();
    private final Map<Block, Set<UUID>> audiences = new ConcurrentHashMap<Block, Set<UUID>>();
    private volatile int startData = -1;

    public ParrotDance(Main plugin) {
        this.plugin = plugin;
    }

    public boolean passes(Player player, int effectId, int x, int y, int z, int data) {
        if (effectId == 1010 && this.startData >= 0 && data != this.startData) {
            return false;
        }
        if (!this.passes.remove(new Pass(player.getUniqueId(), effectId, x, y, z))) {
            return false;
        }
        if (effectId == 1010) {
            this.startData = data;
        }
        return true;
    }

    @EventHandler(priority=EventPriority.MONITOR)
    public void onTrackStart(TrackStartEvent event) {
        Block block = event.getJukebox();
        if (block.getType() != Material.JUKEBOX) {
            return;
        }
        BoundingBox reach = BoundingBox.of((Block)block).expand(3.0);
        if (block.getWorld().getNearbyEntities(reach, Parrot.class::isInstance).isEmpty()) {
            return;
        }
        Location at = block.getLocation();
        Location center = at.clone().add(0.5, 0.5, 0.5);
        Set audience = this.audiences.computeIfAbsent(block, b -> ConcurrentHashMap.newKeySet());
        for (Player player : block.getWorld().getPlayers()) {
            if (player.getLocation().distanceSquared(center) > 4096.0) continue;
            audience.add(player.getUniqueId());
            Tasks.entity((Plugin)this.plugin, (Entity)player, () -> this.startDance(player, at));
        }
    }

    @EventHandler(priority=EventPriority.MONITOR)
    public void onPlaybackStop(PlaybackStopEvent event) {
        Set<UUID> audience = this.audiences.remove(event.getJukebox());
        if (audience == null) {
            return;
        }
        Location at = event.getJukebox().getLocation();
        for (UUID id : audience) {
            Player player = Bukkit.getPlayer((UUID)id);
            if (player == null || !player.getWorld().equals((Object)at.getWorld())) continue;
            Tasks.entity((Plugin)this.plugin, (Entity)player, () -> this.stopDance(player, at));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        this.passes.removeIf(pass -> pass.player().equals(id));
        this.audiences.values().forEach(audience -> audience.remove(id));
    }

    private void startDance(Player player, Location at) {
        Tasks.Handle[] mute;
        if (!player.isOnline()) {
            return;
        }
        Pass pass = ParrotDance.pass(player, 1010, at);
        this.passes.add(pass);
        try {
            player.playEffect(at, Effect.RECORD_PLAY, (Object)SILENT_START_DISC);
        }
        catch (RuntimeException e) {
            this.passes.remove(pass);
            return;
        }
        Chat.clearActionBar(player);
        long[] elapsed = new long[]{0L};
        mute = new Tasks.Handle[]{Tasks.entityTimer((Plugin)this.plugin, (Entity)player, () -> {
            player.stopSound(SILENT_START_SOUND, SoundCategory.RECORDS);
            elapsed[0] = elapsed[0] + 4L;
            if (elapsed[0] >= 60L && mute[0] != null) {
                mute[0].cancel();
            }
        }, 1L, 4L)};
    }

    private void stopDance(Player player, Location at) {
        if (!player.isOnline()) {
            return;
        }
        Pass pass = ParrotDance.pass(player, 1011, at);
        this.passes.add(pass);
        if (!WorldEventPacketInterceptor.send(player, 1011, at.getBlockX(), at.getBlockY(), at.getBlockZ(), 0)) {
            this.passes.remove(pass);
        }
    }

    private static Pass pass(Player player, int effectId, Location at) {
        return new Pass(player.getUniqueId(), effectId, at.getBlockX(), at.getBlockY(), at.getBlockZ());
    }

    private record Pass(UUID player, int effectId, int x, int y, int z) {
    }
}

