/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Color
 *  org.bukkit.Material
 */
package dev.valkdz.cdisc.feature.broadcast;

import java.util.Locale;
import org.bukkit.Color;
import org.bukkit.Material;

public enum MicColor {
    RED(Material.RED_WOOL, "\u00a7c", 0xFF5555),
    ORANGE(Material.ORANGE_WOOL, "\u00a76", 0xFFAA00),
    YELLOW(Material.YELLOW_WOOL, "\u00a7e", 0xFFFF55),
    LIME(Material.LIME_WOOL, "\u00a7a", 0x55FF55),
    AQUA(Material.LIGHT_BLUE_WOOL, "\u00a7b", 0x55FFFF),
    PINK(Material.MAGENTA_WOOL, "\u00a7d", 0xFF55FF);

    private final Material wool;
    private final String chat;
    private final int rgb;

    private MicColor(Material wool, String chat, int rgb) {
        this.wool = wool;
        this.chat = chat;
        this.rgb = rgb;
    }

    public Material wool() {
        return this.wool;
    }

    public String chat() {
        return this.chat;
    }

    public Color color() {
        return Color.fromRGB((int)this.rgb);
    }

    public String messageKey() {
        return "broadcast.color." + this.name().toLowerCase(Locale.ROOT);
    }
}

