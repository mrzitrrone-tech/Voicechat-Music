/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  io.netty.channel.Channel
 *  org.bukkit.entity.Player
 */
package dev.valkdz.cdisc.jukebox.packet;

import io.netty.channel.Channel;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.logging.Logger;
import org.bukkit.entity.Player;

public final class PlayerChannelUtils {
    private static final Logger LOGGER = Logger.getLogger("CDisc");
    private static volatile Resolver resolver;
    private static volatile boolean resolutionFailed;

    private PlayerChannelUtils() {
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     * Enabled force condition propagation
     * Lifted jumps to return sites
     */
    public static Channel getChannel(Player player) {
        if (resolutionFailed) {
            return null;
        }
        try {
            if (resolver != null) return resolver.resolve(player);
            Class<PlayerChannelUtils> clazz = PlayerChannelUtils.class;
            synchronized (PlayerChannelUtils.class) {
                if (resolver != null || (resolver = PlayerChannelUtils.buildResolver(player)) != null) return resolver.resolve(player);
                resolutionFailed = true;
                // ** MonitorExit[var1_1] (shouldn't be in output)
                return null;
            }
        }
        catch (Exception e) {
            LOGGER.warning("[CDisc] Failed to resolve player channel via reflection: " + String.valueOf(e));
            resolutionFailed = true;
            return null;
        }
    }

    public static boolean isUnsupported() {
        return resolutionFailed;
    }

    private static Resolver buildResolver(Player samplePlayer) throws Exception {
        Method getHandle = PlayerChannelUtils.findNoArgMethodByName(samplePlayer.getClass(), "getHandle");
        if (getHandle == null) {
            return null;
        }
        getHandle.setAccessible(true);
        Object nmsPlayer = getHandle.invoke((Object)samplePlayer, new Object[0]);
        if (nmsPlayer == null) {
            return null;
        }
        FieldPath path = PlayerChannelUtils.findPathToFieldOfType(nmsPlayer, Channel.class, 4);
        if (path == null) {
            return null;
        }
        return new Resolver(getHandle, path);
    }

    private static FieldPath findPathToFieldOfType(Object root, Class<?> targetType, int maxDepth) {
        return PlayerChannelUtils.search(root, targetType, maxDepth, new HashSet<Object>());
    }

    private static FieldPath search(Object current, Class<?> targetType, int depthLeft, Set<Object> visited) {
        if (current == null) {
            return null;
        }
        if (!visited.add(current)) {
            return null;
        }
        Class<?> klass = current.getClass();
        for (Field f : PlayerChannelUtils.allFields(klass)) {
            if (Modifier.isStatic(f.getModifiers()) || !targetType.isAssignableFrom(f.getType()) || !PlayerChannelUtils.tryMakeAccessible(f)) continue;
            return new FieldPath(new Field[]{f});
        }
        if (depthLeft <= 0) {
            return null;
        }
        for (Field f : PlayerChannelUtils.allFields(klass)) {
            FieldPath sub;
            Object value;
            if (Modifier.isStatic(f.getModifiers()) || PlayerChannelUtils.isTrivial(f.getType()) || PlayerChannelUtils.isOutOfScope(f.getType()) || !PlayerChannelUtils.tryMakeAccessible(f)) continue;
            try {
                value = f.get(current);
            }
            catch (Exception e) {
                continue;
            }
            if (value == null || PlayerChannelUtils.isOutOfScope(value.getClass())) continue;
            try {
                sub = PlayerChannelUtils.search(value, targetType, depthLeft - 1, visited);
            }
            catch (Exception e) {
                continue;
            }
            if (sub == null) continue;
            Field[] combined = new Field[sub.chain.length + 1];
            combined[0] = f;
            System.arraycopy(sub.chain, 0, combined, 1, sub.chain.length);
            return new FieldPath(combined);
        }
        return null;
    }

    private static boolean isOutOfScope(Class<?> type) {
        String name = type.getName();
        return name.startsWith("java.") || name.startsWith("javax.") || name.startsWith("jdk.") || name.startsWith("sun.");
    }

    private static boolean tryMakeAccessible(Field f) {
        try {
            f.setAccessible(true);
            return true;
        }
        catch (Exception e) {
            return false;
        }
    }

    private static boolean isTrivial(Class<?> type) {
        return type.isPrimitive() || type == String.class || type.isEnum() || Number.class.isAssignableFrom(type) || Boolean.class.isAssignableFrom(type) || type.isArray();
    }

    private static Field[] allFields(Class<?> klass) {
        ArrayList<Field> fields = new ArrayList<Field>();
        for (Class<?> c = klass; c != null && c != Object.class; c = c.getSuperclass()) {
            fields.addAll(Arrays.asList(c.getDeclaredFields()));
        }
        return fields.toArray(new Field[0]);
    }

    private static Method findNoArgMethodByName(Class<?> klass, String name) {
        for (Class<?> c = klass; c != null; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (!m.getName().equals(name) || m.getParameterCount() != 0) continue;
                return m;
            }
        }
        return null;
    }

    static {
        resolutionFailed = false;
    }

    private record Resolver(Method getHandle, FieldPath path) {
        Channel resolve(Player player) throws Exception {
            Object cur = this.getHandle.invoke((Object)player, new Object[0]);
            for (Field f : this.path.chain()) {
                if (cur == null) {
                    return null;
                }
                cur = f.get(cur);
            }
            return cur instanceof Channel ? (Channel)cur : null;
        }
    }

    private record FieldPath(Field[] chain) {
    }
}

