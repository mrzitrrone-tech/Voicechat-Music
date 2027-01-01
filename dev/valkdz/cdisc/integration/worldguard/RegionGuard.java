/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.block.Block
 *  org.bukkit.entity.Player
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.integration.worldguard;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.integration.worldguard.WorldGuardHook;
import dev.valkdz.cdisc.util.Chat;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

public final class RegionGuard {
    private final Main plugin;
    private final boolean worldGuard;
    private boolean failureLogged;
    private boolean messageFailureLogged;

    public RegionGuard(Main plugin) {
        this.plugin = plugin;
        this.worldGuard = plugin.getServer().getPluginManager().isPluginEnabled("WorldGuard");
        if (this.worldGuard) {
            plugin.getLogger().info("WorldGuard found: jukeboxes in a region answer only its members (region flag cdisc-jukebox).");
        }
    }

    public static void registerFlag(Main plugin) {
        if (plugin.getServer().getPluginManager().getPlugin("WorldGuard") == null) {
            return;
        }
        try {
            WorldGuardHook.registerFlag(plugin.getLogger());
        }
        catch (Throwable t) {
            plugin.getLogger().warning("[CDisc] Could not register the WorldGuard flag: " + String.valueOf(t));
        }
    }

    public boolean allows(Player player, Block block) {
        if (!this.worldGuard || !this.plugin.cdiscConfig().isWorldGuardEnabled()) {
            return true;
        }
        if (this.plugin.getPortableJukeboxManager() != null && this.plugin.getPortableJukeboxManager().isCarried(block)) {
            return true;
        }
        try {
            return WorldGuardHook.canUse(player, block);
        }
        catch (Throwable t) {
            if (!this.failureLogged) {
                this.failureLogged = true;
                this.plugin.getLogger().warning("[CDisc] WorldGuard region check failed, jukeboxes are left unprotected: " + String.valueOf(t));
            }
            return true;
        }
    }

    public boolean require(Player player, Block block) {
        if (this.allows(player, block)) {
            return true;
        }
        this.refuse(player, block);
        return false;
    }

    private void refuse(Player player, Block block) {
        block4: {
            try {
                if (WorldGuardHook.toldRecently(player)) {
                    return;
                }
                WorldGuardHook.markTold(player);
                if (this.plugin.cdiscConfig().usesWorldGuardDenyMessage()) {
                    WorldGuardHook.sendDenyMessage(player, block);
                    return;
                }
            }
            catch (Throwable t) {
                if (this.messageFailureLogged) break block4;
                this.messageFailureLogged = true;
                this.plugin.getLogger().warning("[CDisc] WorldGuard's deny message could not be sent, using perms.region_denied instead: " + String.valueOf(t));
            }
        }
        Chat.deliver((Plugin)this.plugin, player, "\u00a7c", this.plugin.getMessageManager().get(player, "perms.region_denied", new Object[0]));
    }
}

