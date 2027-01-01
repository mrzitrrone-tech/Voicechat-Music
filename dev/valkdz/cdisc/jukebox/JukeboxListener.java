/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Chunk
 *  org.bukkit.Location
 *  org.bukkit.Material
 *  org.bukkit.NamespacedKey
 *  org.bukkit.block.Block
 *  org.bukkit.block.BlockState
 *  org.bukkit.block.Jukebox
 *  org.bukkit.block.TileState
 *  org.bukkit.entity.Player
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.EventPriority
 *  org.bukkit.event.Listener
 *  org.bukkit.event.block.Action
 *  org.bukkit.event.block.BlockBreakEvent
 *  org.bukkit.event.block.BlockBurnEvent
 *  org.bukkit.event.block.BlockExplodeEvent
 *  org.bukkit.event.block.BlockPlaceEvent
 *  org.bukkit.event.entity.EntityExplodeEvent
 *  org.bukkit.event.inventory.InventoryMoveItemEvent
 *  org.bukkit.event.player.PlayerInteractEvent
 *  org.bukkit.event.world.ChunkLoadEvent
 *  org.bukkit.inventory.EquipmentSlot
 *  org.bukkit.inventory.InventoryHolder
 *  org.bukkit.inventory.ItemStack
 *  org.bukkit.inventory.meta.ItemMeta
 *  org.bukkit.persistence.PersistentDataContainer
 *  org.bukkit.persistence.PersistentDataType
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.jukebox;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.config.SneakMode;
import dev.valkdz.cdisc.disc.ItemUtils;
import dev.valkdz.cdisc.integration.worldguard.RegionGuard;
import dev.valkdz.cdisc.jukebox.AudioSession;
import dev.valkdz.cdisc.jukebox.ChestPlaylist;
import dev.valkdz.cdisc.jukebox.DiscStorage;
import dev.valkdz.cdisc.jukebox.ParrotDance;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import dev.valkdz.cdisc.jukebox.packet.WorldEventPacketInterceptor;
import dev.valkdz.cdisc.jukebox.queue.DiscQueue;
import dev.valkdz.cdisc.util.BlockNbt;
import dev.valkdz.cdisc.util.Tasks;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Jukebox;
import org.bukkit.block.TileState;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

