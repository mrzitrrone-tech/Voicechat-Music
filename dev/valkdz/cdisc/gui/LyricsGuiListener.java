/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.entity.HumanEntity
 *  org.bukkit.entity.Player
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.Listener
 *  org.bukkit.event.inventory.InventoryClickEvent
 *  org.bukkit.event.inventory.InventoryCloseEvent
 *  org.bukkit.event.inventory.InventoryDragEvent
 *  org.bukkit.event.player.PlayerQuitEvent
 *  org.bukkit.inventory.InventoryHolder
 */
package dev.valkdz.cdisc.gui;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.lyrics.HologramStyle;
import dev.valkdz.cdisc.feature.lyrics.LyricsPrefs;
import dev.valkdz.cdisc.feature.lyrics.LyricsStyle;
import dev.valkdz.cdisc.gui.LyricsGuiHolder;
import dev.valkdz.cdisc.gui.LyricsGuiManager;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.InventoryHolder;

public class LyricsGuiListener
implements Listener {
    private final Main plugin;

    public LyricsGuiListener(Main plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        HologramStyle edited;
        boolean forward;
        InventoryHolder inventoryHolder = e.getInventory().getHolder();
        if (!(inventoryHolder instanceof LyricsGuiHolder)) {
            return;
        }
        LyricsGuiHolder holder = (LyricsGuiHolder)inventoryHolder;
        e.setCancelled(true);
        if (e.getClickedInventory() == null || e.getClickedInventory() != e.getView().getTopInventory()) {
            return;
        }
        HumanEntity humanEntity = e.getWhoClicked();
        if (!(humanEntity instanceof Player)) {
            return;
        }
        Player player = (Player)humanEntity;
        LyricsGuiManager gui = this.plugin.getLyricsGuiManager();
        if (!gui.stillEditable(player, holder)) {
            return;
        }
        int slot = e.getSlot();
        boolean bl = forward = !e.isRightClick();
        if (holder.getPage() == -1) {
            if (slot == 6) {
                if (gui.isCustomised(holder)) {
                    gui.reset(player, holder);
                    player.sendMessage("\u00a7a" + this.plugin.getMessageManager().get(player, "gui.lyrics_look.reset_done", new Object[0]));
                }
                gui.openPage(player, holder, holder.getReturnPage());
            } else if (slot == 2) {
                gui.openPage(player, holder, holder.getReturnPage());
            }
            return;
        }
        if (slot == 53) {
            player.closeInventory();
            return;
        }
        if (slot == 49) {
            gui.openPage(player, holder, (holder.getPage() + 1) % 2);
            return;
        }
        if (slot == 47 && gui.coversOwn(holder)) {
            gui.restoreOwn(player, holder);
            player.sendMessage("\u00a7a" + this.plugin.getMessageManager().get(player, "gui.lyrics_look.restore_own_done", new Object[0]));
            gui.refresh(player);
            return;
        }
        if (slot == 45) {
            if (!gui.isCustomised(holder)) {
                return;
            }
            gui.openResetConfirm(player, holder);
            return;
        }
        HologramStyle style = gui.styleOf(holder);
        HologramStyle hologramStyle = edited = holder.getPage() == 0 ? this.editColors(style, slot, forward) : this.editLayout(style, slot, forward);
        if (edited == null || edited.equals(style)) {
            return;
        }
        gui.apply(player, holder, edited);
        gui.refresh(player);
    }

    private HologramStyle editColors(HologramStyle style, int slot, boolean forward) {
        if (slot == 11) {
            int index = LyricsGuiManager.indexOfRgb(style.backgroundColor());
            return style.withBackgroundColor(LyricsGuiManager.COLOR_RGB[LyricsGuiListener.nextColor(index, forward)]);
        }
        if (slot == 12) {
            return style.withBackgroundOpacity(LyricsGuiListener.step(style.backgroundOpacity(), forward, 25));
        }
        if (slot == 14) {
            return style.withBrightness(LyricsGuiListener.nextBrightness(style.brightness(), forward));
        }
        if (slot == 19) {
            return style.withTextPrefix(LyricsGuiListener.cycled(style.textPrefix(), forward));
        }
        if (slot == 20) {
            return style.withTextOpacity(LyricsGuiListener.step(style.textOpacity(), forward, 25));
        }
        if (slot == 28) {
            return style.withCurrentPrefix(LyricsGuiListener.cycled(style.currentPrefix(), forward));
        }
        if (slot == 29) {
            return style.withCurrentOpacity(LyricsGuiListener.step(style.currentOpacity(), forward, 25));
        }
        if (slot == 37) {
            return style.withTrackPrefix(LyricsGuiListener.cycled(style.trackPrefix(), forward));
        }
        if (slot == 38) {
            return style.withTrackOpacity(LyricsGuiListener.step(style.trackOpacity(), forward, 25));
        }
        int text = slot - 22;
        if (text >= 0 && text < LyricsGuiManager.FORMATS.length) {
            return style.withTextPrefix(LyricsStyle.toggleFormat(style.textPrefix(), LyricsGuiManager.FORMATS[text]));
        }
        int current = slot - 31;
        if (current >= 0 && current < LyricsGuiManager.FORMATS.length) {
            return style.withCurrentPrefix(LyricsStyle.toggleFormat(style.currentPrefix(), LyricsGuiManager.FORMATS[current]));
        }
        int track = slot - 40;
        if (track >= 0 && track < LyricsGuiManager.FORMATS.length) {
            return style.withTrackPrefix(LyricsStyle.toggleFormat(style.trackPrefix(), LyricsGuiManager.FORMATS[track]));
        }
        return null;
    }

    private HologramStyle editLayout(HologramStyle style, int slot, boolean forward) {
        if (slot == 11) {
            return style.withSize(LyricsGuiListener.wrap(style.size() + (forward ? 1 : -1), 1, 10));
        }
        if (slot == 12) {
            return style.withHeight(style.height() + (forward ? 0.1 : -0.1));
        }
        if (slot == 13) {
            return style.withLineWidth(LyricsGuiListener.step(style.lineWidth(), forward, 20));
        }
        if (slot == 14) {
            return style.withLinesBefore(LyricsGuiListener.wrap(style.linesBefore() + (forward ? 1 : -1), 0, 6));
        }
        if (slot == 15) {
            return style.withLinesAfter(LyricsGuiListener.wrap(style.linesAfter() + (forward ? 1 : -1), 0, 6));
        }
        if (slot == 20) {
            return style.withShadow(!style.shadow());
        }
        if (slot == 21) {
            return style.withSeeThrough(!style.seeThrough());
        }
        if (slot == 31) {
            return style.withCountdown(!style.countdown());
        }
        if (slot == 29) {
            return style.withFadeTicks(LyricsGuiListener.step(style.fadeTicks(), forward, 1));
        }
        if (slot == 30) {
            return style.withSlide(!style.slide());
        }
        return null;
    }

    private static String cycled(String prefix, boolean forward) {
        int index = LyricsGuiManager.indexOfColor(LyricsStyle.colorCode(prefix));
        return LyricsStyle.withColor(prefix, LyricsGuiManager.COLORS[LyricsGuiListener.nextColor(index, forward)]);
    }

    private static int nextColor(int index, boolean forward) {
        int count = LyricsGuiManager.COLORS.length;
        if (index < 0) {
            return 0;
        }
        return (index + (forward ? 1 : count - 1)) % count;
    }

    private static int step(int value, boolean up, int by) {
        return value + (up ? by : -by);
    }

    private static int wrap(int value, int min, int max) {
        if (value > max) {
            return min;
        }
        if (value < min) {
            return max;
        }
        return value;
    }

    private static int nextBrightness(int brightness, boolean up) {
        int next = brightness + (up ? 1 : -1);
        if (next > 15) {
            return -1;
        }
        if (next < -1) {
            return 15;
        }
        return next;
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof LyricsGuiHolder) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        HumanEntity humanEntity;
        if (e.getInventory().getHolder() instanceof LyricsGuiHolder && (humanEntity = e.getPlayer()) instanceof Player) {
            Player player = (Player)humanEntity;
            this.plugin.getHologramPreview().hide(player);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        this.plugin.getHologramPreview().hide(e.getPlayer());
        LyricsPrefs.forget(e.getPlayer().getUniqueId());
    }
}

