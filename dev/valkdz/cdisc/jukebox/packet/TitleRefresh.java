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
 *  org.bukkit.inventory.InventoryView
 */
package dev.valkdz.cdisc.jukebox.packet;

import dev.valkdz.cdisc.jukebox.packet.PlayerChannelUtils;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import java.lang.reflect.Constructor;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import org.bukkit.entity.Player;
import org.bukkit.inventory.InventoryView;

public final class TitleRefresh {
    static final String HANDLER_NAME = "cdisc_title_refresh";
    private static volatile Constructor<?> bundle;
    private static volatile boolean unsupported;

    private TitleRefresh() {
    }

    public static void attach(Player player) {
        Channel channel;
        Channel channel2 = channel = unsupported ? null : PlayerChannelUtils.getChannel(player);
        if (channel != null) {
            TitleRefresh.run(channel, () -> TitleRefresh.attach(channel));
        }
    }

    static void attach(Channel channel) {
        ChannelHandler present = channel.pipeline().get(HANDLER_NAME);
        if (present instanceof Joiner) {
            return;
        }
        if (present != null) {
            channel.pipeline().remove(HANDLER_NAME);
        }
        if (channel.pipeline().get("unbundler") == null || channel.pipeline().get("packet_handler") == null) {
            return;
        }
        channel.pipeline().addBefore("packet_handler", HANDLER_NAME, (ChannelHandler)new Joiner());
    }

    public static void detach(Player player) {
        Channel channel;
        Channel channel2 = channel = unsupported ? null : PlayerChannelUtils.getChannel(player);
        if (channel == null) {
            return;
        }
        TitleRefresh.run(channel, () -> {
            if (channel.pipeline().get(HANDLER_NAME) != null) {
                channel.pipeline().remove(HANDLER_NAME);
            }
        });
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public static void setTitle(Player player, InventoryView view, String title) {
        ChannelHandler channelHandler;
        Channel channel;
        Channel channel2 = channel = unsupported ? null : PlayerChannelUtils.getChannel(player);
        if (channel == null || !((channelHandler = channel.pipeline().get(HANDLER_NAME)) instanceof Joiner)) {
            view.setTitle(title);
            return;
        }
        Joiner joiner = (Joiner)channelHandler;
        TitleRefresh.run(channel, joiner::arm);
        try {
            view.setTitle(title);
        }
        finally {
            TitleRefresh.run(channel, joiner::release);
        }
    }

    private static void run(Channel channel, Runnable work) {
        try {
            channel.eventLoop().execute(work);
        }
        catch (RejectedExecutionException rejectedExecutionException) {
            // empty catch block
        }
    }

    private static Object join(Object window, Object items) {
        if (unsupported) {
            return null;
        }
        try {
            Constructor<?> found = bundle;
            if (found == null) {
                found = Class.forName("net.minecraft.network.protocol.game.ClientboundBundlePacket", true, window.getClass().getClassLoader()).getConstructor(Iterable.class);
                bundle = found;
            }
            return found.newInstance(List.of(window, items));
        }
        catch (LinkageError | ReflectiveOperationException | RuntimeException e) {
            unsupported = true;
            return null;
        }
    }

    private static boolean named(Object packet, String mojang, String spigot) {
        String name = packet.getClass().getSimpleName();
        return name.equals(mojang) || name.equals(spigot);
    }

    static final class Joiner
    extends ChannelDuplexHandler {
        private boolean armed;
        private ChannelHandlerContext context;
        private Object window;
        private ChannelPromise windowPromise;

        Joiner() {
        }

        void arm() {
            this.armed = true;
        }

        void release() {
            this.armed = false;
            if (this.window == null) {
                return;
            }
            this.sendWindow();
            this.context.flush();
        }

        private void sendWindow() {
            Object held = this.window;
            this.window = null;
            this.context.write(held, this.windowPromise);
        }

        public void write(ChannelHandlerContext ctx, Object packet, ChannelPromise promise) {
            if (this.window != null) {
                Object joined;
                Object object = joined = TitleRefresh.named(packet, "ClientboundContainerSetContentPacket", "PacketPlayOutWindowItems") ? TitleRefresh.join(this.window, packet) : null;
                if (joined != null) {
                    this.window = null;
                    this.windowPromise.trySuccess();
                    ctx.write(joined, promise);
                    return;
                }
                this.sendWindow();
            } else if (this.armed && TitleRefresh.named(packet, "ClientboundOpenScreenPacket", "PacketPlayOutOpenWindow")) {
                this.context = ctx;
                this.window = packet;
                this.windowPromise = promise;
                return;
            }
            ctx.write(packet, promise);
        }

        public void handlerRemoved(ChannelHandlerContext ctx) {
            if (this.window != null) {
                this.release();
            }
        }
    }
}

