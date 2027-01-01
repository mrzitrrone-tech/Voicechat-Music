/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.Location
 *  org.bukkit.block.Block
 *  org.bukkit.entity.Entity
 *  org.bukkit.plugin.Plugin
 *  org.bukkit.scheduler.BukkitTask
 */
package dev.valkdz.cdisc.util;

import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

public final class Tasks {
    private static final boolean FOLIA = Tasks.probeFolia();
    private static final Object GLOBAL = Tasks.scheduler("getGlobalRegionScheduler");
    private static final Object REGION = Tasks.scheduler("getRegionScheduler");
    private static final Object ASYNC = Tasks.scheduler("getAsyncScheduler");
    private static final Method GLOBAL_RUN = Tasks.on("GlobalRegionScheduler", "run", Plugin.class, Consumer.class);
    private static final Method GLOBAL_LATER = Tasks.on("GlobalRegionScheduler", "runDelayed", Plugin.class, Consumer.class, Long.TYPE);
    private static final Method GLOBAL_TIMER = Tasks.on("GlobalRegionScheduler", "runAtFixedRate", Plugin.class, Consumer.class, Long.TYPE, Long.TYPE);
    private static final Method REGION_RUN = Tasks.on("RegionScheduler", "run", Plugin.class, Location.class, Consumer.class);
    private static final Method REGION_LATER = Tasks.on("RegionScheduler", "runDelayed", Plugin.class, Location.class, Consumer.class, Long.TYPE);
    private static final Method ENTITY_SCHEDULER = Tasks.entityScheduler();
    private static final Method ENTITY_RUN = Tasks.on("EntityScheduler", "run", Plugin.class, Consumer.class, Runnable.class);
    private static final Method ENTITY_LATER = Tasks.on("EntityScheduler", "runDelayed", Plugin.class, Consumer.class, Runnable.class, Long.TYPE);
    private static final Method ENTITY_TIMER = Tasks.on("EntityScheduler", "runAtFixedRate", Plugin.class, Consumer.class, Runnable.class, Long.TYPE, Long.TYPE);
    private static final Method ASYNC_NOW = Tasks.on("AsyncScheduler", "runNow", Plugin.class, Consumer.class);
    private static final Method ASYNC_LATER = Tasks.on("AsyncScheduler", "runDelayed", Plugin.class, Consumer.class, Long.TYPE, TimeUnit.class);
    private static final Method ASYNC_TIMER = Tasks.on("AsyncScheduler", "runAtFixedRate", Plugin.class, Consumer.class, Long.TYPE, Long.TYPE, TimeUnit.class);
    private static final Method TASK_CANCEL = Tasks.on("ScheduledTask", "cancel", new Class[0]);
    private static final Method TELEPORT_ASYNC = Tasks.teleportAsync();
    private static final Method OWNS_LOCATION = Tasks.ownerCheck(Location.class);
    private static final Method OWNS_ENTITY = Tasks.ownerCheck(Entity.class);

    private Tasks() {
    }

    public static boolean isFolia() {
        return FOLIA;
    }

    public static Handle global(Plugin plugin, Runnable work) {
        if (!FOLIA) {
            return Tasks.wrap(Bukkit.getScheduler().runTask(plugin, work));
        }
        return Tasks.call(GLOBAL, GLOBAL_RUN, plugin, Tasks.consumer(work));
    }

    public static Handle globalLater(Plugin plugin, Runnable work, long delayTicks) {
        if (!FOLIA) {
            return Tasks.wrap(Bukkit.getScheduler().runTaskLater(plugin, work, delayTicks));
        }
        return Tasks.call(GLOBAL, GLOBAL_LATER, plugin, Tasks.consumer(work), Tasks.atLeastOne(delayTicks));
    }

    public static Handle globalTimer(Plugin plugin, Runnable work, long delayTicks, long periodTicks) {
        if (!FOLIA) {
            return Tasks.wrap(Bukkit.getScheduler().runTaskTimer(plugin, work, delayTicks, periodTicks));
        }
        return Tasks.call(GLOBAL, GLOBAL_TIMER, plugin, Tasks.consumer(work), Tasks.atLeastOne(delayTicks), Tasks.atLeastOne(periodTicks));
    }

    public static Handle region(Plugin plugin, Block block, Runnable work) {
        return Tasks.region(plugin, block.getLocation(), work);
    }

    public static Handle region(Plugin plugin, Location where, Runnable work) {
        if (!FOLIA) {
            return Tasks.wrap(Bukkit.getScheduler().runTask(plugin, work));
        }
        return Tasks.call(REGION, REGION_RUN, plugin, where, Tasks.consumer(work));
    }

    public static Handle regionLater(Plugin plugin, Location where, Runnable work, long delayTicks) {
        if (!FOLIA) {
            return Tasks.wrap(Bukkit.getScheduler().runTaskLater(plugin, work, delayTicks));
        }
        return Tasks.call(REGION, REGION_LATER, plugin, where, Tasks.consumer(work), Tasks.atLeastOne(delayTicks));
    }

    public static Handle entity(Plugin plugin, Entity entity, Runnable work) {
        if (!FOLIA) {
            return Tasks.wrap(Bukkit.getScheduler().runTask(plugin, work));
        }
        return Tasks.call(Tasks.schedulerOf(entity), ENTITY_RUN, plugin, Tasks.consumer(work), null);
    }

    public static Handle entityLater(Plugin plugin, Entity entity, Runnable work, long delayTicks) {
        if (!FOLIA) {
            return Tasks.wrap(Bukkit.getScheduler().runTaskLater(plugin, work, delayTicks));
        }
        return Tasks.call(Tasks.schedulerOf(entity), ENTITY_LATER, plugin, Tasks.consumer(work), null, Tasks.atLeastOne(delayTicks));
    }