public class JukeboxListener
implements Listener {
    private static final int EFFECT_RECORD_START = 1010;
    private static final int EFFECT_RECORD_STOP = 1011;
    private final Set<BlockKey> customDiscBlocks = ConcurrentHashMap.newKeySet();
    private final Set<BlockKey> queueControlled = ConcurrentHashMap.newKeySet();
    private static final long QUIET_MS = 1000L;
    private static final double EVENT_REACH_SQ = 4096.0;
    private static final Map<Hearing, Long> quietStarts = new ConcurrentHashMap<Hearing, Long>();
    private final Set<Hearing> released = ConcurrentHashMap.newKeySet();
    private final Main plugin;
    private final ParrotDance parrotDance;
    private WorldEventPacketInterceptor interceptor;

    public JukeboxListener(Main plugin) {
        this.plugin = plugin;
        this.parrotDance = new ParrotDance(plugin);
        plugin.getServer().getPluginManager().registerEvents((Listener)this.parrotDance, (Plugin)plugin);
        this.initPacketListener();
    }

    public void shutdown() {
        if (this.interceptor != null) {
            this.interceptor.unregister();
        }
    }

    private void initPacketListener() {
        this.interceptor = new WorldEventPacketInterceptor(this.plugin, this::onWorldEventDecoded, () -> {
            this.plugin.getLogger().severe("[CDisc] This server's Minecraft/software version is not supported by CDisc's packet hook (could not locate the player network channel via reflection). Disabling the plugin.");
            this.plugin.disablePlugin();
        });
        this.interceptor.register();
    }

    private boolean onWorldEventDecoded(Player player, WorldEventPacketInterceptor.WorldEventPacket event) {
        boolean start;
        if (event.effectId() != 1010 && event.effectId() != 1011) {
            return false;
        }
        if (this.parrotDance.passes(player, event.effectId(), event.x(), event.y(), event.z(), event.data())) {
            return false;
        }
        BlockKey key = new BlockKey(player.getWorld().getUID(), event.x(), event.y(), event.z());
        boolean bl = start = event.effectId() == 1010;
        if (start) {
            Hearing hearing = new Hearing(player.getUniqueId(), key);
            if (this.released.remove(hearing)) {
                return false;
            }
            Long quiet = quietStarts.remove(hearing);
            if (quiet != null && quiet > System.currentTimeMillis()) {
                return true;
            }
        }
        boolean isCustom = this.customDiscBlocks.contains(key) || this.queueControlled.contains(key);
        boolean held = start && ChestPlaylist.supported();
        Tasks.region((Plugin)this.plugin, new Location(player.getWorld(), (double)event.x(), (double)event.y(), (double)event.z()), () -> this.handleWorldEvent(player, event, held));
        return isCustom || held;
    }

    private void release(Player player, WorldEventPacketInterceptor.WorldEventPacket event, Jukebox jukebox) {
        if (!(jukebox.hasRecord() && jukebox.isPlaying() && player.isOnline())) {
            return;
        }
        Hearing hearing = new Hearing(player.getUniqueId(), BlockKey.of(jukebox.getBlock()));
        this.released.add(hearing);
        if (!WorldEventPacketInterceptor.send(player, 1010, event.x(), event.y(), event.z(), event.data())) {
            this.released.remove(hearing);
        }
    }

    @EventHandler(priority=EventPriority.LOWEST, ignoreCancelled=true)
    public void onForeignRegionInteract(PlayerInteractEvent e) {
        boolean allowed;
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block block = e.getClickedBlock();
        if (block == null || block.getType() != Material.JUKEBOX) {
            return;
        }
        RegionGuard guard = this.plugin.getRegionGuard();
        boolean bl = allowed = e.getHand() == EquipmentSlot.HAND ? guard.require(e.getPlayer(), block) : guard.allows(e.getPlayer(), block);
        if (!allowed) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority=EventPriority.HIGH, ignoreCancelled=true)
    public void onWatchingPlayerInteract(PlayerInteractEvent e) {
        Jukebox jukebox;
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player player = e.getPlayer();
        if (!this.plugin.getTrackProgressDisplay().isWatching(player)) {
            return;
        }
        Block block = e.getClickedBlock();
        if (block == null || block.getType() != Material.JUKEBOX) {
            return;
        }
        BlockState blockState = block.getState();
        if (!(blockState instanceof Jukebox) || !(jukebox = (Jukebox)blockState).hasRecord()) {
            return;
        }
        if (!ItemUtils.isCdiscDisc(jukebox.getRecord())) {
            return;
        }
        if (ChestPlaylist.isContainer(e.getItem())) {
            return;
        }
        e.setCancelled(true);
        this.plugin.getPlayerGuiManager().openRemembered(player, block);
    }

    @EventHandler(priority=EventPriority.HIGH, ignoreCancelled=true)
    public void onIdleQueueOpen(PlayerInteractEvent e) {
        Jukebox jukebox;
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (e.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player player = e.getPlayer();
        if (!player.isSneaking()) {
            return;
        }
        if (this.plugin.getTrackProgressDisplay().sneakMode(player) == SneakMode.OFF) {
            return;
        }
        ItemStack held = player.getInventory().getItemInMainHand();
        if (held != null && !held.getType().isAir()) {
            return;
        }
        Block block = e.getClickedBlock();
        if (block == null || block.getType() != Material.JUKEBOX) {
            return;
        }
        BlockState blockState = block.getState();
        if (blockState instanceof Jukebox && JukeboxListener.holdsForeignRecord(jukebox = (Jukebox)blockState)) {
            return;
        }
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        if (apm.hasActiveSession(block)) {
            return;
        }
        e.setCancelled(true);
        this.plugin.getQueueGuiManager().open(player, block);
    }

    @EventHandler(priority=EventPriority.LOW, ignoreCancelled=true)
    public void onVanillaDiscInsert(PlayerInteractEvent e) {
        Jukebox jukebox;
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        ItemStack hand = e.getItem();
        if (!ItemUtils.isDisc(hand) || ItemUtils.isCdiscDisc(hand)) {
            return;
        }
        Block block = e.getClickedBlock();
        if (block == null || block.getType() != Material.JUKEBOX) {
            return;
        }
        BlockState blockState = block.getState();
        if (!(blockState instanceof Jukebox) || (jukebox = (Jukebox)blockState).hasRecord()) {
            return;
        }
        if (!this.holdsQueue(block)) {
            return;
        }
        e.setCancelled(true);
        Player player = e.getPlayer();
        player.sendMessage(this.plugin.getMessageManager().get(player, "jukebox.vanilla_disc_refused", new Object[0]));
    }

    @EventHandler(priority=EventPriority.LOW, ignoreCancelled=true)
    public void onVanillaDiscMovedIn(InventoryMoveItemEvent e) {
        if (!ItemUtils.isDisc(e.getItem()) || ItemUtils.isCdiscDisc(e.getItem())) {
            return;
        }
        InventoryHolder inventoryHolder = e.getDestination().getHolder();
        if (!(inventoryHolder instanceof Jukebox)) {
            return;
        }
        Jukebox jukebox = (Jukebox)inventoryHolder;
        if (this.holdsQueue(jukebox.getBlock())) {
            e.setCancelled(true);
        }
    }

    private boolean holdsQueue(Block block) {
        DiscQueue queue = this.plugin.getAudioPlayerManager().getQueue(block);
        return queue != null && !queue.isEmpty();
    }

    private static boolean holdsForeignRecord(Jukebox jukebox) {
        return jukebox.hasRecord() && !ItemUtils.isCdiscDisc(jukebox.getRecord());
    }

    private static void dropForeignRecord(Block block, ItemStack record) {
        block.getWorld().dropItemNaturally(block.getLocation().add(0.5, ChestPlaylist.dropHeight(block), 0.5), record);
    }

    private static boolean stillHolds(Block block, ItemStack record) {
        Jukebox after;
        BlockState blockState = block.getState();
        return blockState instanceof Jukebox && record.isSimilar((after = (Jukebox)blockState).getRecord());
    }

    private void pickUpChestDisc(Block block) {
        Jukebox jukebox;
        BlockState blockState;
        if (!(ChestPlaylist.feeds(block) && (blockState = block.getState()) instanceof Jukebox && (jukebox = (Jukebox)blockState).hasRecord())) {
            return;
        }
        if (ItemUtils.isCdiscDisc(jukebox.getRecord())) {
            this.startFromRecord(block);
            return;
        }
        jukebox.stopPlaying();
        jukebox.startPlaying();
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void onJukeboxInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block block = e.getClickedBlock();
        if (block == null || block.getType() != Material.JUKEBOX) {
            return;
        }
        BlockState blockState = block.getState();
        if (!(blockState instanceof Jukebox)) {
            return;
        }
        Jukebox jukebox = (Jukebox)blockState;
        if (jukebox.hasRecord()) {
            return;
        }
        ItemStack hand = e.getItem();
        if (!ItemUtils.isCdiscDisc(hand)) {
            return;
        }
        this.customDiscBlocks.add(BlockKey.of(block));
        this.plugin.getAudioPlayerManager().prepareVersions(block, hand);
        Tasks.region((Plugin)this.plugin, block, () -> this.startFromRecord(block));
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void onDiscMovedIn(InventoryMoveItemEvent e) {
        if (!ItemUtils.isCdiscDisc(e.getItem())) {
            return;
        }
        InventoryHolder inventoryHolder = e.getDestination().getHolder();
        if (!(inventoryHolder instanceof Jukebox)) {
            return;
        }
        Jukebox jukebox = (Jukebox)inventoryHolder;
        Block block = jukebox.getBlock();
        this.customDiscBlocks.add(BlockKey.of(block));
        this.plugin.getAudioPlayerManager().prepareVersions(block, e.getItem());
        Tasks.region((Plugin)this.plugin, block, () -> {
            Jukebox after;
            BlockState patt0$temp;
            if (block.getType() == Material.JUKEBOX && (patt0$temp = block.getState()) instanceof Jukebox && ItemUtils.isCdiscDisc((after = (Jukebox)patt0$temp).getRecord())) {
                this.startFromRecord(block);
                return;
            }
            this.customDiscBlocks.remove(BlockKey.of(block));
        });
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void onDiscMovedOut(InventoryMoveItemEvent e) {
        if (!ItemUtils.isCdiscDisc(e.getItem())) {
            return;
        }
        InventoryHolder inventoryHolder = e.getSource().getHolder();
        if (!(inventoryHolder instanceof Jukebox)) {
            return;
        }
        Jukebox jukebox = (Jukebox)inventoryHolder;
        Block block = jukebox.getBlock();
        ItemStack moved = e.getItem().clone();
        Tasks.region((Plugin)this.plugin, block, () -> {
            if (block.getType() != Material.JUKEBOX) {
                return;
            }
            if (JukeboxListener.stillHolds(block, moved)) {
                return;
            }
            this.customDiscBlocks.remove(BlockKey.of(block));
            this.plugin.getAudioPlayerManager().handlePhysicalEject(block);
            this.pickUpChestDisc(block);
        });
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void onJukeboxEject(PlayerInteractEvent e) {
        Jukebox jukebox;
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (e.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (this.plugin.getTrackProgressDisplay().isWatching(e.getPlayer())) {
            return;
        }
        Block block = e.getClickedBlock();
        if (block == null || block.getType() != Material.JUKEBOX) {
            return;
        }
        BlockState blockState = block.getState();
        if (!(blockState instanceof Jukebox) || !(jukebox = (Jukebox)blockState).hasRecord()) {
            return;
        }
        if (!ItemUtils.isCdiscDisc(jukebox.getRecord())) {
            return;
        }
        ItemStack ejected = jukebox.getRecord();
        Tasks.region((Plugin)this.plugin, block, () -> {
            if (block.getType() != Material.JUKEBOX) {
                return;
            }
            if (JukeboxListener.stillHolds(block, ejected)) {
                return;
            }
            this.plugin.getAudioPlayerManager().handlePhysicalEject(block);
            this.pickUpChestDisc(block);
        });
    }

    private void startFromRecord(Block block) {
        BlockState blockState = block.getState();
        if (!(blockState instanceof Jukebox)) {
            return;
        }
        Jukebox jukebox = (Jukebox)blockState;
        if (!ItemUtils.isCdiscDisc(jukebox.getRecord())) {
            return;
        }
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        if (!apm.getSessions(block).isEmpty()) {
            return;
        }
        if (!jukebox.hasRecord()) {
            apm.stopPlaying(block, apm.getGeneration(block));
            return;
        }
        ItemStack record = jukebox.getRecord();
        ItemMeta meta = record.getItemMeta();
        if (meta == null) {
            apm.stopPlaying(block, apm.getGeneration(block));
            return;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        NamespacedKey urlKey = new NamespacedKey("cdisc", "cdisc_url");
        NamespacedKey fallbackUrlKey = new NamespacedKey("cdisc", "cdisc_fallback_url");
        NamespacedKey titleKey = new NamespacedKey("cdisc", "cdisc_title");
        NamespacedKey authorKey = new NamespacedKey("cdisc", "cdisc_author");
        NamespacedKey musicFetchKey = new NamespacedKey("cdisc", "music_fetch");
        String query = (String)pdc.get(urlKey, PersistentDataType.STRING);
        String fallbackQuery = (String)pdc.get(fallbackUrlKey, PersistentDataType.STRING);
        String discTitle = (String)pdc.get(titleKey, PersistentDataType.STRING);
        String discAuthor = (String)pdc.get(authorKey, PersistentDataType.STRING);
        String musicFetch = (String)pdc.get(musicFetchKey, PersistentDataType.STRING);
        if (query == null) {
            apm.stopPlaying(block, apm.getGeneration(block));
            return;
        }
        apm.seedQueue(block, record.clone());
        apm.startPlaying(block, query, fallbackQuery, discTitle, discAuthor, musicFetch);
    }

    private void handleWorldEvent(Player player, WorldEventPacketInterceptor.WorldEventPacket event, boolean held) {
        try {
            Location loc = new Location(player.getWorld(), (double)event.x(), (double)event.y(), (double)event.z());
            Block block = loc.getBlock();
            BlockState state = block.getState();
            if (!(state instanceof Jukebox)) {
                return;
            }
            Jukebox jukebox = (Jukebox)state;
            if (event.effectId() == 1010) {
                if (held && !ItemUtils.isCdiscDisc(jukebox.getRecord()) && this.plugin.getAudioPlayerManager().getSessions(block).isEmpty()) {
                    this.release(player, event, jukebox);
                }
                this.startFromRecord(jukebox.getBlock());
            }
            if (event.effectId() == 1011) {
                boolean finished;
                ItemMeta m2;
                BlockKey key = BlockKey.of(jukebox.getBlock());
                boolean hasRecord = jukebox.hasRecord();
                if (!hasRecord) {
                    this.customDiscBlocks.remove(key);
                    PlaybackManager apm = this.plugin.getAudioPlayerManager();
                    apm.stopPlaying(jukebox.getBlock(), apm.getGeneration(jukebox.getBlock()));
                    return;
                }
                ItemStack r2 = jukebox.getRecord();
                boolean isCustom2 = ItemUtils.isCdiscDisc(r2, m2 = r2.getItemMeta());
                if (!isCustom2) {
                    this.customDiscBlocks.remove(key);
                    return;
                }
                List<AudioSession> sessions = this.plugin.getAudioPlayerManager().getSessions(jukebox.getBlock());
                boolean bl = finished = sessions.isEmpty() || sessions.stream().allMatch(s -> s.getPlayer().getPlayingTrack() == null);
                if (finished) {
                    this.customDiscBlocks.remove(key);
                } else {
                    this.holdVanillaSong(state.getBlock());
                }
            }
        }
        catch (Exception e) {
            this.plugin.getLogger().log(Level.WARNING, "Handling a jukebox event failed", e);
        }
    }

    public void holdVanillaSong(Block block) {
        if (!BlockNbt.isReady()) {
            return;
        }
        try {
            BlockNbt.merge(block, "{ticks_since_song_started:0L}");
        }
        catch (Exception e) {
            this.plugin.getLogger().warning("[CDisc] Could not resume the jukebox spinning animation: " + String.valueOf(e) + " \u2014 playback itself is unaffected.");
        }
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void onBreak(BlockBreakEvent e) {
        if (e.getBlock().getType() == Material.JUKEBOX) {
            PlaybackManager apm = this.plugin.getAudioPlayerManager();
            apm.stopPlaying(e.getBlock(), apm.getGeneration(e.getBlock()));
            if (this.packQueueIntoDroppedJukebox(e.getBlock(), e.getPlayer())) {
                e.setDropItems(false);
            }
            this.customDiscBlocks.remove(BlockKey.of(e.getBlock()));
        }
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent e) {
        Chunk chunk = e.getChunk();
        if (!this.plugin.getAudioPlayerManager().hasDeadAnchorIn(chunk)) {
            return;
        }
        Location middle = new Location(chunk.getWorld(), (double)((chunk.getX() << 4) + 8), 0.0, (double)((chunk.getZ() << 4) + 8));
        Tasks.regionLater((Plugin)this.plugin, middle, () -> {
            if (chunk.isLoaded()) {
                this.plugin.getAudioPlayerManager().reviveAnchors(chunk);
            }
        }, 1L);
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void onBurn(BlockBurnEvent e) {
        if (e.getBlock().getType() != Material.JUKEBOX) {
            return;
        }
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        apm.stopPlaying(e.getBlock(), apm.getGeneration(e.getBlock()));
        this.packQueueIntoDroppedJukebox(e.getBlock(), null);
        this.customDiscBlocks.remove(BlockKey.of(e.getBlock()));
    }

    private boolean packQueueIntoDroppedJukebox(Block block, Player breaker) {
        List<ItemStack> discs;
        Jukebox jukebox;
        BlockState blockState;
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        DiscQueue queue = apm.getQueue(block);
        if (queue != null && !queue.isEmpty() && (blockState = block.getState()) instanceof Jukebox && (jukebox = (Jukebox)blockState).hasRecord()) {
            boolean foreign = JukeboxListener.holdsForeignRecord(jukebox);
            ItemStack record = jukebox.getRecord();
            this.clearPhysicalRecord(block);
            if (foreign) {
                JukeboxListener.dropForeignRecord(block, record);
            }
        }
        if ((discs = apm.drainQueue(block)).isEmpty()) {
            return false;
        }
        ItemStack jukebox2 = new ItemStack(Material.JUKEBOX);
        DiscStorage.store(jukebox2, discs);
        this.describeContents(jukebox2, discs.size(), breaker);
        block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), jukebox2);
        return true;
    }

    private void describeContents(ItemStack jukebox, int count, Player breaker) {
        ItemMeta meta = jukebox.getItemMeta();
        if (meta == null) {
            return;
        }
        meta.setLore(List.of(this.plugin.getMessageManager().get(breaker, "jukebox.stored_discs", count)));
        jukebox.setItemMeta(meta);
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void onPlace(BlockPlaceEvent e) {
        if (e.getBlock().getType() != Material.JUKEBOX) {
            return;
        }
        List<ItemStack> discs = DiscStorage.read(e.getItemInHand());
        if (discs.isEmpty()) {
            return;
        }
        DiscQueue queue = this.plugin.getAudioPlayerManager().getOrCreateQueue(e.getBlock());
        for (ItemStack disc : discs) {
            int free = queue.firstEmpty();
            if (free < 0) {
                e.getBlock().getWorld().dropItemNaturally(e.getBlock().getLocation().add(0.5, 1.0, 0.5), disc);
                continue;
            }
            queue.setSlot(free, disc);
        }
        this.clearStoredDiscs(e.getBlock());
    }

    private void clearStoredDiscs(Block block) {
        BlockState blockState = block.getState();
        if (!(blockState instanceof TileState)) {
            return;
        }
        TileState state = (TileState)blockState;
        if (!state.getPersistentDataContainer().has(DiscStorage.STORED_DISCS_KEY, PersistentDataType.BYTE_ARRAY)) {
            return;
        }
        state.getPersistentDataContainer().remove(DiscStorage.STORED_DISCS_KEY);
        JukeboxListener.updateQuietly((BlockState)state);
    }

    public static void updateQuietly(BlockState state) {
        Jukebox jukebox;
        if (state instanceof Jukebox && (jukebox = (Jukebox)state).hasRecord()) {
            Block block = state.getBlock();
            BlockKey key = BlockKey.of(block);
            long now = System.currentTimeMillis();
            quietStarts.values().removeIf(until -> until <= now);
            Location at = block.getLocation();
            for (Player player : block.getWorld().getPlayers()) {
                if (!(player.getLocation().distanceSquared(at) < 4096.0)) continue;
                quietStarts.put(new Hearing(player.getUniqueId(), key), now + 1000L);
            }
        }
        state.update(true, false);
    }

    public void markCustomDisc(Block block) {
        this.customDiscBlocks.add(BlockKey.of(block));
    }

    public void swapDiscVisual(Block block, ItemStack disc) {
        try {
            BlockState blockState = block.getState();
            if (!(blockState instanceof Jukebox)) {
                return;
            }
            Jukebox jukebox = (Jukebox)blockState;
            this.queueControlled.add(BlockKey.of(block));
            if (JukeboxListener.holdsForeignRecord(jukebox)) {
                JukeboxListener.dropForeignRecord(block, jukebox.getRecord());
            }
            jukebox.setRecord(disc == null ? null : disc.clone());
            jukebox.update(true, false);
            if (disc != null) {
                this.holdVanillaSong(block);
            }
        }
        catch (Exception e) {
            this.plugin.getLogger().warning("[CDisc] Failed to swap jukebox disc visual: " + e.getMessage());
        }
    }

    public void rewriteRecord(Block block, ItemStack disc) {
        try {
            BlockState blockState = block.getState();
            if (!(blockState instanceof Jukebox)) {
                return;
            }
            Jukebox jukebox = (Jukebox)blockState;
            jukebox.setRecord(disc.clone());
            jukebox.update(true, false);
            this.holdVanillaSong(block);
        }
        catch (Exception e) {
            this.plugin.getLogger().warning("[CDisc] Failed to rewrite the disc in a jukebox: " + e.getMessage());
        }
    }

    public void clearControlled(Block block) {
        BlockKey key = BlockKey.of(block);
        this.queueControlled.remove(key);
        this.customDiscBlocks.remove(key);
    }

    public void clearPhysicalRecord(Block block) {
        try {
            Jukebox jukebox;
            BlockState blockState = block.getState();
            if (blockState instanceof Jukebox && (jukebox = (Jukebox)blockState).hasRecord()) {
                jukebox.setRecord(null);
                jukebox.update(true, false);
            }
        }
        catch (Exception exception) {
            // empty catch block
        }
    }

    @EventHandler(ignoreCancelled=true)
    public void onExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(this::holdsCdisc);
    }

    @EventHandler(ignoreCancelled=true)
    public void onEntityExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(this::holdsCdisc);
    }

    private boolean holdsCdisc(Block block) {
        Jukebox jukebox;
        if (block.getType() != Material.JUKEBOX) {
            return false;
        }
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        if (apm.hasActiveSession(block) || apm.getQueue(block) != null) {
            return true;
        }
        BlockState blockState = block.getState();
        return blockState instanceof Jukebox && ItemUtils.isCdiscDisc((jukebox = (Jukebox)blockState).getRecord());
    }

    private record BlockKey(UUID world, int x, int y, int z) {
        static BlockKey of(Block block) {
            return new BlockKey(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
        }
    }

    private record Hearing(UUID player, BlockKey block) {
    }
}

