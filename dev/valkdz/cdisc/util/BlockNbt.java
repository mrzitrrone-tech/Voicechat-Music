/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.block.Block
 *  org.bukkit.block.BlockState
 */
package dev.valkdz.cdisc.util;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;

public final class BlockNbt {
    private static Class<?> entityState;
    private static Method snapshotNbt;
    private static Method fromWorld;
    private static Method loadData;
    private static Method applyTo;
    private static Method legacyLoad;
    private static Method parse;
    private static Method merge;
    private static Method keys;
    private static boolean ready;

    private BlockNbt() {
    }

    public static boolean init() {
        try {
            String craft = Bukkit.getServer().getClass().getPackage().getName();
            entityState = Class.forName(craft + ".block.CraftBlockEntityState");
            snapshotNbt = entityState.getMethod("getSnapshotNBT", new Class[0]);
            Class<?> compound = snapshotNbt.getReturnType();
            fromWorld = BlockNbt.declared(entityState, "getBlockEntityFromWorld", "getTileEntityFromWorld");
            Class<?> blockEntity = fromWorld.getReturnType();
            loadData = BlockNbt.method(entityState, "loadData", compound);
            if (loadData != null) {
                applyTo = entityState.getDeclaredMethod("applyTo", blockEntity);
                applyTo.setAccessible(true);
            } else {
                legacyLoad = BlockNbt.only(blockEntity, m -> m.getReturnType() == Void.TYPE && m.getParameterCount() == 1 && m.getParameterTypes()[0] == compound);
            }
            Class<?> parser = BlockNbt.firstClass(compound.getPackage().getName() + ".TagParser", compound.getPackage().getName() + ".MojangsonParser");
            parse = BlockNbt.only(parser, m -> Modifier.isStatic(m.getModifiers()) && m.getReturnType() == compound && m.getParameterCount() == 1 && m.getParameterTypes()[0] == String.class);
            merge = BlockNbt.only(compound, m -> !Modifier.isStatic(m.getModifiers()) && m.getReturnType() == compound && m.getParameterCount() == 1 && m.getParameterTypes()[0] == compound);
            keys = BlockNbt.only(compound, m -> {
                ParameterizedType p;
                Type patt0$temp;
                return !Modifier.isStatic(m.getModifiers()) && m.getParameterCount() == 0 && m.getReturnType() == Set.class && (patt0$temp = m.getGenericReturnType()) instanceof ParameterizedType && (p = (ParameterizedType)patt0$temp).getActualTypeArguments()[0] == String.class;
            });
            ready = true;
        }
        catch (ReflectiveOperationException | RuntimeException e) {
            ready = false;
        }
        return ready;
    }

    public static boolean isReady() {
        return ready;
    }

    public static String read(Block block) throws Exception {
        BlockState state = block.getState();
        if (!ready || !entityState.isInstance(state)) {
            return null;
        }
        return BlockNbt.call(snapshotNbt, state, new Object[0]).toString();
    }

    public static void merge(Block block, String snbt) throws Exception {
        if (!ready) {
            throw new IllegalStateException("block NBT is not supported on this server");
        }
        BlockState state = block.getState();
        if (!entityState.isInstance(state)) {
            return;
        }
        Object live = BlockNbt.call(fromWorld, state, new Object[0]);
        if (live == null) {
            return;
        }
        Object tag = BlockNbt.call(snapshotNbt, state, new Object[0]);
        BlockNbt.call(merge, tag, BlockNbt.call(parse, null, snbt));
        if (loadData != null) {
            BlockNbt.call(loadData, state, tag);
            BlockNbt.call(applyTo, state, live);
        } else {
            BlockNbt.call(legacyLoad, live, tag);
        }
    }

    public static List<String> keys(String snbt) throws Exception {
        if (!ready) {
            throw new IllegalStateException("block NBT is not supported on this server");
        }
        return new ArrayList<String>((Set)BlockNbt.call(keys, BlockNbt.call(parse, null, snbt), new Object[0]));
    }

    private static Object call(Method m, Object target, Object ... args) throws Exception {
        try {
            return m.invoke(target, args);
        }
        catch (InvocationTargetException e) {
            Exception exception;
            Throwable throwable = e.getCause();
            if (throwable instanceof Exception) {
                Exception cause = (Exception)throwable;
                exception = cause;
            } else {
                exception = e;
            }
            throw exception;
        }
    }

    private static Method declared(Class<?> owner, String ... names) throws NoSuchMethodException {
        for (String name : names) {
            Method m = BlockNbt.method(owner, name, new Class[0]);
            if (m == null) continue;
            return m;
        }
        throw new NoSuchMethodException(owner.getName() + "." + names[0]);
    }

    private static Method method(Class<?> owner, String name, Class<?> ... params) {
        try {
            Method m = owner.getDeclaredMethod(name, params);
            m.setAccessible(true);
            return m;
        }
        catch (NoSuchMethodException e) {
            return null;
        }
    }

    private static Method only(Class<?> owner, Predicate<Method> shape) throws NoSuchMethodException {
        Method found = null;
        for (Method m : owner.getMethods()) {
            if (!shape.test(m)) continue;
            if (found != null) {
                throw new NoSuchMethodException("ambiguous in " + owner.getName());
            }
            found = m;
        }
        if (found == null) {
            throw new NoSuchMethodException("no match in " + owner.getName());
        }
        return found;
    }

    private static Class<?> firstClass(String ... names) throws ClassNotFoundException {
        for (String name : names) {
            try {
                return Class.forName(name);
            }
            catch (ClassNotFoundException classNotFoundException) {
            }
        }
        throw new ClassNotFoundException(names[0]);
    }
}

