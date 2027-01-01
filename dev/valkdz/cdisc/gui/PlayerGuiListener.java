/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.block.Block
 *  org.bukkit.command.CommandSender
 *  org.bukkit.entity.HumanEntity
 *  org.bukkit.entity.Player
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.EventPriority
 *  org.bukkit.event.Listener
 *  org.bukkit.event.inventory.InventoryClickEvent
 *  org.bukkit.event.inventory.InventoryCloseEvent
 *  org.bukkit.event.inventory.InventoryDragEvent
 *  org.bukkit.event.player.AsyncPlayerChatEvent
 *  org.bukkit.event.player.PlayerQuitEvent
 *  org.bukkit.inventory.InventoryHolder
 */
package dev.valkdz.cdisc.gui;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.config.GuiTheme;
import dev.valkdz.cdisc.config.PlayerPrefs;
import dev.valkdz.cdisc.gui.PlayerActions;
import dev.valkdz.cdisc.gui.PlayerGuiHolder;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import dev.valkdz.cdisc.permission.Action;
import dev.valkdz.cdisc.util.TimeUtils;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.InventoryHolder;

public class PlayerGuiListener
implements Listener {
    private final Main plugin;

    public PlayerGuiListener(Main plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        InventoryHolder inventoryHolder = e.getInventory().getHolder();
        if (!(inventoryHolder instanceof PlayerGuiHolder)) {
            return;
        }
        PlayerGuiHolder holder = (PlayerGuiHolder)inventoryHolder;
        e.setCancelled(true);
        if (e.getClickedInventory() == null || e.getClickedInventory() != e.getView().getTopInventory()) {
            return;
        }
        HumanEntity humanEntity = e.getWhoClicked();
        if (!(humanEntity instanceof Player)) {
            return;
        }
        Player player = (Player)humanEntity;
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        Block block = holder.getBlock();
        boolean playing = apm.hasActiveSession(block);
        if (playing && apm.getGeneration(block) != holder.getGeneration()) {
            player.closeInventory();
            return;
        }
        if (!playing && !this.plugin.getPlayerGuiManager().canOpen(apm, block)) {
            player.closeInventory();
            return;
        }
        if (holder.isLocal()) {
            this.onLocalClick(e, player, block);
            return;
        }
        if (holder.isAdvanced()) {
            this.onAdvancedClick(e, player, block);
            return;
        }
        if (holder.getView() == PlayerGuiHolder.View.THEMES) {
            this.onThemesClick(e, player, block);
            return;
        }
        Action needed = PlayerGuiListener.actionFor(e.getSlot(), playing, e.isShiftClick());
        if (needed != null && !this.plugin.getPermissions().allows((CommandSender)player, needed)) {
            return;
        }
        PlayerActions actions = this.plugin.getPlayerActions();
        if (!playing) {
            switch (e.getSlot()) {
                case 4: {
                    actions.startFromIdle(block, 0);
                    break;
                }
                case 5: {
                    actions.startFromIdle(block, 1);
                    break;
                }
                case 3: {
                    actions.startFromIdle(block, -1);
                    break;
                }
                case 7: {
                    actions.cycleRepeat(block);
                    break;
                }
                case 8: {
                    apm.toggleShuffle(block);
                    break;
                }
                case 1: {
                    actions.openQueue(player, block);
                    break;
                }
                case 9: {
                    this.plugin.getPlayerGuiManager().openAdvanced(player, block);
                    break;
                }
                case 12: {
                    this.plugin.getLibraryGuiManager().toggleStar(player, block);
                    break;
                }
                case 17: {
                    player.closeInventory();
                    break;
                }
                default: {
                    return;
                }
            }
            if (e.getSlot() != 17 && e.getSlot() != 1 && e.getSlot() != 9) {
                this.plugin.getPlayerGuiManager().refresh(player, block);
            }
            return;
        }
        boolean stateChanged = true;
        switch (e.getSlot()) {
            case 0: {
                stateChanged = false;
                if (!apm.isLive(block)) {
                    player.closeInventory();
                }
                actions.enterChatSeek(player, block);
                break;
            }
            case 2: {
                stateChanged = actions.seek(player, block, false);
                break;
            }
            case 6: {
                stateChanged = actions.seek(player, block, true);
                break;
            }
            case 3: {
                actions.skipToPrevious(block);
                break;
            }
            case 5: {
                actions.skipToNext(block);
                break;
            }
            case 4: {
                actions.togglePause(block);
                break;
            }
            case 7: {
                actions.cycleRepeat(block);
                break;
            }
            case 8: {
                actions.toggleShuffle(player, block);
                break;
            }
            case 1: {
                stateChanged = false;
                actions.openQueue(player, block);
                break;
            }
            case 10: {
                stateChanged = false;
                this.plugin.getBroadcastGui().openStation(player, block);
                break;
            }
            case 9: {
                stateChanged = false;
                this.plugin.getPlayerGuiManager().openAdvanced(player, block);
                break;
            }
            case 13: {
                if (!this.plugin.cdiscConfig().isLyricsEnabled()) {
                    stateChanged = false;
                    break;
                }
                if (e.isShiftClick()) {
                    stateChanged = false;
                    actions.openMyLyricsLook(player);
                    break;
                }
                actions.cycleLyrics(player, block, !e.isRightClick());
                break;
            }
            case 14: {
                stateChanged = false;
                actions.cycleVersion(player, block, !e.isRightClick());
                break;
            }
            case 12: {
                this.plugin.getLibraryGuiManager().toggleStar(player, block);
                break;
            }
            case 17: {
                player.closeInventory();
                break;
            }
            default: {
                stateChanged = false;
            }
        }
        if (stateChanged && e.getSlot() != 17) {
            this.plugin.getPlayerGuiManager().refresh(player, block);
        }
    }

    private void onAdvancedClick(InventoryClickEvent e, Player player, Block block) {
        Action needed;
        PlayerActions actions = this.plugin.getPlayerActions();
        int slot = e.getSlot();
        if (slot == 17) {
            player.closeInventory();
            return;
        }
        if (slot == 9) {
            this.plugin.getPlayerGuiManager().open(player, block);
            return;
        }
        if (slot == 13) {
            this.plugin.getPlayerGuiManager().openThemes(player, block);
            return;
        }
        switch (slot) {
            case 1: {
                Action action = Action.PLAYER_CHANNELS;
                break;
            }
            case 2: {
                Action action = Action.PLAYER_BEACON;
                break;
            }
            case 3: {
                Action action = Action.PLAYER_VOLUME;
                break;
            }
            case 4: {
                Action action = Action.PLAYER_LOCAL_VOLUME;
                break;
            }
            case 5: {
                Action action = Action.QUEUE_CROSSFADE;
                break;
            }
            case 6: {
                Action action = Action.PLAYER_PORTABLE;
                break;
            }
            case 7: {
                Action action = Action.PLAYER_MESSAGES;
                break;
            }
            default: {
                Action action = needed = null;
            }
        }
        if (needed != null && !this.plugin.getPermissions().allows((CommandSender)player, needed)) {
            return;
        }
        switch (slot) {
            case 0: {
                actions.openPair(player, block);
                break;
            }
            case 1: {
                actions.openSpeakerSettings(player, block);
                break;
            }
            case 6: {
                if (!actions.pickUp(player, block)) break;
                player.closeInventory();
                break;
            }
            case 2: {
                if (!e.isLeftClick()) {
                    return;
                }
                actions.cycleBeaconLevel(block);
                this.plugin.getPlayerGuiManager().refresh(player, block);
                break;
            }
            case 3: {
                actions.stepSpeakerVolume(block, !e.isRightClick());
                this.plugin.getPlayerGuiManager().refresh(player, block);
                break;
            }
            case 4: {
                if (e.isShiftClick()) {
                    actions.followJukeboxVolume(player, block);
                } else {
                    actions.stepLocalVolume(player, block, !e.isRightClick());
                }
                this.plugin.getPlayerGuiManager().refresh(player, block);
                break;
            }
            case 5: {
                actions.toggleCrossfade(block);
                this.plugin.getPlayerGuiManager().refresh(player, block);
                break;
            }
            case 7: {
                actions.toggleTrackMessages(player);
                this.plugin.getPlayerGuiManager().refresh(player, block);
                break;
            }
        }
    }

    private void onThemesClick(InventoryClickEvent e, Player player, Block block) {
        int slot = e.getSlot();
        if (slot == 17) {
            player.closeInventory();
            return;
        }
        if (slot == 9) {
            this.plugin.getPlayerGuiManager().openAdvanced(player, block);
            return;
        }
        GuiTheme[] themes = GuiTheme.values();
        int index = slot - 3;
        if (slot == 2) {
            PlayerPrefs.followServerTheme(player);
        } else if (index >= 0 && index < themes.length) {
            PlayerPrefs.setTheme(player, themes[index]);
        } else {
            return;
        }
        player.sendMessage(this.plugin.getMessageManager().get(player, "gui.theme.set", this.plugin.getPlayerGuiManager().chosenThemeName(player)));
        this.plugin.getPlayerGuiManager().refresh(player, block);
    }

    private void onLocalClick(InventoryClickEvent e, Player player, Block block) {
        Action needed;
        PlayerActions actions = this.plugin.getPlayerActions();
        int slot = e.getSlot();
        if (slot == 17) {
            player.closeInventory();
            return;
        }
        switch (slot) {
            case 13: {
                Action action;
                if (e.isShiftClick()) {
                    action = Action.LYRICS_PRESET;
                    break;
                }
                action = Action.LYRICS_TOGGLE;
                break;
            }
            case 11: {
                Action action = Action.PLAYER_MESSAGES;
                break;
            }
            case 15: {
                Action action = Action.PLAYER_LOCAL_VOLUME;
                break;
            }
            case 12: {
                Action action = Action.DISC_LIBRARY;
                break;
            }
            default: {
                Action action = needed = null;
            }
        }
        if (needed == null || !this.plugin.getPermissions().allows((CommandSender)player, needed)) {
            return;
        }
        switch (slot) {
            case 13: {
                if (!this.plugin.cdiscConfig().isLyricsEnabled()) {
                    return;
                }
                if (e.isShiftClick()) {
                    actions.openMyLyricsLook(player);
                    return;
                }
                actions.cycleLyrics(player, block, !e.isRightClick());
                break;
            }
            case 11: {
                actions.toggleTrackMessages(player);
                break;
            }
            case 12: {
                this.plugin.getLibraryGuiManager().toggleStar(player, block);
                break;
            }
            case 15: {
                if (!this.plugin.getPlayerGuiManager().carries(player, block)) {
                    return;
                }
                if (e.isShiftClick()) {
                    actions.followJukeboxVolume(player, block);
                    break;
                }
                actions.stepLocalVolume(player, block, !e.isRightClick());
                break;
            }
            default: {
                return;
            }
        }
        this.plugin.getPlayerGuiManager().refresh(player, block);
    }

    private static Action actionFor(int slot, boolean playing, boolean shiftClick) {
        return switch (slot) {
            case 1 -> Action.QUEUE_OPEN;
            case 0, 2, 6 -> Action.PLAYER_SEEK;
            case 3 -> {
                if (playing) {
                    yield Action.PLAYER_PREVIOUS;
                }
                yield Action.PLAYER_PLAY;
            }
            case 5 -> {
                if (playing) {
                    yield Action.PLAYER_NEXT;
                }
                yield Action.PLAYER_PLAY;
            }
            case 4 -> {
                if (playing) {
                    yield Action.PLAYER_PAUSE;
                }
                yield Action.PLAYER_PLAY;
            }
            case 7 -> Action.PLAYER_REPEAT;
            case 8 -> Action.PLAYER_SHUFFLE;
            case 13 -> {
                if (shiftClick) {
                    yield Action.LYRICS_PRESET;
                }
                yield Action.LYRICS_TOGGLE;
            }
            case 14 -> Action.PLAYER_VERSIONS;
            case 12 -> Action.DISC_LIBRARY;
            default -> null;
        };
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof PlayerGuiHolder) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        InventoryHolder inventoryHolder = e.getInventory().getHolder();
        if (inventoryHolder instanceof PlayerGuiHolder) {
            PlayerGuiHolder holder = (PlayerGuiHolder)inventoryHolder;
            inventoryHolder = e.getPlayer();
            if (inventoryHolder instanceof Player) {
                Player player = (Player)inventoryHolder;
                this.plugin.getPlayerGuiManager().onClosed(player, holder.getBlock());
            }
        }
    }

    @EventHandler(priority=EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent e) {
        Player player = e.getPlayer();
        Block block = this.plugin.getPlayerGuiManager().getAwaitingSeekChat(player);
        if (block == null) {
            return;
        }
        e.setCancelled(true);
        this.plugin.getPlayerGuiManager().exitChatSeekMode(player);
        String typed = e.getMessage().trim();
        if (typed.equals(".")) {
            return;
        }
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        if (apm.isLive(block)) {
            player.sendMessage(this.plugin.getMessageManager().get(player, "gui.seek.live_blocked", new Object[0]));
            return;
        }
        Long ms = TimeUtils.parseTimecode(typed);
        if (ms != null && apm.hasActiveSession(block)) {
            apm.seekTo(block, ms);
            player.sendMessage(this.plugin.getMessageManager().get(player, "gui.seek.success", TimeUtils.format(ms)));
        } else {
            player.sendMessage(this.plugin.getMessageManager().get(player, "gui.seek.invalid", new Object[0]));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        this.plugin.getPlayerGuiManager().exitChatSeekMode(e.getPlayer());
    }
}

