/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.Material
 *  org.bukkit.block.Block
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.inventory.InventoryHolder
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.api;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.api.GuiControl;
import dev.valkdz.cdisc.gui.PlayerGuiHolder;
import dev.valkdz.cdisc.gui.QueueGuiHolder;
import dev.valkdz.cdisc.gui.dialog.Dialogs;
import dev.valkdz.cdisc.util.Tasks;
import java.util.Objects;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.plugin.Plugin;

final class ApiGui
implements GuiControl {
    private final Main plugin;

    ApiGui(Main plugin) {
        this.plugin = plugin;
    }

    private static Main cdisc() {
        Main cdisc = Main.getInstance();
        if (cdisc == null || !cdisc.isEnabled()) {
            throw new IllegalStateException("CDisc is not enabled");
        }
        return cdisc;
    }

    @Override
    public void open(Player player, GuiControl.Screen screen, Block jukebox) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(screen, "screen");
        Main cdisc = ApiGui.cdisc();
        if (screen.needsJukebox() && (jukebox == null || jukebox.getType() != Material.JUKEBOX)) {
            throw new IllegalArgumentException("not a jukebox: " + String.valueOf(jukebox));
        }
        if (screen == GuiControl.Screen.BROADCAST && (cdisc.getBroadcastManager() == null || cdisc.getBroadcastManager().station(jukebox) == null)) {
            throw new IllegalStateException("That jukebox is not a broadcast station");
        }
        if (screen == GuiControl.Screen.SETTINGS && !Dialogs.supported()) {
            throw new IllegalStateException("This server has no dialog API for the settings window");
        }
        Tasks.onEntity((Plugin)this.plugin, (Entity)player, () -> {
            if (!player.isOnline()) {
                return;
            }
            switch (screen) {
                case PLAYER: {
                    cdisc.getPlayerGuiManager().open(player, jukebox);
                    break;
                }
                case ADVANCED: {
                    cdisc.getPlayerGuiManager().openAdvanced(player, jukebox);
                    break;
                }
                case QUEUE: {
                    cdisc.getQueueGuiManager().open(player, jukebox);
                    break;
                }
                case SPEAKERS: {
                    cdisc.getPlayerActions().openPair(player, jukebox);
                    break;
                }
                case BROADCAST: {
                    cdisc.getBroadcastGui().openStation(player, jukebox);
                    break;
                }
                case LYRICS_LOOK: {
                    cdisc.getPlayerActions().openMyLyricsLook(player);
                    break;
                }
                case SETTINGS: {
                    Dialogs.openConfig(cdisc, player);
                }
            }
        });
    }

    @Override
    public void open(Player player, GuiControl.Screen screen) {
        if (screen != null && screen.needsJukebox()) {
            throw new IllegalArgumentException(String.valueOf((Object)screen) + " needs a jukebox");
        }
        this.open(player, screen, null);
    }

    @Override
    public void openPlaylist(Player player, String source) {
        Objects.requireNonNull(player, "player");
        if (source == null || source.isBlank()) {
            throw new IllegalArgumentException("source is empty");
        }
        Main cdisc = ApiGui.cdisc();
        Tasks.onEntity((Plugin)this.plugin, (Entity)player, () -> {
            if (player.isOnline()) {
                cdisc.getPlaylistGuiManager().openFor(player, source.trim());
            }
        });
    }

    @Override
    public boolean isOpen(Player player) {
        return player != null && ApiGui.isCdisc(player.getOpenInventory().getTopInventory().getHolder());
    }

    private static boolean isCdisc(InventoryHolder holder) {
        return holder != null && holder.getClass().getName().startsWith("dev.valkdz.cdisc.");
    }

    @Override
    public void close(Player player) {
        Objects.requireNonNull(player, "player");
        Tasks.onEntity((Plugin)this.plugin, (Entity)player, () -> {
            if (this.isOpen(player)) {
                player.closeInventory();
            }
        });
    }

    @Override
    public void closeAll(Block jukebox) {
        Objects.requireNonNull(jukebox, "jukebox");
        Main cdisc = ApiGui.cdisc();
        Tasks.inRegion((Plugin)this.plugin, jukebox, () -> cdisc.getQueueGuiManager().forceCloseFor(jukebox));
        for (Player player : Bukkit.getOnlinePlayers()) {
            Tasks.onEntity((Plugin)this.plugin, (Entity)player, () -> {
                Block shown;
                InventoryHolder holder = player.getOpenInventory().getTopInventory().getHolder();
                if (holder instanceof PlayerGuiHolder) {
                    PlayerGuiHolder gui = (PlayerGuiHolder)holder;
                    v0 = gui.getBlock();
                } else if (holder instanceof QueueGuiHolder) {
                    QueueGuiHolder queue = (QueueGuiHolder)holder;
                    v0 = queue.getBlock();
                } else {
                    v0 = shown = null;
                }
                if (jukebox.equals((Object)shown)) {
                    player.closeInventory();
                }
            });
        }
    }
}

