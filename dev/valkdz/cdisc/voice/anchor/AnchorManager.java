/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Location
 *  org.bukkit.Material
 *  org.bukkit.NamespacedKey
 *  org.bukkit.World
 *  org.bukkit.block.Block
 *  org.bukkit.entity.ArmorStand
 *  org.bukkit.entity.BlockDisplay
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Marker
 *  org.bukkit.persistence.PersistentDataType
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.voice.anchor;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.util.Tasks;
import dev.valkdz.cdisc.voice.anchor.AnchorType;
import dev.valkdz.cdisc.voice.anchor.SoundAnchor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Marker;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

public final class AnchorManager {
    private static final String TAG_VALUE = "cdisc-sound-anchor";
    private final Main plugin;
    private final NamespacedKey anchorKey;

    public AnchorManager(Main plugin) {
        this.plugin = plugin;
        this.anchorKey = new NamespacedKey((Plugin)plugin, "cdisc_sound_anchor");
    }

    public SoundAnchor createFor(Block block) {
        return this.createAt(block.getLocation().add(0.5, 0.5, 0.5));
    }

    public SoundAnchor createAt(Location location) {
        AnchorType type = this.plugin.cdiscConfig().getAnchorType();
        return new SoundAnchor((Plugin)this.plugin, this.spawn(type, location), type);
    }

    public void moveTo(SoundAnchor anchor, Location location) {
        anchor.replaceEntity(this.spawn(anchor.type(), location));
    }

    private Entity spawn(AnchorType type, Location location) {
        World world = location.getWorld();
        return switch (type) {
            default -> throw new IncompatibleClassChangeError();
            case AnchorType.BLOCK_DISPLAY -> (BlockDisplay)world.spawn(location, BlockDisplay.class, display -> {
                display.setBlock(Material.AIR.createBlockData());
                this.prepare((Entity)display);
            });
            case AnchorType.MARKER -> (Marker)world.spawn(location, Marker.class, this::prepare);
            case AnchorType.ARMOR_STAND -> (ArmorStand)world.spawn(location, ArmorStand.class, stand -> {
                stand.setVisible(false);
                stand.setMarker(true);
                stand.setGravity(false);
                stand.setInvulnerable(true);
                this.prepare((Entity)stand);
            });
        };
    }

    private void prepare(Entity entity) {
        entity.setPersistent(false);
        entity.setSilent(true);
        entity.getPersistentDataContainer().set(this.anchorKey, PersistentDataType.STRING, (Object)TAG_VALUE);
    }

    public boolean isAnchor(Entity entity) {
        return entity.getPersistentDataContainer().has(this.anchorKey, PersistentDataType.STRING);
    }

    public int sweepOrphans() {
        if (Tasks.isFolia()) {
            return 0;
        }
        int removed = 0;
        for (World world : this.plugin.getServer().getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (!this.isAnchor(entity)) continue;
                entity.remove();
                ++removed;
            }
        }
        return removed;
    }
}

