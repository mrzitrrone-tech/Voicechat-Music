/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.Material
 *  org.bukkit.block.Block
 *  org.bukkit.block.BlockState
 *  org.bukkit.block.Jukebox
 *  org.bukkit.block.data.BlockData
 *  org.bukkit.block.data.Levelled
 *  org.bukkit.command.CommandSender
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.inventory.Inventory
 *  org.bukkit.inventory.InventoryHolder
 *  org.bukkit.inventory.InventoryView
 *  org.bukkit.inventory.ItemStack
 *  org.bukkit.inventory.meta.BlockDataMeta
 *  org.bukkit.inventory.meta.ItemMeta
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.gui;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.config.Config;
import dev.valkdz.cdisc.config.GuiTheme;
import dev.valkdz.cdisc.config.MessageManager;
import dev.valkdz.cdisc.config.PlayerPrefs;
import dev.valkdz.cdisc.feature.karaoke.TrackVersions;
import dev.valkdz.cdisc.feature.lyrics.LyricsMode;
import dev.valkdz.cdisc.feature.lyrics.LyricsPrefs;
import dev.valkdz.cdisc.feature.lyrics.LyricsRenderer;
import dev.valkdz.cdisc.feature.lyrics.LyricsService;
import dev.valkdz.cdisc.feature.lyrics.LyricsStyle;
import dev.valkdz.cdisc.feature.lyrics.chat.ChatFeed;
import dev.valkdz.cdisc.feature.portable.PortableJukeboxManager;
import dev.valkdz.cdisc.feature.speaker.SpeakerGroup;
import dev.valkdz.cdisc.feature.speaker.SpeakerSettings;
import dev.valkdz.cdisc.gui.GuiHeads;
import dev.valkdz.cdisc.gui.Icons;
import dev.valkdz.cdisc.gui.PlayerActions;
import dev.valkdz.cdisc.gui.PlayerGuiHolder;
import dev.valkdz.cdisc.gui.ScreenPreferences;
import dev.valkdz.cdisc.jukebox.BeaconUtils;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import dev.valkdz.cdisc.jukebox.packet.TitleRefresh;
import dev.valkdz.cdisc.jukebox.queue.DiscQueue;
import dev.valkdz.cdisc.jukebox.queue.RepeatMode;
import dev.valkdz.cdisc.permission.Action;
import dev.valkdz.cdisc.util.HeadUtils;
import dev.valkdz.cdisc.util.Tasks;
import dev.valkdz.cdisc.util.TimeUtils;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Jukebox;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockDataMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;

public class PlayerGuiManager {
    public static final int GUI_SIZE = 18;
    public static final int SLOT_INFO = 0;
    public static final int SLOT_QUEUE = 1;
    public static final int SLOT_SEEK_BACK = 2;
    public static final int SLOT_PREV = 3;
    public static final int SLOT_PAUSE = 4;
    public static final int SLOT_NEXT = 5;
    public static final int SLOT_SEEK_FORWARD = 6;
    public static final int SLOT_REPEAT = 7;
    public static final int SLOT_SHUFFLE = 8;
    public static final int SLOT_ADVANCED = 9;
    public static final int SLOT_BROADCAST = 10;
    public static final int SLOT_STAR = 12;
    public static final int SLOT_LYRICS = 13;
    public static final int SLOT_VERSION = 14;
    public static final int SLOT_EXIT = 17;
    public static final int ADV_PAIR = 0;
    public static final int ADV_CHANNELS = 1;
    public static final int ADV_BEACON = 2;
    public static final int ADV_VOLUME = 3;
    public static final int ADV_LOCAL_VOLUME = 4;
    public static final int ADV_CROSSFADE = 5;
    public static final int ADV_PORTABLE = 6;
    public static final int ADV_TRACK_MESSAGES = 7;
    public static final int ADV_BACK = 9;
    public static final int ADV_THEME = 13;
    public static final int THEME_AUTO = 2;
    public static final int THEME_FIRST = 3;
    public static final int LOCAL_TRACK_MESSAGES = 11;
    public static final int LOCAL_VOLUME = 15;
    private static final long SEEK_STEP_MS = 5000L;
    private final Map<Block, Set<Player>> openViewers = new ConcurrentHashMap<Block, Set<Player>>();
    private final Map<UUID, Block> awaitingSeekChat = new ConcurrentHashMap<UUID, Block>();
    private final Map<UUID, String> lastLyrics = new ConcurrentHashMap<UUID, String>();
    private final Main plugin;
    private Tasks.Handle titleUpdateTask;

    public PlayerGuiManager(Main plugin) {
        this.plugin = plugin;
    }

    public void start() {
        this.titleUpdateTask = Tasks.globalTimer((Plugin)this.plugin, this::refreshOpenScreens, 1L, 10L);
    }

    public void stop() {
        if (this.titleUpdateTask != null) {
            this.titleUpdateTask.cancel();
            this.titleUpdateTask = null;
        }
    }

    private void refreshOpenScreens() {
        TrackVersions versions = this.plugin.getTrackVersions();
        if (versions != null) {
            versions.keepWarm(this.versionWatchers());
        }
        if (this.openViewers.isEmpty()) {
            return;
        }
        for (Map.Entry<Block, Set<Player>> entry : this.openViewers.entrySet()) {
            Block block = entry.getKey();
            PlaybackManager.PlaybackInfo info = this.plugin.getAudioPlayerManager().getPlaybackInfo(block);
            if (info == null) continue;
            String progress_position = TimeUtils.formatCompact(info.position());
            String progress_duration = TimeUtils.formatCompact(info.duration());
            for (Player player : entry.getValue()) {
                if (!player.isOnline()) continue;
                Tasks.onEntity((Plugin)this.plugin, (Entity)player, () -> {
                    String title;
                    PlayerGuiHolder holder;
                    InventoryView view = player.getOpenInventory();
                    InventoryHolder patt0$temp = view.getTopInventory().getHolder();
                    if (!(patt0$temp instanceof PlayerGuiHolder) || !(holder = (PlayerGuiHolder)patt0$temp).getBlock().equals((Object)block) || holder.getView() != PlayerGuiHolder.View.MAIN) {
                        return;
                    }
                    String string = title = info.live() ? this.plugin.getMessageManager().get(player, "gui.title_live", new Object[0]) : this.plugin.getMessageManager().get(player, "gui.title_progress", progress_position, progress_duration);
                    if (!title.equals(view.getTitle())) {
                        TitleRefresh.setTitle(player, view, title);
                    }
                    this.refreshLyricsItem(player, view.getTopInventory(), block, info);
                });
            }
        }
    }

    private Set<Block> versionWatchers() {
        HashSet<Block> watched = new HashSet<Block>();
        block0: for (Map.Entry<Block, Set<Player>> entry : this.openViewers.entrySet()) {
            for (Player player : entry.getValue()) {
                if (!player.isOnline() || !this.plugin.getPermissions().allows((CommandSender)player, Action.PLAYER_VERSIONS)) continue;
                watched.add(entry.getKey());
                continue block0;
            }
        }
        return watched;
    }

