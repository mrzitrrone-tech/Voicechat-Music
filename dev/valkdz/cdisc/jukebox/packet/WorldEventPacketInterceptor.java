/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  io.netty.channel.Channel
 *  io.netty.channel.ChannelDuplexHandler
 *  io.netty.channel.ChannelHandler
 *  io.netty.channel.ChannelHandlerContext
 *  io.netty.channel.ChannelPromise
 *  org.bukkit.entity.Player
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.EventPriority
 *  org.bukkit.event.Listener
 *  org.bukkit.event.player.PlayerJoinEvent
 *  org.bukkit.event.player.PlayerQuitEvent
 *  org.bukkit.plugin.Plugin
 *  org.bukkit.plugin.java.JavaPlugin
 */
package dev.valkdz.cdisc.jukebox.packet;

import dev.valkdz.cdisc.jukebox.packet.PlayerChannelUtils;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BiFunction;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

public final class WorldEventPacketInterceptor {
    private static final Logger LOGGER = Logger.getLogger("CDisc");
    private static final String HANDLER_NAME = "cdisc_world_event_listener";
    private static volatile PacketShape shape;
    private static volatile boolean unsupported;
    private static volatile Constructor<?> packetConstructor;
    private static volatile Constructor<?> posConstructor;
    private static final Set<Class<?>> nonMatchingClasses;
    private final JavaPlugin plugin;
    private final BiFunction<Player, WorldEventPacket, Boolean> onWorldEvent;
    private final Runnable onUnsupported;
    private final Set<Channel> injected = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap()));

    public WorldEventPacketInterceptor(JavaPlugin plugin, BiFunction<Player, WorldEventPacket, Boolean> onWorldEvent, Runnable onUnsupported) {
        this.plugin = plugin;
        this.onWorldEvent = onWorldEvent;
        this.onUnsupported = onUnsupported;
    }

    public void register() {
        this.plugin.getServer().getPluginManager().registerEvents(new Listener(){

            @EventHandler(priority=EventPriority.MONITOR)
            public void onJoin(PlayerJoinEvent e) {
                WorldEventPacketInterceptor.this.inject(e.getPlayer());
            }

            @EventHandler(priority=EventPriority.MONITOR)
            public void onQuit(PlayerQuitEvent e) {
            }
        }, (Plugin)this.plugin);
        for (Player p : this.plugin.getServer().getOnlinePlayers()) {
            this.inject(p);
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public void unregister() {
        ArrayList<Channel> channels;
        Set<Channel> set = this.injected;
        synchronized (set) {
            channels = new ArrayList<Channel>(this.injected);
            this.injected.clear();
        }
        for (Channel channel : channels) {
            if (!channel.isOpen()) continue;
            try {
                channel.eventLoop().execute(() -> {
                    if (channel.pipeline().get(HANDLER_NAME) != null) {
                        channel.pipeline().remove(HANDLER_NAME);
                    }
                });
            }
            catch (RejectedExecutionException rejectedExecutionException) {}
        }
    }

    public static boolean isUnsupported() {
        return unsupported;
    }

    public static boolean send(Player player, int effectId, int x, int y, int z, int data) {
        PacketShape s = shape;
        Channel channel = PlayerChannelUtils.getChannel(player);
        if (s == null || channel == null) {
            return false;
        }
        try {
            if (packetConstructor == null) {
                Class<?> posType = s.posField.getType();
                for (Constructor<?> c : s.packetClass.getDeclaredConstructors()) {
                    if (!Arrays.equals(c.getParameterTypes(), new Class[]{Integer.TYPE, posType, Integer.TYPE, Boolean.TYPE})) continue;
                    c.setAccessible(true);
                    Constructor<?> pos = posType.getDeclaredConstructor(Integer.TYPE, Integer.TYPE, Integer.TYPE);
                    pos.setAccessible(true);
                    posConstructor = pos;
                    packetConstructor = c;
                }
                if (packetConstructor == null) {
                    return false;
                }
            }
            Object pos = posConstructor.newInstance(x, y, z);
            channel.writeAndFlush(packetConstructor.newInstance(effectId, pos, data, false));
            return true;
        }
        catch (Exception e) {
            LOGGER.warning("[CDisc] Could not send a world event packet: " + String.valueOf(e));
            return false;
        }
    }

    private void inject(final Player player) {
        if (unsupported) {
            return;
        }
        Channel channel = PlayerChannelUtils.getChannel(player);
        if (channel == null) {
            boolean firstTime = !unsupported;
            unsupported = true;
            LOGGER.warning("[CDisc] Could not locate the network channel for player " + player.getName() + " via reflection. This Minecraft/server version is not supported by CDisc's packet hook.");
            if (firstTime && this.onUnsupported != null) {
                this.onUnsupported.run();
            }
            return;
        }
        if (!this.injected.add(channel)) {
            return;
        }
        channel.eventLoop().execute(() -> {
            if (channel.pipeline().get(HANDLER_NAME) != null) {
                return;
            }
            channel.pipeline().addBefore("packet_handler", HANDLER_NAME, (ChannelHandler)new ChannelDuplexHandler(this){
                final /* synthetic */ WorldEventPacketInterceptor this$0;
                {
                    this.this$0 = this$0;
                }

                public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
                    boolean suppress = false;
                    try {
                        WorldEventPacket decoded = this.this$0.tryDecode(msg);
                        if (decoded != null) {
                            suppress = Boolean.TRUE.equals(this.this$0.onWorldEvent.apply(player, decoded));
                        }
                    }
                    catch (Exception ex) {
                        LOGGER.warning("[CDisc] Error while inspecting outgoing packet: " + String.valueOf(ex));
                    }
                    if (suppress) {
                        promise.trySuccess();
                        return;
                    }
                    super.write(ctx, msg, promise);
                }
            });
        });
    }

    private WorldEventPacket tryDecode(Object packet) {
        if (packet == null) {
            return null;
        }
        PacketShape s = shape;
        if (s == null) {
            Class<?> klass = packet.getClass();
            if (nonMatchingClasses.contains(klass)) {
                return null;
            }
            s = WorldEventPacketInterceptor.resolveShape(klass);
            if (s == null) {
                nonMatchingClasses.add(klass);
                return null;
            }
            shape = s;
        } else if (s.packetClass != packet.getClass()) {
            return null;
        }
        try {
            int effectId = s.effectIdField.getInt(packet);
            int data = s.dataField.getInt(packet);
            Object pos = s.posField.get(packet);
            int x = s.posX.getInt(pos);
            int y = s.posY.getInt(pos);
            int z = s.posZ.getInt(pos);
            return new WorldEventPacket(effectId, x, y, z, data);
        }
        catch (Exception e) {
            return null;
        }
    }

    private static PacketShape resolveShape(Class<?> candidate) {
        String name = candidate.getSimpleName();
        if (!name.contains("WorldEvent") && !name.contains("LevelEvent")) {
            return null;
        }
        ArrayList<Field> intFields = new ArrayList<Field>();
        Field posCandidate = null;
        Field[] posFields = null;
        for (Field f : WorldEventPacketInterceptor.allFields(candidate)) {
            Field[] coords;
            if (Modifier.isStatic(f.getModifiers())) continue;
            f.setAccessible(true);
            if (f.getType() == Integer.TYPE) {
                intFields.add(f);
                continue;
            }
            if (f.getType().isPrimitive() || f.getType().isArray() || (coords = WorldEventPacketInterceptor.findThreeIntFields(f.getType())) == null) continue;
            posCandidate = f;
            posFields = coords;
        }
        if (intFields.size() < 2 || posCandidate == null) {
            return null;
        }
        Field effectIdField = (Field)intFields.get(0);
        Field dataField = (Field)intFields.get(intFields.size() - 1);
        return new PacketShape(candidate, effectIdField, dataField, posCandidate, (Field)posFields[0], (Field)posFields[1], posFields[2]);
    }

    private static Field[] findThreeIntFields(Class<?> type) {
        if (type == Object.class || type.isPrimitive()) {
            return null;
        }
        ArrayList<Field> ints = new ArrayList<Field>();
        for (Field f : WorldEventPacketInterceptor.allFields(type)) {
            if (Modifier.isStatic(f.getModifiers()) || f.getType() != Integer.TYPE) continue;
            f.setAccessible(true);
            ints.add(f);
        }
        return ints.size() == 3 ? ints.toArray(new Field[0]) : null;
    }

    private static Field[] allFields(Class<?> klass) {
        ArrayList<Field> fields = new ArrayList<Field>();
        for (Class<?> c = klass; c != null && c != Object.class; c = c.getSuperclass()) {
            fields.addAll(Arrays.asList(c.getDeclaredFields()));
        }
        return fields.toArray(new Field[0]);
    }

    static {
        unsupported = false;
        nonMatchingClasses = Collections.newSetFromMap(new ConcurrentHashMap());
    }

    private record PacketShape(Class<?> packetClass, Field effectIdField, Field dataField, Field posField, Field posX, Field posY, Field posZ) {
    }

    public record WorldEventPacket(int effectId, int x, int y, int z, int data) {
    }
}

