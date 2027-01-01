/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Location
 *  org.bukkit.World
 *  org.bukkit.entity.Entity
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.voice.anchor;

import dev.valkdz.cdisc.util.Tasks;
import dev.valkdz.cdisc.voice.anchor.AnchorType;
import java.lang.reflect.Method;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

public final class SoundAnchor {
    private static final Method TELEPORT_DURATION = SoundAnchor.resolveTeleportDuration();
    private static final double MOVED_ENOUGH = 1.0E-4;
    private final Plugin plugin;
    private volatile Entity entity;
    private final AnchorType type;
    private volatile Location sentTo;

    private static Method resolveTeleportDuration() {
        try {
            return Class.forName("org.bukkit.entity.Display").getMethod("setTeleportDuration", Integer.TYPE);
        }
        catch (ReflectiveOperationException e) {
            return null;
        }
    }

    SoundAnchor(Plugin plugin, Entity entity, AnchorType type) {
        this.plugin = plugin;
        this.entity = entity;
        this.type = type;
    }

    public Entity entity() {
        return this.entity;
    }

    public World world() {
        return this.entity.getWorld();
    }

    public boolean inWorld(World world) {
        return world != null && this.entity.getWorld().equals((Object)world);
    }

    void replaceEntity(Entity fresh) {
        Entity old = this.entity;
        this.entity = fresh;
        this.sentTo = null;
        Tasks.onEntity(this.plugin, old, () -> {
            if (old.getVehicle() != null) {
                old.leaveVehicle();
            }
            old.remove();
        });
    }

    public AnchorType type() {
        return this.type;
    }

    public boolean isAlive() {
        return this.entity.isValid() && !this.entity.isDead();
    }

    public void parkAt(Location location) {
        Entity riding = this.entity;
        Tasks.onEntity(this.plugin, riding, () -> {
            if (!this.isAlive()) {
                return;
            }
            if (riding.getVehicle() != null) {
                riding.leaveVehicle();
            }
            this.sentTo = location.clone();
            Tasks.teleport(riding, location);
        });
    }

    public void rideOn(Entity carrier) {
        Entity rider = this.entity;
        Tasks.onEntity(this.plugin, carrier, () -> {
            if (!this.isAlive()) {
                return;
            }
            if (rider.getVehicle() == carrier) {
                return;
            }
            if (rider.getVehicle() != null) {
                rider.leaveVehicle();
            }
            this.sentTo = null;
            carrier.addPassenger(rider);
        });
    }

    public void followAt(Location location) {
        if (!this.moved(location)) {
            return;
        }
        Entity moving = this.entity;
        Tasks.onEntity(this.plugin, moving, () -> {
            if (!this.isAlive()) {
                return;
            }
            if (moving.getVehicle() != null) {
                moving.leaveVehicle();
            }
            this.sentTo = location.clone();
            Tasks.teleport(moving, location);
        });
    }

    private boolean moved(Location to) {
        if (this.sentTo == null) {
            return true;
        }
        World from = this.sentTo.getWorld();
        return from == null || from != to.getWorld() || this.sentTo.distanceSquared(to) > 1.0E-4;
    }

    public void setTeleportSmoothing(int ticks) {
        if (TELEPORT_DURATION == null || !this.isAlive()) {
            return;
        }
        try {
            TELEPORT_DURATION.invoke((Object)this.entity, ticks);
        }
        catch (IllegalArgumentException | ReflectiveOperationException exception) {
            // empty catch block
        }
    }

    public void remove() {
        Entity going = this.entity;
        this.sentTo = null;
        Tasks.onEntity(this.plugin, going, () -> {
            if (going.getVehicle() != null) {
                going.leaveVehicle();
            }
            going.remove();
        });
    }
}

