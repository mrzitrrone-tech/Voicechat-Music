/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.integration.placeholder;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.integration.placeholder.CDiscPlaceholders;

public final class PlaceholderHook {
    private PlaceholderHook() {
    }

    public static void register(Main plugin) {
        if (!plugin.getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            return;
        }
        try {
            if (new CDiscPlaceholders(plugin).register()) {
                plugin.getLogger().info("PlaceholderAPI found: %cdisc_...% placeholders registered.");
            }
        }
        catch (Throwable t) {
            plugin.getLogger().warning("[CDisc] Could not register PlaceholderAPI placeholders: " + String.valueOf(t));
        }
    }
}

