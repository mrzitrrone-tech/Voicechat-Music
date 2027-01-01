/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.md_5.bungee.api.ChatColor
 *  net.md_5.bungee.api.ChatMessageType
 *  net.md_5.bungee.api.chat.BaseComponent
 *  net.md_5.bungee.api.chat.ClickEvent
 *  net.md_5.bungee.api.chat.ClickEvent$Action
 *  net.md_5.bungee.api.chat.HoverEvent
 *  net.md_5.bungee.api.chat.HoverEvent$Action
 *  net.md_5.bungee.api.chat.TextComponent
 *  net.md_5.bungee.api.chat.hover.content.Content
 *  net.md_5.bungee.api.chat.hover.content.Text
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.util;

import dev.valkdz.cdisc.util.Tasks;
import java.awt.Color;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.chat.hover.content.Content;
import net.md_5.bungee.api.chat.hover.content.Text;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

public final class Chat {
    private static final Pattern ACTION_BAR_PREFIX = Pattern.compile("(?s)actionbar(?::(\\d{1,3}))?!(.*)");

    private Chat() {
    }

    public static BaseComponent[] of(String legacy) {
        return TextComponent.fromLegacyText((String)(legacy == null ? "" : legacy));
    }

    public static TextComponent block(String legacy) {
        return new TextComponent(Chat.of(legacy));
    }

    public static TextComponent link(String legacy, String url, String hover) {
        TextComponent component = Chat.block(legacy);
        component.setClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url));
        if (hover != null) {
            component.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new Content[]{new Text(Chat.of(hover))}));
        }
        return component;
    }

    public static TextComponent command(String legacy, String command, String hover) {
        TextComponent component = Chat.block(legacy);
        component.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command));
        if (hover != null) {
            component.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new Content[]{new Text(Chat.of(hover))}));
        }
        return component;
    }

    public static TextComponent suggest(String legacy, String text, String hover) {
        TextComponent component = Chat.block(legacy);
        component.setClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, text));
        if (hover != null) {
            component.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new Content[]{new Text(Chat.of(hover))}));
        }
        return component;
    }

    public static TextComponent copyable(String legacy, String value, String hover) {
        TextComponent component = Chat.block(legacy);
        component.setClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, value));
        if (hover != null) {
            component.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new Content[]{new Text(Chat.of(hover))}));
        }
        return component;
    }

    public static void send(Player player, BaseComponent ... components) {
        player.spigot().sendMessage(components);
    }

    public static void actionBar(Player player, BaseComponent ... components) {
        player.spigot().sendMessage(ChatMessageType.ACTION_BAR, components);
    }

    public static void actionBar(Player player, String legacy) {
        Chat.actionBar(player, Chat.of(legacy));
    }

    public static void deliver(Plugin plugin, Player player, String colour, String message) {
        Matcher routed = ACTION_BAR_PREFIX.matcher(message);
        if (!routed.matches()) {
            player.sendMessage(colour + message);
            return;
        }
        String text = colour + routed.group(2);
        int seconds = routed.group(1) == null ? 3 : Math.min(60, Integer.parseInt(routed.group(1)));
        Chat.actionBar(player, text);
        int at = 2;
        while (at + 1 < seconds) {
            Tasks.entityLater(plugin, (Entity)player, () -> Chat.actionBar(player, text), (long)at * 20L);
            at += 2;
        }
    }

    public static void actionBar(Player player, String message, int red, int green, int blue) {
        Chat.actionBar(player, new BaseComponent[]{Chat.tinted(message, red, green, blue)});
    }

    static TextComponent tinted(String message, int red, int green, int blue) {
        ChatColor tint = ChatColor.of((Color)new Color(Chat.clamp(red), Chat.clamp(green), Chat.clamp(blue)));
        TextComponent component = new TextComponent();
        component.setColor(tint);
        for (BaseComponent part : TextComponent.fromLegacyText((String)(message == null ? " " : message), (ChatColor)tint)) {
            component.addExtra(part);
        }
        return component;
    }

    public static void clearActionBar(Player player) {
        Chat.actionBar(player, new BaseComponent[]{new TextComponent(" ")});
    }

    private static int clamp(int channel) {
        return Math.max(0, Math.min(255, channel));
    }
}