    private void refreshLyricsItem(Player player, Inventory inventory, Block block, PlaybackManager.PlaybackInfo info) {
        String rendered;
        if (!this.plugin.cdiscConfig().isLyricsEnabled()) {
            return;
        }
        ItemStack item = this.buildLyricsItem(player, block, info);
        if (item == null) {
            return;
        }
        ItemMeta meta = item.getItemMeta();
        String string = rendered = meta == null || meta.getLore() == null ? "" : String.join((CharSequence)"\n", meta.getLore());
        if (rendered.equals(this.lastLyrics.get(player.getUniqueId()))) {
            return;
        }
        this.lastLyrics.put(player.getUniqueId(), rendered);
        inventory.setItem(13, item);
    }

    public void open(Player player, Block block) {
        if (!this.plugin.getPermissions().allows((CommandSender)player, Action.PLAYER_GUI)) {
            return;
        }
        if (!this.plugin.getRegionGuard().require(player, block)) {
            return;
        }
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        if (!this.canOpen(apm, block)) {
            player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, "command.player.no_jukebox", new Object[0]));
            return;
        }
        boolean local = this.plugin.getJukeboxViewers().heldByOther(block, player);
        if (local && !this.hasLocalControls(player, block)) {
            player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, "gui.queue.busy", new Object[0]));
            return;
        }
        if (!local) {
            this.plugin.getScreenPreferences().setLast(player.getUniqueId(), ScreenPreferences.Screen.PLAYER);
        }
        this.show(player, block, new PlayerGuiHolder(block, apm.getGeneration(block), local, PlayerGuiHolder.View.MAIN));
    }

    public void openAdvanced(Player player, Block block) {
        if (!this.plugin.getPermissions().allows((CommandSender)player, Action.PLAYER_GUI)) {
            return;
        }
        if (!this.plugin.getRegionGuard().require(player, block)) {
            return;
        }
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        if (!this.canOpen(apm, block) || this.plugin.getJukeboxViewers().heldByOther(block, player)) {
            this.open(player, block);
            return;
        }
        this.plugin.getScreenPreferences().setLast(player.getUniqueId(), ScreenPreferences.Screen.ADVANCED);
        this.show(player, block, new PlayerGuiHolder(block, apm.getGeneration(block), false, PlayerGuiHolder.View.ADVANCED));
    }

    public void openThemes(Player player, Block block) {
        if (!this.plugin.getPermissions().allows((CommandSender)player, Action.PLAYER_GUI)) {
            return;
        }
        if (!this.plugin.getRegionGuard().require(player, block)) {
            return;
        }
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        if (!this.canOpen(apm, block) || this.plugin.getJukeboxViewers().heldByOther(block, player)) {
            this.open(player, block);
            return;
        }
        this.show(player, block, new PlayerGuiHolder(block, apm.getGeneration(block), false, PlayerGuiHolder.View.THEMES));
    }

    public void openRemembered(Player player, Block block) {
        ScreenPreferences.Screen last = this.plugin.getScreenPreferences().last(player.getUniqueId());
        if (last == null) {
            last = this.plugin.getAudioPlayerManager().queueSize(block) > 1 ? ScreenPreferences.Screen.QUEUE : ScreenPreferences.Screen.PLAYER;
        }
        switch (last) {
            case QUEUE: {
                if (this.may(player, Action.QUEUE_OPEN)) {
                    this.plugin.getQueueGuiManager().open(player, block);
                    break;
                }
                this.open(player, block);
                break;
            }
            case ADVANCED: {
                this.openAdvanced(player, block);
                break;
            }
            default: {
                this.open(player, block);
            }
        }
    }

    private void show(Player player, Block block, PlayerGuiHolder holder) {
        boolean local = holder.isLocal();
        MessageManager messageManager = this.plugin.getMessageManager();
        String title = messageManager.get(player, switch (holder.getView()) {
            case PlayerGuiHolder.View.ADVANCED -> "gui.advanced.title";
            case PlayerGuiHolder.View.THEMES -> "gui.theme.title";
            default -> "gui.title";
        }, new Object[0]);
        Inventory inventory = Bukkit.createInventory((InventoryHolder)holder, (int)18, (String)title);
        holder.setInventory(inventory);
        this.refresh(player, inventory, block);
        player.openInventory(inventory);
        if (local) {
            player.sendMessage("\u00a77" + this.plugin.getMessageManager().get(player, "gui.local.notice", new Object[0]));
        } else {
            this.plugin.getJukeboxViewers().claim(block, player);
        }
        this.openViewers.computeIfAbsent(block, b -> ConcurrentHashMap.newKeySet()).add(player);
        TitleRefresh.attach(player);
    }

    public boolean canOpen(PlaybackManager apm, Block block) {
        Jukebox jukebox;
        if (apm.hasActiveSession(block)) {
            return true;
        }
        if (apm.getQueue(block) != null) {
            return true;
        }
        if (this.plugin.getPortableJukeboxManager() != null && this.plugin.getPortableJukeboxManager().carryOfBlock(block) != null) {
            return true;
        }
        BlockState blockState = block.getState();
        return blockState instanceof Jukebox && (jukebox = (Jukebox)blockState).hasRecord();
    }

    public void onClosed(Player player, Block block) {
        this.plugin.getJukeboxViewers().release(block, player);
        this.lastLyrics.remove(player.getUniqueId());
        TitleRefresh.detach(player);
        Set<Player> viewers = this.openViewers.get(block);
        if (viewers == null) {
            return;
        }
        viewers.remove(player);
        if (viewers.isEmpty()) {
            this.openViewers.remove(block);
        }
    }

    public void forceCloseFor(Block block) {
        this.plugin.getJukeboxViewers().clear(block);
        Set<Player> viewers = this.openViewers.remove(block);
        if (viewers == null) {
            return;
        }
        for (Player p : viewers) {
            if (!p.isOnline()) continue;
            Tasks.onEntity((Plugin)this.plugin, (Entity)p, () -> ((Player)p).closeInventory());
        }
    }

    public void refresh(Player player, Block block) {
        PlayerGuiHolder holder;
        InventoryView view = player.getOpenInventory();
        Inventory top = view.getTopInventory();
        InventoryHolder inventoryHolder = top.getHolder();
        if (!(inventoryHolder instanceof PlayerGuiHolder) || !(holder = (PlayerGuiHolder)inventoryHolder).getBlock().equals((Object)block)) {
            return;
        }
        this.refresh(player, top, block);
    }

    private boolean hasLocalControls(Player player, Block block) {
        return this.plugin.cdiscConfig().isLyricsEnabled() && (this.may(player, Action.LYRICS_TOGGLE) || this.may(player, Action.LYRICS_PRESET)) || this.may(player, Action.PLAYER_MESSAGES) || this.may(player, Action.PLAYER_LOCAL_VOLUME) && this.carries(player, block);
    }

    private void refreshLocal(Player player, Inventory inventory, Block block, PlaybackManager.PlaybackInfo info) {
        ItemStack filler = this.fillerPane(player);
        for (int slot = 0; slot < inventory.getSize(); ++slot) {
            inventory.setItem(slot, filler);
        }
        inventory.setItem(0, this.buildLocalNoticeItem(player));
        inventory.setItem(17, this.buildExitItem(player));
        ItemStack lyrics = this.may(player, Action.LYRICS_TOGGLE) || this.may(player, Action.LYRICS_PRESET) ? this.buildLyricsItem(player, block, info) : null;
        inventory.setItem(13, lyrics != null ? lyrics : filler);
        this.rememberLyrics(player, lyrics);
        inventory.setItem(11, this.may(player, Action.PLAYER_MESSAGES) ? this.buildTrackMessagesItem(player) : filler);
        inventory.setItem(12, this.starOrFiller(player, block, filler));
        ItemStack local = this.may(player, Action.PLAYER_LOCAL_VOLUME) ? this.buildLocalVolumeItem(player, block) : null;
        inventory.setItem(15, local != null ? local : filler);
    }

    private ItemStack buildLocalNoticeItem(Player player) {
        ItemStack item = new ItemStack(Material.STRUCTURE_VOID);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("\u00a7e" + this.plugin.getMessageManager().get(player, "gui.local.name", new Object[0]));
            meta.setLore(List.of("\u00a77" + this.plugin.getMessageManager().get(player, "gui.local.lore", new Object[0])));
            item.setItemMeta(meta);
        }
        return item;
    }

    boolean carries(Player player, Block block) {
        if (this.plugin.getPortableJukeboxManager() == null) {
            return false;
        }
        PortableJukeboxManager.Carry carry = this.plugin.getPortableJukeboxManager().carryOfBlock(block);
        return carry != null && carry.carrier().equals(player.getUniqueId());
    }

    private void refresh(Player player, Inventory inventory, Block block) {
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        PlaybackManager.PlaybackInfo info = apm.getPlaybackInfo(block);
        InventoryHolder inventoryHolder = inventory.getHolder();
        if (inventoryHolder instanceof PlayerGuiHolder) {
            PlayerGuiHolder holder = (PlayerGuiHolder)inventoryHolder;
            if (holder.isLocal()) {
                this.refreshLocal(player, inventory, block, info);
                return;
            }
            if (holder.isAdvanced()) {
                this.refreshAdvanced(player, inventory, block);
                return;
            }
            if (holder.getView() == PlayerGuiHolder.View.THEMES) {
                this.refreshThemes(player, inventory);
                return;
            }
        }
        ItemStack filler = this.fillerPane(player);
        for (int slot = 9; slot < inventory.getSize(); ++slot) {
            inventory.setItem(slot, filler);
        }
        boolean playing = info != null;
        inventory.setItem(0, playing ? this.buildInfoItem(player, info) : this.buildIdleItem(player, block));
        inventory.setItem(1, this.may(player, Action.QUEUE_OPEN) ? this.buildQueueButton(player) : filler);
        boolean seekable = this.may(player, Action.PLAYER_SEEK);
        inventory.setItem(2, !seekable ? filler : (playing ? this.buildSeekItem(player, false) : this.inert(player)));
        inventory.setItem(6, !seekable ? filler : (playing ? this.buildSeekItem(player, true) : this.inert(player)));
        inventory.setItem(3, this.mayControl(player, playing, Action.PLAYER_PREVIOUS) ? this.buildTrackNavItem(player, false) : filler);
        inventory.setItem(4, this.mayControl(player, playing, Action.PLAYER_PAUSE) ? this.buildPauseItem(player, info) : filler);
        inventory.setItem(5, this.mayControl(player, playing, Action.PLAYER_NEXT) ? this.buildTrackNavItem(player, true) : filler);
        inventory.setItem(7, this.may(player, Action.PLAYER_REPEAT) ? this.buildRepeatItem(player, block, info) : filler);
        inventory.setItem(8, this.may(player, Action.PLAYER_SHUFFLE) ? this.buildShuffleItem(player, block) : filler);
        inventory.setItem(9, this.advancedItems(player, block).isEmpty() ? filler : this.buildAdvancedItem(player));
        inventory.setItem(10, this.plugin.getBroadcastManager() != null && this.plugin.getBroadcastManager().canControl(player, block) ? this.buildBroadcastItem(player) : filler);
        ItemStack lyrics = this.may(player, Action.LYRICS_TOGGLE) || this.may(player, Action.LYRICS_PRESET) ? this.buildLyricsItem(player, block, info) : null;
        inventory.setItem(13, lyrics != null ? lyrics : filler);
        this.rememberLyrics(player, lyrics);
        ItemStack version = playing && this.may(player, Action.PLAYER_VERSIONS) ? this.buildVersionItem(player, block) : null;
        inventory.setItem(14, version != null ? version : filler);
        inventory.setItem(12, this.starOrFiller(player, block, filler));
        inventory.setItem(17, this.buildExitItem(player));
    }

    private ItemStack starOrFiller(Player player, Block block, ItemStack filler) {
        if (!this.may(player, Action.DISC_LIBRARY)) {
            return filler;
        }
        ItemStack star = this.plugin.getLibraryGuiManager().starItem(player, block);
        return star != null ? star : filler;
    }

    public void refreshViewers(Block block) {
        Set<Player> viewers = this.openViewers.get(block);
        if (viewers == null) {
            return;
        }
        for (Player player : viewers) {
            if (!player.isOnline()) continue;
            Tasks.onEntity((Plugin)this.plugin, (Entity)player, () -> this.refresh(player, block));
        }
    }

    private ItemStack buildVersionItem(Player player, Block block) {
        ItemStack itemStack;
        boolean choice;
        TrackVersions versions = this.plugin.getTrackVersions();
        if (versions == null || !versions.isEnabled()) {
            return null;
        }
        TrackVersions.View view = versions.view(block);
        if (view == null) {
            return null;
        }
        boolean searching = view.status() == TrackVersions.Status.SEARCHING;
        boolean bl = choice = view.available().size() > 1;
        if (!choice) {
            itemStack = Icons.pick(player, GuiHeads.VERSION_WAIT, Material.SPYGLASS);
        } else {
            switch (view.active()) {
                default: {
                    throw new IncompatibleClassChangeError();
                }
                case ORIGINAL: {
                    itemStack = Icons.pick(player, GuiHeads.VERSION_ORIGINAL, Material.MUSIC_DISC_CAT);
                    break;
                }
                case UNCENSORED: {
                    itemStack = Icons.pick(player, GuiHeads.VERSION_UNCENSORED, Material.WRITTEN_BOOK);
                    break;
                }
                case OTHER: {
                    itemStack = new ItemStack(Material.MUSIC_DISC_MALL);
                    break;
                }
                case MINUS: {
                    itemStack = Icons.pick(player, GuiHeads.VERSION_MINUS, Material.NOTE_BLOCK);
                }
            }
        }
        ItemStack item = itemStack;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.versions.name", new Object[0]));
        ArrayList<Object> lore = new ArrayList<Object>();
        if (!choice) {
            lore.add(this.plugin.getMessageManager().get(player, searching ? "gui.versions.searching" : "gui.versions.none", new Object[0]));
        } else {
            PlayerActions actions = this.plugin.getPlayerActions();
            for (TrackVersions.Kind kind : view.available()) {
                lore.add((kind == view.active() ? "\u00a7a\u25b8 " : "\u00a78  ") + actions.versionName(player, kind));
            }
            if (view.switching() != null) {
                lore.add(this.plugin.getMessageManager().get(player, "gui.versions.switching", actions.versionName(player, view.switching())));
            } else if (searching) {
                lore.add(this.plugin.getMessageManager().get(player, "gui.versions.still_searching", new Object[0]));
            }
        }
        if (view.words() > 0) {
            lore.add(this.plugin.getMessageManager().get(player, "gui.versions.censored", view.words()));
        }
        if (view.available().contains((Object)TrackVersions.Kind.OTHER) && !view.differsAtMs().isEmpty()) {
            ArrayList<String> moments = new ArrayList<String>();
            Iterator<Object> iterator = view.differsAtMs().iterator();
            while (iterator.hasNext()) {
                long at = (Long)iterator.next();
                moments.add(TimeUtils.formatCompact(at));
            }
            lore.add(this.plugin.getMessageManager().get(player, "gui.versions.differs", String.join((CharSequence)", ", moments)));
        }
        if (choice) {
            lore.add(this.plugin.getMessageManager().get(player, "gui.versions.hint", new Object[0]));
        }
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private void refreshAdvanced(Player player, Inventory inventory, Block block) {
        ItemStack filler = this.fillerPane(player);
        for (int slot = 0; slot < inventory.getSize(); ++slot) {
            inventory.setItem(slot, filler);
        }
        this.advancedItems(player, block).forEach((arg_0, arg_1) -> ((Inventory)inventory).setItem(arg_0, arg_1));
        inventory.setItem(13, this.buildThemeItem(player));
        inventory.setItem(9, this.buildBackItem(player));
        inventory.setItem(17, this.buildExitItem(player));
    }

    private Map<Integer, ItemStack> advancedItems(Player player, Block block) {
        LinkedHashMap<Integer, ItemStack> items = new LinkedHashMap<Integer, ItemStack>();
        if (this.mayPair(player, block)) {
            PlayerGuiManager.put(items, 0, this.buildPairItem(player, block));
        }
        if (this.may(player, Action.PLAYER_CHANNELS)) {
            PlayerGuiManager.put(items, 1, this.buildChannelItem(player, block));
        }
        if (this.may(player, Action.PLAYER_BEACON)) {
            PlayerGuiManager.put(items, 2, this.buildBeaconItem(player, block));
        }
        if (this.may(player, Action.PLAYER_VOLUME)) {
            PlayerGuiManager.put(items, 3, this.buildVolumeItem(player, block));
        }
        if (this.may(player, Action.PLAYER_LOCAL_VOLUME)) {
            PlayerGuiManager.put(items, 4, this.buildLocalVolumeItem(player, block));
        }
        if (this.may(player, Action.QUEUE_CROSSFADE)) {
            PlayerGuiManager.put(items, 5, this.buildCrossfadeItem(player, block));
        }
        if (this.may(player, Action.PLAYER_PORTABLE)) {
            PlayerGuiManager.put(items, 6, this.buildPortableItem(player, block));
        }
        if (this.may(player, Action.PLAYER_MESSAGES)) {
            PlayerGuiManager.put(items, 7, this.buildTrackMessagesItem(player));
        }
        return items;
    }

    private static void put(Map<Integer, ItemStack> items, int slot, ItemStack item) {
        if (item != null) {
            items.put(slot, item);
        }
    }

    private ItemStack buildAdvancedItem(Player player) {
        ItemStack item = Icons.pick(player, GuiHeads.SETTINGS, Material.COMPARATOR);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.advanced.name", new Object[0]));
        meta.setLore(List.of(this.plugin.getMessageManager().get(player, "gui.advanced.lore", new Object[0])));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildBroadcastItem(Player player) {
        ItemStack item = new ItemStack(Material.LIGHTNING_ROD);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "broadcast.gui.button", new Object[0]));
        meta.setLore(List.of(this.plugin.getMessageManager().get(player, "broadcast.gui.button_lore", new Object[0])));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildBackItem(Player player) {
        return this.buildBackItem(player, "gui.advanced.back");
    }

    private ItemStack buildBackItem(Player player, String key) {
        ItemStack item = Icons.pick(player, GuiHeads.BACK, Material.ARROW);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, key, new Object[0]));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildCrossfadeItem(Player player, Block block) {
        int seconds = this.plugin.getAudioPlayerManager().crossfadeSeconds();
        DiscQueue queue = this.plugin.getAudioPlayerManager().getQueue(block);
        boolean on = seconds > 0 && (queue == null || queue.isCrossfade());
        ItemStack item = on ? Icons.pick(player, GuiHeads.CROSSFADE_ON, Material.AMETHYST_SHARD) : Icons.pick(player, GuiHeads.CROSSFADE_OFF, Material.GRAY_DYE);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.crossfade.name", new Object[0]));
        ArrayList<String> lore = new ArrayList<String>();
        if (seconds <= 0) {
            lore.add(this.plugin.getMessageManager().get(player, "gui.crossfade.server_off", new Object[0]));
        } else {
            lore.add(on ? this.plugin.getMessageManager().get(player, "gui.crossfade.enabled", String.valueOf(seconds)) : this.plugin.getMessageManager().get(player, "gui.crossfade.disabled", new Object[0]));
            lore.add(this.plugin.getMessageManager().get(player, "gui.crossfade.hint", new Object[0]));
        }
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private boolean may(Player player, Action action) {
        return this.plugin.getPermissions().allows((CommandSender)player, action);
    }

    private boolean mayControl(Player player, boolean playing, Action action) {
        return this.may(player, playing ? action : Action.PLAYER_PLAY);
    }

    private boolean mayPair(Player player, Block block) {
        return this.may(player, this.plugin.getSpeakerGroupManager().groupAt(block) != null ? Action.PAIR_MANAGE : Action.PAIR_CREATE);
    }

    private ItemStack buildVolumeItem(Player player, Block block) {
        int volume;
        SpeakerSettings settings = SpeakerSettings.of(block);
        int n = volume = settings.isMuted() ? 0 : settings.volume();
        ItemStack item = Icons.pick(player, volume <= 0 ? GuiHeads.VOLUME_MUTE : (volume * 2 < 100 ? GuiHeads.VOLUME_LOW : GuiHeads.VOLUME_HIGH), PlayerGuiManager.lightFor(settings.volume()));
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.volume.name", new Object[0]));
        meta.setLore(List.of("\u00a77" + this.plugin.getMessageManager().get(player, settings.isMuted() ? "gui.volume.muted" : "gui.volume.value", settings.volume()), "", "\u00a78" + this.plugin.getMessageManager().get(player, "gui.volume.hint", new Object[0])));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildLocalVolumeItem(Player player, Block block) {
        if (!this.carries(player, block)) {
            return null;
        }
        int own = PlayerPrefs.localVolume(player);
        int jukebox = SpeakerSettings.of(block).volume();
        boolean following = own == -1;
        int level = following ? jukebox : own;
        int bars = level <= 0 ? 0 : Math.min(4, (level * 4 + 100 - 1) / 100);
        ItemStack item = Icons.pick(player, GuiHeads.LOCAL_VOLUME.get(bars), PlayerGuiManager.lightFor(level));
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.local_volume.name", new Object[0]));
        meta.setLore(List.of("\u00a77" + this.plugin.getMessageManager().get(player, following ? "gui.local_volume.following" : "gui.local_volume.value", following ? jukebox : own), "", "\u00a78" + this.plugin.getMessageManager().get(player, "gui.local_volume.hint", new Object[0]), "\u00a78" + this.plugin.getMessageManager().get(player, "gui.local_volume.reset_hint", new Object[0])));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildShuffleItem(Player player, Block block) {
        boolean on = this.plugin.getAudioPlayerManager().isShuffle(block);
        ItemStack item = on ? Icons.head(player, GuiHeads.SHUFFLE_ON, "ewogICJ0aW1lc3RhbXAiIDogMTc4Nzc3MDUyNTY0OCwKICAicHJvZmlsZUlkIiA6ICI0YWU5MTM5MzZhOGU0MWU0YWNlMTYyYjI4YmM0MzMwMyIsCiAgInByb2ZpbGVOYW1lIiA6ICJ6ZXJ2YXRpb24iLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNjJmNDc0YjcwNjhkYzMzYTM2ZTg4ZTM1MTZiZTM3Njg2N2IzMGM0NzhhMWIxMjAyYTM2ZjgyNDJjZDk1ZjU3OSIKICAgIH0KICB9Cn0=") : Icons.head(player, GuiHeads.SHUFFLE_OFF, "ewogICJ0aW1lc3RhbXAiIDogMTc4Nzc3MDUzMDI1MCwKICAicHJvZmlsZUlkIiA6ICIxMGY1MmQ4OTk5YTg0YWQyYWJhNDAwNDViOWE5NGQ0YiIsCiAgInByb2ZpbGVOYW1lIiA6ICJBZHJpYW5Kb2VLIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzY5MTFiN2Q2NGNjZmI5NDM1NjFjNTVhNDYyNjQ0ZGZiODliNDM1MWRlMDI0ODJkMzg2ZWIwMGNkZGM3ZjlkMTQiCiAgICB9CiAgfQp9");
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, on ? "gui.shuffle_on.name" : "gui.shuffle_off.name", new Object[0]));
        meta.setLore(List.of(this.plugin.getMessageManager().get(player, on ? "gui.shuffle_on.lore" : "gui.shuffle_off.lore", new Object[0])));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildIdleItem(Player player, Block block) {
        DiscQueue queue = this.plugin.getAudioPlayerManager().getQueue(block);
        int waiting = queue == null ? 0 : queue.filledCount();
        ItemStack item = new ItemStack(Material.GRAY_DYE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("\u00a77" + this.plugin.getMessageManager().get(player, "gui.info.idle", new Object[0]));
            meta.setLore(List.of("\u00a78" + this.plugin.getMessageManager().get(player, "gui.info.idle_lore", waiting)));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack inert(Player player) {
        ItemStack item = new ItemStack(Icons.pane(player, Material.LIGHT_GRAY_STAINED_GLASS_PANE));
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("\u00a78" + this.plugin.getMessageManager().get(player, "gui.info.idle_button", new Object[0]));
            item.setItemMeta(meta);
        }
        return item;
    }

    private void rememberLyrics(Player player, ItemStack item) {
        if (item == null) {
            this.lastLyrics.remove(player.getUniqueId());
            return;
        }
        ItemMeta meta = item.getItemMeta();
        this.lastLyrics.put(player.getUniqueId(), meta == null || meta.getLore() == null ? "" : String.join((CharSequence)"\n", meta.getLore()));
    }

    private ItemStack buildLyricsItem(Player player, Block block, PlaybackManager.PlaybackInfo info) {
        if (!this.plugin.cdiscConfig().isLyricsEnabled()) {
            return null;
        }
        LyricsMode current = LyricsPrefs.mode(player);
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.lyrics.name", new Object[0]));
        ArrayList<Object> lore = new ArrayList<Object>();
        lore.add(this.plugin.getMessageManager().get(player, "gui.lyrics.mode_title", new Object[0]));
        for (LyricsMode mode : LyricsMode.values()) {
            lore.add((mode == current ? "\u00a7a\u25b8 " : "\u00a78  ") + this.plugin.getMessageManager().get(player, mode.messageKey(), new Object[0]));
        }
        lore.add(this.plugin.getMessageManager().get(player, "gui.lyrics.click_views", new Object[0]));
        lore.add(this.plugin.getMessageManager().get(player, "gui.lyrics.click_look", new Object[0]));
        lore.addAll(this.lyricsLore(player, block, info));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private List<String> lyricsLore(Player player, Block block, PlaybackManager.PlaybackInfo info) {
        List<String> window;
        if (!this.plugin.cdiscConfig().isLyricsInGui()) {
            return List.of();
        }
        if (info == null) {
            return List.of();
        }
        Config config = this.plugin.cdiscConfig();
        LyricsRenderer.Options options = new LyricsRenderer.Options(config.getLyricsGuiLinesBefore(), config.getLyricsGuiLinesAfter(), LyricsStyle.of(config.getLyricsCurrentColor(), config.getLyricsOtherColor()), config.isLyricsCountdownEnabled() ? (long)config.getLyricsCountdownSeconds() * 1000L : 0L, config.getLyricsCountdownFilled(), config.getLyricsCountdownEmpty(), 1.0f);
        if (info.live()) {
            ChatFeed.Snapshot chat;
            ChatFeed.Snapshot snapshot = chat = this.plugin.getLiveChat() == null ? null : this.plugin.getLiveChat().read(info.uri());
            if (chat == null || chat.messages().isEmpty()) {
                String key = chat == null ? "gui.lyrics.live" : "gui.lyrics.chat_waiting";
                return List.of("", this.plugin.getMessageManager().get(player, key, new Object[0]));
            }
            window = LyricsRenderer.chat(chat.messages(), options, 255);
        } else {
            LyricsService service = this.plugin.getLyricsService();
            if (service == null) {
                return List.of();
            }
            LyricsService.Result result = service.lookup(info);
            if (!result.isFound()) {
                String key = result.state() == LyricsService.State.SEARCHING ? "gui.lyrics.searching" : "gui.lyrics.not_found";
                return List.of("", this.plugin.getMessageManager().get(player, key, new Object[0]));
            }
            long at = this.plugin.getAudioPlayerManager().lyricsPosition(block, info, result.lyrics());
            window = LyricsRenderer.window(result.lyrics(), at, options);
        }
        if (window.isEmpty()) {
            return List.of();
        }
        ArrayList<String> lore = new ArrayList<String>(window.size() + 1);
        lore.add("");
        lore.addAll(window);
        return lore;
    }

    private ItemStack buildTrackMessagesItem(Player player) {
        boolean on = PlayerPrefs.showsTrackMessages(player);
        ItemStack item = Icons.pick(player, on ? GuiHeads.MESSAGES_ON : GuiHeads.MESSAGES_OFF, Material.BELL);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.track_messages.name", new Object[0]));
        meta.setLore(List.of(this.plugin.getMessageManager().get(player, on ? "gui.track_messages.shown" : "gui.track_messages.hidden", new Object[0])));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildPairItem(Player player, Block block) {
        if (!this.plugin.cdiscConfig().isSpeakerGroupEnabled()) {
            return null;
        }
        SpeakerGroup group = this.plugin.getSpeakerGroupManager().groupAt(block);
        ItemStack item = Icons.pick(player, GuiHeads.PAIR, Material.JUKEBOX);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        ArrayList<String> lore = new ArrayList<String>();
        if (group == null) {
            meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.pair.button.unpaired", new Object[0]));
            lore.add(this.plugin.getMessageManager().get(player, "gui.pair.button.unpaired_hint", new Object[0]));
        } else {
            meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.pair.button.paired", group.name()));
            lore.add(this.plugin.getMessageManager().get(player, group.isMain(block.getLocation()) ? "gui.pair.role_main" : "gui.pair.role_speaker", new Object[0]));
            lore.add(this.plugin.getMessageManager().get(player, "gui.pair.button.members", String.valueOf(group.size())));
            lore.add(this.plugin.getMessageManager().get(player, "gui.pair.button.paired_hint", new Object[0]));
        }
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildChannelItem(Player player, Block block) {
        if (this.plugin.getSpeakerGroupManager().groupAt(block) != null) {
            return null;
        }
        SpeakerSettings settings = SpeakerSettings.of(block);
        ItemStack item = Icons.pick(player, GuiHeads.CHANNELS, Material.BREWING_STAND);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.channels.name", new Object[0]));
        ArrayList<String> lore = new ArrayList<String>();
        lore.add(this.plugin.getMessageManager().get(player, "gui.pair.member.channel", this.plugin.getMessageManager().get(player, "gui.channels.mode." + settings.channel().key(), new Object[0])));
        lore.add(settings.volume() <= 0 ? this.plugin.getMessageManager().get(player, "gui.speaker.muted", new Object[0]) : this.plugin.getMessageManager().get(player, "gui.pair.member.volume", String.valueOf(settings.volume())));
        lore.add(this.plugin.getMessageManager().get(player, "gui.channels.hint", new Object[0]));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildPortableItem(Player player, Block block) {
        if (!this.plugin.getPortableJukeboxManager().isEnabled()) {
            return null;
        }
        boolean paired = this.plugin.getSpeakerGroupManager().groupAt(block) != null;
        boolean room = this.plugin.getPortableJukeboxManager().hasRoom(player);
        boolean allowed = room && !paired;
        ItemStack item = allowed ? Icons.pick(player, GuiHeads.PORTABLE, Material.NOTE_BLOCK) : Icons.pick(player, GuiHeads.PORTABLE_OFF, Material.BARRIER);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.portable.name", new Object[0]));
        String lore = paired ? "gui.portable.paired" : (room ? "gui.portable.lore" : "gui.portable.no_room");
        meta.setLore(List.of(this.plugin.getMessageManager().get(player, lore, new Object[0])));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildThemeItem(Player player) {
        ItemStack item = Icons.pick(player, GuiHeads.THEME, Material.BRUSH);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.theme.name", new Object[0]));
        meta.setLore(List.of(this.plugin.getMessageManager().get(player, "gui.theme.current", this.chosenThemeName(player)), this.plugin.getMessageManager().get(player, "gui.theme.hint", new Object[0])));
        item.setItemMeta(meta);
        return item;
    }

    public String chosenThemeName(Player player) {
        if (PlayerPrefs.picksOwnTheme(player)) {
            return this.themeName(player, Icons.theme(player));
        }
        return this.plugin.getMessageManager().get(player, "gui.theme.auto", new Object[0]) + " (" + this.themeName(player, this.plugin.cdiscConfig().getGuiTheme()) + ")";
    }

    private String themeName(Player player, GuiTheme theme) {
        return this.plugin.getMessageManager().get(player, "gui.theme." + theme.key(), new Object[0]);
    }

    private void refreshThemes(Player player, Inventory inventory) {
        ItemStack filler = this.fillerPane(player);
        for (int slot = 0; slot < inventory.getSize(); ++slot) {
            inventory.setItem(slot, filler);
        }
        boolean own = PlayerPrefs.picksOwnTheme(player);
        GuiTheme current = Icons.theme(player);
        inventory.setItem(2, this.themeChoice(player, new ItemStack(Material.CLOCK), this.plugin.getMessageManager().get(player, "gui.theme.auto", new Object[0]), !own, this.plugin.getMessageManager().get(player, "gui.theme.current", this.themeName(player, this.plugin.cdiscConfig().getGuiTheme()))));
        GuiTheme[] themes = GuiTheme.values();
        for (int i = 0; i < themes.length; ++i) {
            GuiTheme theme = themes[i];
            ItemStack icon = theme == GuiTheme.LEGACY ? new ItemStack(Material.BRUSH) : HeadUtils.createHead(GuiHeads.THEME.texture(theme));
            inventory.setItem(3 + i, this.themeChoice(player, icon, this.themeName(player, theme), own && theme == current, null));
        }
        inventory.setItem(9, this.buildBackItem(player, "gui.theme.back"));
        inventory.setItem(17, this.buildExitItem(player));
    }

    private ItemStack themeChoice(Player player, ItemStack item, String name, boolean chosen, String detail) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName((chosen ? "\u00a7a\u25b6 " : "\u00a7f") + name);
        ArrayList<String> lore = new ArrayList<String>();
        if (detail != null) {
            lore.add(detail);
        }
        lore.add(this.plugin.getMessageManager().get(player, chosen ? "gui.theme.chosen" : "gui.theme.hint", new Object[0]));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack lightFor(int volume) {
        ItemStack item = new ItemStack(Material.LIGHT);
        int level = Math.max(0, Math.min(15, Math.round((float)SpeakerSettings.clampVolume(volume) * 15.0f / 100.0f)));
        ItemMeta itemMeta = item.getItemMeta();
        if (itemMeta instanceof BlockDataMeta) {
            BlockDataMeta meta = (BlockDataMeta)itemMeta;
            BlockData data = Bukkit.createBlockData((Material)Material.LIGHT);
            if (data instanceof Levelled) {
                Levelled levelled = (Levelled)data;
                levelled.setLevel(level);
                meta.setBlockData((BlockData)levelled);
                item.setItemMeta((ItemMeta)meta);
            }
        }
        return item;
    }

    private ItemStack fillerPane(Player player) {
        ItemStack item = new ItemStack(Icons.pane(player, Material.BLACK_STAINED_GLASS_PANE));
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(" ");
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack buildTrackNavItem(Player player, boolean forward) {
        ItemStack item = forward ? Icons.head(player, GuiHeads.NEXT_TRACK, "ewogICJ0aW1lc3RhbXAiIDogMTc4MzYyOTM3NTM3MywKICAicHJvZmlsZUlkIiA6ICJjMWU1NzlmZjc0NjI0OTkzYTI5NTdlNjNjZGU5NDY1NyIsCiAgInByb2ZpbGVOYW1lIiA6ICJNaW5lU2tpbl8xNiIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS85YzIzZDQzOTgyOTlhNTQzZjNjNTI2YmVlOWRmY2M1NjdmMzI2ODg4NWEzZjYzYmZlNWZjMjE3NTMzYmVhZTk0IgogICAgfQogIH0KfQ==") : Icons.head(player, GuiHeads.PREV_TRACK, "ewogICJ0aW1lc3RhbXAiIDogMTc4MzYyOTM3MDQ2MywKICAicHJvZmlsZUlkIiA6ICI4Y2UzMDAxMDIzZDY0Nzk0YWM2ODIyNzE4M2FjNzYzMCIsCiAgInByb2ZpbGVOYW1lIiA6ICJTb25pY1R1bmRlcjciLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMmU1MTFjYTkzODM4YjM0MDIyZTQwYzdhNDE5YmZiZDQxYmQ5ZmU2NGVmMDI3MzlhY2YwMDhjOWM5OTMzOTBmYSIKICAgIH0KICB9Cn0=");
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, forward ? "gui.next_track.name" : "gui.prev_track.name", new Object[0]));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildQueueButton(Player player) {
        ItemStack item = Icons.head(player, GuiHeads.QUEUE, "ewogICJ0aW1lc3RhbXAiIDogMTc4MzYyOTM1NDIxNCwKICAicHJvZmlsZUlkIiA6ICIyNDY1ODI2NWVjMjg0NTY4YTg3MDJkOTVlYzdlYTc4MyIsCiAgInByb2ZpbGVOYW1lIiA6ICJBcmdvc1oxMiIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS8zNGI5YTAyOTg1NGI0YzBjYjk2ZDAxNjMwNWQyMDQ1YzRkOWU5YzkwMzlmMjk2ODQyZDU3NTg5NmExYjg0ZWY3IgogICAgfQogIH0KfQ==");
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.queue_open.name", new Object[0]));
        meta.setLore(List.of(this.plugin.getMessageManager().get(player, "gui.queue_open.lore", new Object[0])));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildBeaconItem(Player player, Block block) {
        ItemStack item;
        ItemMeta meta;
        int tier = BeaconUtils.beaconTierBelow(block);
        int maxLevel = BeaconUtils.maxRangeLevel(tier);
        if (maxLevel < 1) {
            return null;
        }
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        int level = apm.getBeaconRangeLevel(block);
        if (level > maxLevel) {
            apm.setBeaconRangeLevel(block, maxLevel);
            level = maxLevel;
        }
        if ((meta = (item = Icons.pick(player, GuiHeads.BEACON.get(Math.max(0, Math.min(level, GuiHeads.BEACON.size() - 1))), Material.BEACON)).getItemMeta()) == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.beacon.name", new Object[0]));
        int boost = this.plugin.cdiscConfig().getBeaconRangeBoost(level);
        int range = (int)apm.effectiveDistance(block);
        ArrayList<String> lore = new ArrayList<String>();
        if (level <= 0) {
            lore.add(this.plugin.getMessageManager().get(player, "gui.beacon.lore_off", new Object[0]));
        } else {
            lore.add(this.plugin.getMessageManager().get(player, "gui.beacon.lore_level", String.valueOf(level), String.valueOf(maxLevel), "+" + boost));
        }
        lore.add(this.plugin.getMessageManager().get(player, "gui.beacon.lore_range", String.valueOf(range)));
        lore.add(this.plugin.getMessageManager().get(player, "gui.beacon.lore_hint", new Object[0]));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    public void enterChatSeekMode(Player player, Block block) {
        this.awaitingSeekChat.put(player.getUniqueId(), block);
        player.sendMessage(this.plugin.getMessageManager().get(player, "gui.seek.chat_prompt", new Object[0]));
    }

    public Block getAwaitingSeekChat(Player player) {
        return this.awaitingSeekChat.get(player.getUniqueId());
    }

    public void exitChatSeekMode(Player player) {
        this.awaitingSeekChat.remove(player.getUniqueId());
    }

    private ItemStack buildInfoItem(Player player, PlaybackManager.PlaybackInfo info) {
        ItemStack item = Icons.head(player, GuiHeads.INFO, "ewogICJ0aW1lc3RhbXAiIDogMTc4MzYxMTE1NDk1NSwKICAicHJvZmlsZUlkIiA6ICI2N2M1NzUxMzY1Mzg0MWJjYTQ1MTkwY2IyZGFiMWEwOSIsCiAgInByb2ZpbGVOYW1lIiA6ICJuaXRlc3RhbGtlcjg3IiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzc4N2M5YjYxNmY2YTBhMDVhNjQwZTQ5ZGEzNjQ0OThkNmYwMGY2ZjE2NTcyYWM1OTA5N2M5NDBiYzBiOWJjM2QiCiAgICB9CiAgfQp9");
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.info.name", new Object[0]));
        ArrayList<String> lore = new ArrayList<String>();
        lore.add(this.plugin.getMessageManager().track(player, "gui.info.lore_track", 0, info.author(), info.title()));
        lore.add(this.plugin.getMessageManager().get(player, info.paused() ? "gui.info.lore_paused" : "gui.info.lore_playing", new Object[0]));
        lore.add(this.plugin.getMessageManager().get(player, info.live() ? "gui.info.lore_live" : "gui.info.lore_seek_hint", new Object[0]));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildSeekItem(Player player, boolean forward) {
        ItemStack item = forward ? Icons.head(player, GuiHeads.SEEK_FORWARD, "ewogICJ0aW1lc3RhbXAiIDogMTc4MzYxMTE4OTk4MSwKICAicHJvZmlsZUlkIiA6ICJiODQ5ZjE2MmRkNTE0ZjllYTUwZDlhNjRlZGUwZGIxNCIsCiAgInByb2ZpbGVOYW1lIiA6ICJ4WF9Ob19JbmNvbWVfWHgiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZTQwMjU4ZGU0Zjg5NTgzODU1NjA3NTI5ZGU3MzI4Y2RkYTI0NzI4YzUyZjE5NGFiNzJmYWIzZGEyN2IxNjQ1MyIKICAgIH0KICB9Cn0=") : Icons.head(player, GuiHeads.SEEK_BACK, "ewogICJ0aW1lc3RhbXAiIDogMTc4MzYxMTE4NDc2MywKICAicHJvZmlsZUlkIiA6ICIzMjA3MWFlYjYzZjI0NmY0YTVlMGZhMWY3ODg3ZGRhNCIsCiAgInByb2ZpbGVOYW1lIiA6ICJNcl9HZW5lcyIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS8yZGEzZWQzYjZlMWE5NDE0NWIzYzdiMjEzNDFjMjBmNzI1ZGMyMTkzYmRlMDk5Zjc5NWQxMzZjOGFjMWRjZDFkIgogICAgfQogIH0KfQ==");
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, forward ? "gui.seek_forward.name" : "gui.seek_back.name", new Object[0]));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildPauseItem(Player player, PlaybackManager.PlaybackInfo info) {
        boolean stopped = info == null || info.paused();
        ItemStack item = stopped ? Icons.head(player, GuiHeads.PLAY, "ewogICJ0aW1lc3RhbXAiIDogMTc4MzYxMTE2NDc2NSwKICAicHJvZmlsZUlkIiA6ICI2OTE1MGMxMTk3M2E0MGViOGExNjZiNTY5OThmNWEzMiIsCiAgInByb2ZpbGVOYW1lIiA6ICJTdXJtYWFqYSIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS8yZWNlYjRjMWNlNmQ1MTE0Nzk0ZjBlNDYyMGQ2NzRkY2ZjM2FiNmVmZDc0MDJlNGVhZTg3OWEzZjM0NmRiMjgiCiAgICB9CiAgfQp9") : Icons.head(player, GuiHeads.PAUSE, "ewogICJ0aW1lc3RhbXAiIDogMTc4MzYxMTE2MDA0NCwKICAicHJvZmlsZUlkIiA6ICIyNDY1ODI2NWVjMjg0NTY4YTg3MDJkOTVlYzdlYTc4MyIsCiAgInByb2ZpbGVOYW1lIiA6ICJBcmdvc1oxMiIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS82OGJjNTVkYzQ5ODFiYmNkMjUzMjM3Y2QyMDg0MmJiMjRiNTVjZDkxMzkzOTcxY2JjYjZhNDI1MGVkYTg4NTkyIgogICAgfQogIH0KfQ==");
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        String nameKey = stopped ? "gui.play.name" : "gui.pause.name";
        meta.setDisplayName(this.plugin.getMessageManager().get(player, nameKey, new Object[0]));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildRepeatItem(Player player, Block block, PlaybackManager.PlaybackInfo info) {
        RepeatMode mode = info != null ? info.repeatMode() : this.plugin.getAudioPlayerManager().getRepeatMode(block);
        ItemStack item = switch (mode) {
            default -> throw new IncompatibleClassChangeError();
            case RepeatMode.OFF -> Icons.head(player, GuiHeads.REPEAT_OFF, "ewogICJ0aW1lc3RhbXAiIDogMTc4MzYxMTE3NTM3MiwKICAicHJvZmlsZUlkIiA6ICIwM2FlZmNjYWE2NzE0ZDFhOThhY2Q2N2QxNjA0NzQyZCIsCiAgInByb2ZpbGVOYW1lIiA6ICJUYXpyaXh4IiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2VhMjQ4YTFlNWE0ZTMxY2YyY2Q5YTEyMjlmNmI1YzQxOThlMmFjYjI5N2UzMTEwOGU2OWY2MzE5ZDVhYmQxNyIKICAgIH0KICB9Cn0=");
            case RepeatMode.QUEUE -> Icons.head(player, GuiHeads.REPEAT_ON, "ewogICJ0aW1lc3RhbXAiIDogMTc4MzYxMTE2OTQ1MCwKICAicHJvZmlsZUlkIiA6ICIxYTFiYWI1ZjFkMzU0NzFjYTc1OTlkZmRiOGIwYjBkNyIsCiAgInByb2ZpbGVOYW1lIiA6ICJDcmVhdG9yRWxpemFoODciLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNTFjODJhMTAyNjk2NTJkMGU2MzRhZThjODA2MTA1MDExNTcyZDAwM2MwZGE3MTMzYjk0NjdmYjZjMTZhZjc0MCIKICAgIH0KICB9Cn0=");
            case RepeatMode.TRACK -> Icons.head(player, GuiHeads.REPEAT_TRACK, "ewogICJ0aW1lc3RhbXAiIDogMTc4MzYyOTM0OTQ4NSwKICAicHJvZmlsZUlkIiA6ICI3MjU1MDA3NjQzYzQ0YTZiYjM3MjJlNzc3OTk5OTFkOSIsCiAgInByb2ZpbGVOYW1lIiA6ICJ4ZW50YW55IiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzMwYTNlYTMwZTNlZTNhY2FiY2I4MTU4ZmQ3N2YwMjI4OTVjZTU2MjdiY2M4OTliN2QyMWVmNjU1ODNiOTJkZjMiCiAgICB9CiAgfQp9");
        };
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        String nameKey = switch (mode) {
            default -> throw new IncompatibleClassChangeError();
            case RepeatMode.OFF -> "gui.repeat_off.name";
            case RepeatMode.QUEUE -> "gui.repeat_queue.name";
            case RepeatMode.TRACK -> "gui.repeat_track.name";
        };
        meta.setDisplayName(this.plugin.getMessageManager().get(player, nameKey, new Object[0]));
        if (mode != RepeatMode.OFF) {
            meta.setLore(List.of(this.plugin.getMessageManager().get(player, mode == RepeatMode.TRACK ? "gui.repeat_track.lore" : "gui.repeat_queue.lore", new Object[0])));
        }
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildExitItem(Player player) {
        ItemStack item = Icons.head(player, GuiHeads.EXIT, "ewogICJ0aW1lc3RhbXAiIDogMTc4MzYxMTE4MDE3MywKICAicHJvZmlsZUlkIiA6ICIyMDZlMWZkYjI5Yzk0NGYxOTQ5OTg4NzAwNTQxMGQ2NyIsCiAgInByb2ZpbGVOYW1lIiA6ICJoNHlsMzMiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMjkwZWIzYmFmYWFhNWNjNDAzNDNiYmM5MjFjMjBjM2VkMjc1NGNkODU2OWE3MjNhNDE5OTgxNTNhZGZkZDU1MCIKICAgIH0KICB9Cn0=");
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.exit.name", new Object[0]));
        item.setItemMeta(meta);
        return item;
    }

    public static long seekStepMs() {
        return 5000L;
    }
}

