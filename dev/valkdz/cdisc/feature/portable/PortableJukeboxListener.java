/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Material
 *  org.bukkit.entity.Player
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.EventPriority
 *  org.bukkit.event.Listener
 *  org.bukkit.event.block.Action
 *  org.bukkit.event.block.BlockPlaceEvent
 *  org.bukkit.event.entity.PlayerDeathEvent
 *  org.bukkit.event.player.PlayerDropItemEvent
 *  org.bukkit.event.player.PlayerInteractEvent
 *  org.bukkit.event.player.PlayerQuitEvent
 *  org.bukkit.inventory.EquipmentSlot
 *  org.bukkit.inventory.ItemStack
 */
package dev.valkdz.cdisc.feature.portable;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.portable.PortableJukeboxManager;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

public class PortableJukeboxListener
implements Listener {
    private final Main plugin;

    public PortableJukeboxListener(Main plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority=EventPriority.NORMAL, ignoreCancelled=true)
    public void onRightClickAir(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR) {
            return;
        }
        if (e.getHand() != EquipmentSlot.HAND) {
            return;
        }
        String id = PortableJukeboxManager.handleIdOf(e.getItem());
        if (id == null) {
            return;
        }
        PortableJukeboxManager.Carry carry = this.plugin.getPortableJukeboxManager().carryById(id);
        if (carry == null) {
            return;
        }
        e.setCancelled(true);
        this.plugin.getPlayerGuiManager().openRemembered(e.getPlayer(), carry.origin());
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void onPlace(BlockPlaceEvent e) {
        if (e.getBlock().getType() != Material.JUKEBOX) {
            return;
        }
        String id = PortableJukeboxManager.handleIdOf(e.getItemInHand());
        if (id == null) {
            return;
        }
        PortableJukeboxManager portable = this.plugin.getPortableJukeboxManager();
        PortableJukeboxManager.Carry carry = portable.carryById(id);
        if (carry == null) {
            return;
        }
        portable.placeBack(carry, e.getBlock());
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void onDrop(PlayerDropItemEvent e) {
        ItemStack stack = e.getItemDrop().getItemStack();
        String id = PortableJukeboxManager.handleIdOf(stack);
        if (id == null) {
            return;
        }
        PortableJukeboxManager portable = this.plugin.getPortableJukeboxManager();
        PortableJukeboxManager.Carry carry = portable.carryById(id);
        if (carry == null) {
            return;
        }
        portable.endCarry(carry, stack);
        e.getItemDrop().setItemStack(stack);
    }

    @EventHandler(priority=EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        this.endFor(e.getPlayer());
    }

    @EventHandler(priority=EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        this.endFor(e.getEntity());
    }

    private void endFor(Player player) {
        PortableJukeboxManager portable = this.plugin.getPortableJukeboxManager();
        for (PortableJukeboxManager.Carry carry : portable.carriesOf(player)) {
            portable.endCarry(carry, portable.locateHandle(player, carry));
        }
    }
}

