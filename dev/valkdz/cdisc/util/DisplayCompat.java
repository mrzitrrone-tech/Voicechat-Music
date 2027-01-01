/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.entity.Entity
 */
package dev.valkdz.cdisc.util;

import java.lang.reflect.Method;
import org.bukkit.entity.Entity;

public final class DisplayCompat {
    private static final Method TELEPORT_DURATION = DisplayCompat.resolve();

    private DisplayCompat() {
    }

    private static Method resolve() {
        try {
            return Class.forName("org.bukkit.entity.Display").getMethod("setTeleportDuration", Integer.TYPE);
        }
        catch (ReflectiveOperationException e) {
            return null;
        }
    }

    public static void setTeleportDuration(Entity entity, int ticks) {
        if (TELEPORT_DURATION == null || entity == null || entity.isDead()) {
            return;
        }
        try {
            TELEPORT_DURATION.invoke((Object)entity, ticks);
        }
        catch (IllegalArgumentException | ReflectiveOperationException exception) {
            // empty catch block
        }
    }
}