    public static Handle entityTimer(Plugin plugin, Entity entity, Runnable work, long delayTicks, long periodTicks) {
        if (!FOLIA) {
            return Tasks.wrap(Bukkit.getScheduler().runTaskTimer(plugin, work, delayTicks, periodTicks));
        }
        return Tasks.call(Tasks.schedulerOf(entity), ENTITY_TIMER, plugin, Tasks.consumer(work), null, Tasks.atLeastOne(delayTicks), Tasks.atLeastOne(periodTicks));
    }

    public static void inRegion(Plugin plugin, Location where, Runnable work) {
        if (Tasks.owns(where)) {
            work.run();
            return;
        }
        Tasks.region(plugin, where, work);
    }

    public static void inRegion(Plugin plugin, Block block, Runnable work) {
        Tasks.inRegion(plugin, block.getLocation(), work);
    }

    public static void onEntity(Plugin plugin, Entity entity, Runnable work) {
        if (Tasks.owns(entity)) {
            work.run();
            return;
        }
        Tasks.entity(plugin, entity, work);
    }

    public static Handle async(Plugin plugin, Runnable work) {
        if (!FOLIA) {
            return Tasks.wrap(Bukkit.getScheduler().runTaskAsynchronously(plugin, work));
        }
        return Tasks.call(ASYNC, ASYNC_NOW, plugin, Tasks.consumer(work));
    }

    public static Handle asyncLater(Plugin plugin, Runnable work, long delayTicks) {
        if (!FOLIA) {
            return Tasks.wrap(Bukkit.getScheduler().runTaskLaterAsynchronously(plugin, work, delayTicks));
        }
        return Tasks.call(ASYNC, ASYNC_LATER, new Object[]{plugin, Tasks.consumer(work), Tasks.atLeastOne(delayTicks) * 50L, TimeUnit.MILLISECONDS});
    }

    public static Handle asyncTimer(Plugin plugin, Runnable work, long delayTicks, long periodTicks) {
        if (!FOLIA) {
            return Tasks.wrap(Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, work, delayTicks, periodTicks));
        }
        return Tasks.call(ASYNC, ASYNC_TIMER, new Object[]{plugin, Tasks.consumer(work), Tasks.atLeastOne(delayTicks) * 50L, Tasks.atLeastOne(periodTicks) * 50L, TimeUnit.MILLISECONDS});
    }

    public static void teleport(Entity entity, Location where) {
        if (TELEPORT_ASYNC == null) {
            entity.teleport(where);
            return;
        }
        Tasks.invoke(entity, TELEPORT_ASYNC, where);
    }

    public static boolean owns(Location where) {
        if (!FOLIA) {
            return Bukkit.isPrimaryThread();
        }
        Object answer = Tasks.invoke(null, OWNS_LOCATION, where);
        return Boolean.TRUE.equals(answer);
    }

    public static boolean owns(Entity entity) {
        if (!FOLIA) {
            return Bukkit.isPrimaryThread();
        }
        Object answer = Tasks.invoke(null, OWNS_ENTITY, entity);
        return Boolean.TRUE.equals(answer);
    }

    private static Object schedulerOf(Entity entity) {
        if (ENTITY_SCHEDULER == null || entity == null) {
            return null;
        }
        try {
            return ENTITY_SCHEDULER.invoke((Object)entity, new Object[0]);
        }
        catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static Consumer<Object> consumer(Runnable work) {
        return ignored -> work.run();
    }

    private static long atLeastOne(long ticks) {
        return Math.max(1L, ticks);
    }

    private static Handle call(Object target, Method method, Object ... args) {
        Object task = Tasks.invoke(target, method, args);
        return () -> Tasks.invoke(task, TASK_CANCEL, new Object[0]);
    }

    private static Object invoke(Object target, Method method, Object ... args) {
        if (method == null) {
            return null;
        }
        try {
            return method.invoke(target, args);
        }
        catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static Handle wrap(BukkitTask task) {
        return () -> ((BukkitTask)task).cancel();
    }

    private static boolean probeFolia() {
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            return true;
        }
        catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    private static Object scheduler(String getter) {
        if (!FOLIA) {
            return null;
        }
        try {
            return Bukkit.class.getMethod(getter, new Class[0]).invoke(null, new Object[0]);
        }
        catch (LinkageError | ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static Method on(String type, String name, Class<?> ... parameters) {
        if (!FOLIA) {
            return null;
        }
        try {
            return Class.forName("io.papermc.paper.threadedregions.scheduler." + type).getMethod(name, parameters);
        }
        catch (LinkageError | ReflectiveOperationException e) {
            return null;
        }
    }

    private static Method entityScheduler() {
        if (!FOLIA) {
            return null;
        }
        try {
            return Entity.class.getMethod("getScheduler", new Class[0]);
        }
        catch (LinkageError | ReflectiveOperationException e) {
            return null;
        }
    }

    private static Method teleportAsync() {
        if (!FOLIA) {
            return null;
        }
        try {
            return Entity.class.getMethod("teleportAsync", Location.class);
        }
        catch (LinkageError | ReflectiveOperationException e) {
            return null;
        }
    }

    private static Method ownerCheck(Class<?> parameter) {
        if (!FOLIA) {
            return null;
        }
        try {
            return Bukkit.class.getMethod("isOwnedByCurrentRegion", parameter);
        }
        catch (LinkageError | ReflectiveOperationException e) {
            return null;
        }
    }

    public static interface Handle {
        public void cancel();
    }
}

