/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.voice.anchor;

public enum AnchorType {
    BLOCK_DISPLAY,
    MARKER,
    ARMOR_STAND;


    public static AnchorType parse(String raw, AnchorType fallback) {
        if (raw == null) {
            return fallback;
        }
        for (AnchorType type : AnchorType.values()) {
            if (!type.name().equalsIgnoreCase(raw.replace('-', '_'))) continue;
            return type;
        }
        return fallback;
    }
}

