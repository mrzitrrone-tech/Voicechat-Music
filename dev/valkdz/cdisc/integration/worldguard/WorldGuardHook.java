/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.sk89q.worldedit.bukkit.BukkitAdapter
 *  com.sk89q.worldedit.util.Location
 *  com.sk89q.worldguard.LocalPlayer
 *  com.sk89q.worldguard.WorldGuard
 *  com.sk89q.worldguard.bukkit.WorldGuardPlugin
 *  com.sk89q.worldguard.bukkit.internal.WGMetadata
 *  com.sk89q.worldguard.bukkit.listener.RegionProtectionListener
 *  com.sk89q.worldguard.protection.flags.Flag
 *  com.sk89q.worldguard.protection.flags.Flags
 *  com.sk89q.worldguard.protection.flags.StateFlag
 *  com.sk89q.worldguard.protection.flags.registry.FlagConflictException
 *  com.sk89q.worldguard.protection.flags.registry.FlagRegistry
 *  com.sk89q.worldguard.protection.regions.RegionQuery
 *  org.bukkit.Location
 *  org.bukkit.World
 *  org.bukkit.block.Block
 *  org.bukkit.entity.Player
 *  org.bukkit.metadata.Metadatable
 */
package dev.valkdz.cdisc.integration.worldguard;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.bukkit.internal.WGMetadata;
import com.sk89q.worldguard.bukkit.listener.RegionProtectionListener;
import com.sk89q.worldguard.protection.flags.Flag;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.flags.registry.FlagConflictException;
import com.sk89q.worldguard.protection.flags.registry.FlagRegistry;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import java.lang.reflect.Method;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.metadata.Metadatable;

final class WorldGuardHook {
    static final String FLAG_NAME = "cdisc-jukebox";
    private static final String LAST_MESSAGE_KEY = "worldguard.region.lastMessage";
    private static final long MESSAGE_INTERVAL_MS = 500L;
    private static volatile StateFlag flag;
    private static volatile Method denySender;

    private WorldGuardHook() {
    }

    static void registerFlag(Logger log) {
        FlagRegistry registry = WorldGuard.getInstance().getFlagRegistry();
        try {
            StateFlag own = new StateFlag(FLAG_NAME, false);
            registry.register((Flag)own);
            flag = own;
        }
        catch (FlagConflictException | IllegalStateException e) {
            Flag existing = registry.get(FLAG_NAME);
            if (existing instanceof StateFlag) {
                StateFlag state;
                flag = state = (StateFlag)existing;
            }
            log.warning("[CDisc] The WorldGuard flag cdisc-jukebox could not be registered (" + e.getMessage() + "); regions still follow membership.");
        }
    }

    static boolean canUse(Player player, Block block) {
        LocalPlayer local = WorldGuardPlugin.inst().wrapPlayer(player);
        WorldGuard wg = WorldGuard.getInstance();
        if (wg.getPlatform().getSessionManager().hasBypass(local, BukkitAdapter.adapt((World)block.getWorld()))) {
            return true;
        }
        RegionQuery query = wg.getPlatform().getRegionContainer().createQuery();
        com.sk89q.worldedit.util.Location at = BukkitAdapter.adapt((Location)block.getLocation());
        StateFlag own = flag;
        return own == null ? query.testBuild(at, local, new StateFlag[0]) : query.testBuild(at, local, new StateFlag[]{own});
    }

    static boolean toldRecently(Player player) {
        Long last = (Long)WGMetadata.getIfPresent((Metadatable)player, (String)LAST_MESSAGE_KEY, Long.class);
        return last != null && System.currentTimeMillis() - last < 500L;
    }

    static void markTold(Player player) {
        WGMetadata.put((Metadatable)player, (String)LAST_MESSAGE_KEY, (Object)System.currentTimeMillis());
    }

    static void sendDenyMessage(Player player, Block block) throws ReflectiveOperationException {
        Method send = denySender;
        if (send == null) {
            send = RegionProtectionListener.class.getDeclaredMethod("formatAndSendDenyMessage", String.class, LocalPlayer.class, String.class);
            send.setAccessible(true);
            denySender = send;
        }
        LocalPlayer local = WorldGuardPlugin.inst().wrapPlayer(player);
        RegionQuery query = WorldGuard.getInstance().getPlatform().getRegionContainer().createQuery();
        String message = (String)query.queryValue(BukkitAdapter.adapt((Location)block.getLocation()), local, (Flag)Flags.DENY_MESSAGE);
        send.invoke(null, "use that", local, message);
    }
}

