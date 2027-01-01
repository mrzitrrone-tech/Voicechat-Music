/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.config;

import java.util.Locale;

public enum SneakMode {
    TOGGLE,
    RELEASE,
    OFF;


    public static SneakMode byKey(String raw) {
        if (raw == null) {
            return null;
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "toggle" -> TOGGLE;
            case "release", "hold" -> RELEASE;
            case "off", "none" -> OFF;
            default -> null;
        };
    }

    public static SneakMode parse(String raw, SneakMode fallback) {
        SneakMode found = SneakMode.byKey(raw);
        return found == null ? fallback : found;
    }

    public SneakMode next() {
        return SneakMode.values()[(this.ordinal() + 1) % SneakMode.values().length];
    }

    public String key() {
        return this.name().toLowerCase(Locale.ROOT);
    }
}

