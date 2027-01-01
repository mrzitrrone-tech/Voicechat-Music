/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Location
 *  org.bukkit.Material
 *  org.bukkit.Particle
 *  org.bukkit.World
 *  org.bukkit.block.Block
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.feature.speaker;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.speaker.SpeakerGroup;
import dev.valkdz.cdisc.feature.speaker.SpeakerSettings;
import dev.valkdz.cdisc.util.Tasks;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.plugin.Plugin;

public final class SpeakerParticles {
    private final Main plugin;
    private Tasks.Handle task;

    public SpeakerParticles(Main plugin) {
        this.plugin = plugin;
    }

    public void start() {
        long period = Math.max(20L, (long)this.plugin.cdiscConfig().getPortableParticleTicks());
        this.task = Tasks.globalTimer((Plugin)this.plugin, this::emit, period, period);
    }

    public void stop() {
        if (this.task != null) {
            this.task.cancel();
            this.task = null;
        }
    }

    private void emit() {
        for (SpeakerGroup group : this.plugin.getSpeakerGroupManager().all()) {
            Tasks.inRegion((Plugin)this.plugin, group.main(), () -> this.emitGroup(group));
        }
    }

    private void emitGroup(SpeakerGroup group) {
        Block main = SpeakerParticles.blockIfLoaded(group.main());
        if (main == null || !this.plugin.getAudioPlayerManager().hasActiveSession(main)) {
            return;
        }
        this.emitAt(main);
        for (Location speaker : group.speakers()) {
            Tasks.inRegion((Plugin)this.plugin, speaker, () -> {
                Block block = SpeakerParticles.blockIfLoaded(speaker);
                if (block != null) {
                    this.emitAt(block);
                }
            });
        }
    }

    private void emitAt(Block block) {
        if (block.getType() != Material.JUKEBOX) {
            return;
        }
        if (!SpeakerSettings.of(block).particles()) {
            return;
        }
        World world = block.getWorld();
        world.spawnParticle(Particle.NOTE, block.getLocation().add(0.5, 1.2, 0.5), 1, 0.2, 0.0, 0.2, 1.0);
    }

    private static Block blockIfLoaded(Location location) {
        World world = location.getWorld();
        if (world == null) {
            return null;
        }
        if (!world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) {
            return null;
        }
        return location.getBlock();
    }
}

