/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.Location
 *  org.bukkit.Material
 *  org.bukkit.Particle
 *  org.bukkit.Particle$DustOptions
 *  org.bukkit.World
 *  org.bukkit.block.Block
 *  org.bukkit.block.BlockState
 *  org.bukkit.block.Jukebox
 *  org.bukkit.command.CommandSender
 *  org.bukkit.configuration.ConfigurationSection
 *  org.bukkit.configuration.file.YamlConfiguration
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.event.Event
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.EventPriority
 *  org.bukkit.event.Listener
 *  org.bukkit.event.block.Action
 *  org.bukkit.event.block.BlockBreakEvent
 *  org.bukkit.event.player.PlayerInteractEvent
 *  org.bukkit.event.player.PlayerJoinEvent
 *  org.bukkit.event.player.PlayerQuitEvent
 *  org.bukkit.inventory.EquipmentSlot
 *  org.bukkit.inventory.ItemStack
 *  org.bukkit.inventory.PlayerInventory
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.feature.broadcast;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.api.event.DiscCreateEvent;
import dev.valkdz.cdisc.api.event.PlaybackStopEvent;
import dev.valkdz.cdisc.api.event.TrackStartEvent;
import dev.valkdz.cdisc.disc.ItemUtils;
import dev.valkdz.cdisc.feature.broadcast.BroadcastStation;
import dev.valkdz.cdisc.feature.broadcast.BroadcastTrack;
import dev.valkdz.cdisc.feature.broadcast.MicColor;
import dev.valkdz.cdisc.feature.broadcast.Microphone;
import dev.valkdz.cdisc.feature.broadcast.MicrophoneItems;
import dev.valkdz.cdisc.feature.broadcast.MicrophoneSink;
import dev.valkdz.cdisc.feature.speaker.SpeakerSettings;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import dev.valkdz.cdisc.jukebox.queue.DiscQueue;
import dev.valkdz.cdisc.permission.Perms;
import dev.valkdz.cdisc.util.Tasks;
import dev.valkdz.cdisc.voice.VoiceBackend;
import dev.valkdz.cdisc.voice.VoiceSession;
import dev.valkdz.cdisc.voice.plasmovoice.PlasmoMicrophoneTap;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Jukebox;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;

public final class BroadcastManager
implements Listener,
MicrophoneSink {
    private static final String FILE_NAME = "broadcasts.yml";
    private static final long SELECTION_MS = 30000L;
    private static final Particle DUST = BroadcastManager.dust();
    private final Main plugin;
    private final File file;
    private final YamlConfiguration data = new YamlConfiguration();
    private final Object saveLock = new Object();
    private final AtomicBoolean savePending = new AtomicBoolean();
    private final List<Consumer<UUID>> forgetters = new CopyOnWriteArrayList<Consumer<UUID>>();
    private final Map<Block, BroadcastStation> stations = new ConcurrentHashMap<Block, BroadcastStation>();
    private final Map<UUID, Selection> selecting = new ConcurrentHashMap<UUID, Selection>();
    private ScheduledExecutorService mixer;
    private Tasks.Handle timer;
    private volatile boolean tapInstalled;
    private long ticks;
    private long lastMixFailure;

    public BroadcastManager(Main plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), FILE_NAME);
    }

    public void start() {
        if (this.file.isFile()) {
            try {
                this.data.load(this.file);
            }
            catch (Exception e) {
                this.plugin.getLogger().warning("Couldn't read broadcasts.yml: " + e.getMessage());
            }
        }
        this.mixer = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "cdisc-broadcast-mixer");
            thread.setDaemon(true);
            return thread;
        });
        this.mixer.scheduleAtFixedRate(() -> {
            try {
                this.mix();
            }
            catch (Throwable t) {
                this.reportMixFailure(t);
            }
        }, 20L, 20L, TimeUnit.MILLISECONDS);
        this.timer = Tasks.globalTimer((Plugin)this.plugin, this::tick, 20L, 10L);
    }

    public void shutdown() {
        if (this.timer != null) {
            this.timer.cancel();
        }
        if (this.mixer != null) {
            this.mixer.shutdownNow();
        }
        for (BroadcastStation station : List.copyOf(this.stations.values())) {
            this.stations.remove(station.jukebox());
            this.persist(station);
            for (Microphone mic : station.mics()) {
                this.closeOutputs(mic);
                Player holder = mic.holder() == null ? null : Bukkit.getPlayer((UUID)mic.holder());
                if (holder == null) continue;
                this.takeLever(holder, mic.id());
            }
        }
        this.saveNow();
    }

    public boolean available() {
        return this.plugin.cdiscConfig().isBroadcastEnabled() && this.output() != null;
    }

    private VoiceBackend output() {
        return this.plugin.getVoiceBackendManager() == null ? null : this.plugin.getVoiceBackendManager().getBackend();
    }

    private PlaybackManager audio() {
        return this.plugin.getAudioPlayerManager();
    }

    private String msg(Player player, String key, Object ... args) {
        return this.plugin.getMessageManager().get(player, key, args);
    }

    public void createDisc(Player player, ItemStack item, String query) {
        if (!this.plugin.cdiscConfig().isBroadcastEnabled()) {
            player.sendMessage("\u00a7c" + this.msg(player, "broadcast.disabled", new Object[0]));
            return;
        }
        String name = BroadcastTrack.nameOf(query);
        if (name == null) {
            player.sendMessage("\u00a7c" + this.msg(player, "broadcast.bad_name", 32));
            return;
        }
        if (item.getType() == Material.GOAT_HORN) {
            player.sendMessage("\u00a7c" + this.msg(player, "broadcast.not_horn", new Object[0]));
            return;
        }
        DiscCreateEvent event = new DiscCreateEvent(player, item, "broadcast:" + name, name, player.getName(), -1L);
        Bukkit.getPluginManager().callEvent((Event)event);
        if (event.isCancelled()) {
            return;
        }
        ItemUtils.saveTrackToDisc(player, item, "broadcast:" + name, null, name, player.getName(), null, null);
        MicrophoneItems.setHost(item, player.getUniqueId());
        player.sendMessage("\u00a7a" + this.msg(player, "broadcast.disc_created", name));
    }

    public BroadcastStation station(Block jukebox) {
        return jukebox == null ? null : this.stations.get(jukebox);
    }

    public boolean canControl(Player player, BroadcastStation station) {
        return station != null && (Perms.isAdmin((CommandSender)player) || player.getUniqueId().equals(station.host()));
    }

    public boolean canControl(Player player, Block jukebox) {
        return this.canControl(player, this.station(jukebox));
    }

    public Found find(UUID micId) {
        if (micId == null) {
            return null;
        }
        for (BroadcastStation station : this.stations.values()) {
            Microphone mic = station.mic(micId);
            if (mic == null) continue;
            return new Found(station, mic);
        }
        return null;
    }

    public boolean isLive(BroadcastStation station, Microphone mic) {
        return station != null && this.stations.get(station.jukebox()) == station && station.mics().contains(mic);
    }

    @EventHandler
    public void onTrackStart(TrackStartEvent event) {
        Block jukebox = event.getJukebox();
        if (BroadcastTrack.isAddress(event.getUri())) {
            this.activate(jukebox, event.getTitle());
        } else {
            this.deactivate(jukebox);
        }
    }

    @EventHandler
    public void onPlaybackStop(PlaybackStopEvent event) {
        this.deactivate(event.getJukebox());
    }

    private void activate(Block jukebox, String title) {
        if (this.stations.containsKey(jukebox) || !this.available()) {
            return;
        }
        UUID host = this.hostOf(jukebox);
        String hostName = host == null ? "?" : Bukkit.getOfflinePlayer((UUID)host).getName();
        BroadcastStation station = new BroadcastStation(jukebox, title, host, hostName == null ? "?" : hostName);
        this.restore(station);
        this.stations.put(jukebox, station);
        this.rebuildOutputs(station, true);
    }

    private UUID hostOf(Block jukebox) {
        BlockState blockState;
        ItemStack disc;
        DiscQueue queue = this.audio().getQueue(jukebox);
        ItemStack itemStack = disc = queue == null ? null : queue.getCurrent();
        if (disc == null && (blockState = jukebox.getState()) instanceof Jukebox) {
            Jukebox state = (Jukebox)blockState;
            disc = state.getRecord();
        }
        return MicrophoneItems.hostOf(disc);
    }

    private void deactivate(Block jukebox) {
        BroadcastStation station = this.stations.remove(jukebox);
        if (station == null) {
            return;
        }
        this.persist(station);
        this.saveLater();
        for (Microphone mic : station.mics()) {
            this.closeOutputs(mic);
            this.revoke(mic, "broadcast.ended");
        }
    }

    public boolean createHandheld(Player player, BroadcastStation station) {
        if (!this.canControl(player, station) || this.stations.get(station.jukebox()) != station) {
            return false;
        }
        MicColor color = station.freeColor();
        if (station.full() || color == null) {
            player.sendMessage("\u00a7c" + this.msg(player, "broadcast.full", 6));
            return false;
        }
        Microphone mic = new Microphone(UUID.randomUUID(), color, Microphone.Mode.HANDHELD, null, null);
        station.mics().add(mic);
        Tasks.region((Plugin)this.plugin, station.jukebox(), () -> this.buildOutputs(station, mic));
        if (this.giveLever(player, station, mic)) {
            player.sendMessage("\u00a7a" + this.msg(player, "broadcast.handheld_given", mic.color().chat() + MicrophoneItems.label(this.plugin, player, mic)));
        } else {
            player.sendMessage("\u00a7c" + this.msg(player, "broadcast.inventory_full", new Object[0]));
        }
        this.changed(station);
        return true;
    }

    public void beginBlockSelection(Player player, BroadcastStation station) {
        if (!this.canControl(player, station)) {
            return;
        }
        if (station.full()) {
            player.sendMessage("\u00a7c" + this.msg(player, "broadcast.full", 6));
            return;
        }
        this.select(player, station, null);
    }

    public boolean isSelecting(Player player) {
        return this.selecting.containsKey(player.getUniqueId());
    }

    public void beginMoveToBlock(Player player, BroadcastStation station, Microphone mic) {
        if (!this.canControl(player, station) || mic.mode() != Microphone.Mode.HANDHELD) {
            return;
        }
        this.select(player, station, mic.id());
    }

    private void select(Player player, BroadcastStation station, UUID mic) {
        this.selecting.put(player.getUniqueId(), new Selection(station.jukebox(), mic, System.currentTimeMillis() + 30000L));
        player.sendMessage("\u00a7e" + this.msg(player, "broadcast.select_block", this.plugin.cdiscConfig().getBroadcastBlockRange()));
    }

    @EventHandler(priority=EventPriority.LOWEST)
    public void onSelect(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player player = event.getPlayer();
        Selection selection = this.selecting.get(player.getUniqueId());
        if (selection == null) {
            return;
        }
        if (event.getAction() == Action.RIGHT_CLICK_AIR) {
            this.selecting.remove(player.getUniqueId());
            player.sendMessage("\u00a77" + this.msg(player, "broadcast.select_cancelled", new Object[0]));
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) {
            return;
        }
        event.setCancelled(true);
        this.selecting.remove(player.getUniqueId());
        BroadcastStation station = this.stations.get(selection.jukebox());
        Block block = event.getClickedBlock();
        if (selection.mic() == null) {
            this.createBlockMic(player, station, block);
        } else {
            this.moveToBlock(player, station, station == null ? null : station.mic(selection.mic()), block);
        }
    }

    @EventHandler(priority=EventPriority.LOW, ignoreCancelled=true)
    public void onMicBlockUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Found found = this.micAt(event.getClickedBlock());
        if (found == null || !this.canControl(event.getPlayer(), found.station())) {
            return;
        }
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        this.plugin.getBroadcastGui().openBlock(event.getPlayer(), found.station(), found.mic());
    }

    private boolean blockAllowed(Player player, BroadcastStation station, Block block) {
        if (station == null || !this.canControl(player, station)) {
            player.sendMessage("\u00a7c" + this.msg(player, "broadcast.ended_short", new Object[0]));
            return false;
        }
        int range = this.plugin.cdiscConfig().getBroadcastBlockRange();
        Block jukebox = station.jukebox();
        if (block.equals((Object)jukebox) || !block.getWorld().equals((Object)jukebox.getWorld()) || BroadcastManager.center(block).distanceSquared(BroadcastManager.center(jukebox)) > (double)range * (double)range) {
            player.sendMessage("\u00a7c" + this.msg(player, "broadcast.select_too_far", range));
            return false;
        }
        if (!this.plugin.getRegionGuard().allows(player, block)) {
            player.sendMessage("\u00a7c" + this.msg(player, "broadcast.select_protected", new Object[0]));
            return false;
        }
        if (block.getType().isAir() || block.getType() == Material.JUKEBOX || this.micAt(block) != null) {
            player.sendMessage("\u00a7c" + this.msg(player, "broadcast.select_taken", new Object[0]));
            return false;
        }
        return true;
    }

    private void createBlockMic(Player player, BroadcastStation station, Block block) {
        if (!this.blockAllowed(player, station, block)) {
            return;
        }
        MicColor color = station.freeColor();
        if (station.full() || color == null) {
            player.sendMessage("\u00a7c" + this.msg(player, "broadcast.full", 6));
            return;
        }
        Microphone mic = new Microphone(UUID.randomUUID(), color, Microphone.Mode.BLOCK, block.getLocation(), block.getType());
        station.mics().add(mic);
        Tasks.region((Plugin)this.plugin, station.jukebox(), () -> this.buildOutputs(station, mic));
        player.sendMessage("\u00a7a" + this.msg(player, "broadcast.block_created", mic.color().chat() + MicrophoneItems.label(this.plugin, player, mic)));
        this.changed(station);
    }

    private void moveToBlock(Player player, BroadcastStation station, Microphone mic, Block block) {
        if (mic == null || mic.mode() != Microphone.Mode.HANDHELD) {
            player.sendMessage("\u00a7c" + this.msg(player, "broadcast.ended_short", new Object[0]));
            return;
        }
        if (!this.blockAllowed(player, station, block)) {
            return;
        }
        this.revoke(mic, null);
        mic.becomeBlock(block.getLocation(), block.getType());
        player.sendMessage("\u00a7a" + this.msg(player, "broadcast.block_created", mic.color().chat() + MicrophoneItems.label(this.plugin, player, mic)));
        this.changed(station);
    }

    public void makeHandheld(Player player, BroadcastStation station, Microphone mic) {
        if (!this.canControl(player, station) || mic.mode() != Microphone.Mode.BLOCK || !this.isLive(station, mic)) {
            return;
        }
        mic.becomeHandheld();
        this.changed(station);
        this.takeFor(player, station, mic);
    }

    private Found micAt(Block block) {
        if (block == null) {
            return null;
        }
        for (BroadcastStation station : this.stations.values()) {
            for (Microphone mic : station.mics()) {
                if (mic.mode() != Microphone.Mode.BLOCK || !BroadcastManager.sameBlock(mic.block(), block)) continue;
                return new Found(station, mic);
            }
        }
        return null;
    }

    public void removeMic(BroadcastStation station, Microphone mic) {
        if (!station.mics().remove(mic)) {
            return;
        }
        this.closeOutputs(mic);
        this.revoke(mic, "broadcast.removed_holder");
        this.changed(station);
    }

    public void setVolume(BroadcastStation station, Microphone mic, int volume) {
        mic.setVolume(volume);
        this.changed(station);
    }

    public void toggleMute(BroadcastStation station, Microphone mic) {
        mic.setMuted(!mic.muted());
        this.changed(station);
    }

    public void takeFor(Player player, BroadcastStation station, Microphone mic) {
        if (!this.canControl(player, station) || mic.mode() != Microphone.Mode.HANDHELD || mic.holder() != null) {
            return;
        }
        if (this.giveLever(player, station, mic)) {
            player.sendMessage("\u00a7a" + this.msg(player, "broadcast.handheld_given", mic.color().chat() + MicrophoneItems.label(this.plugin, player, mic)));
        } else {
            player.sendMessage("\u00a7c" + this.msg(player, "broadcast.inventory_full", new Object[0]));
        }
    }

    public void forceReturn(BroadcastStation station, Microphone mic) {
        this.returnToHost(station, mic, "broadcast.taken_away");
    }

    public void returnToJukebox(Player player, BroadcastStation station, Microphone mic) {
        if (!player.getUniqueId().equals(mic.holder()) && !this.canControl(player, station)) {
            return;
        }
        this.revoke(mic, "broadcast.returned");
    }

    public List<Player> passTargets(Player from, BroadcastStation station) {
        ArrayList<Player> out = new ArrayList<Player>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.equals((Object)from) || !from.canSee(player) || !this.inRange(player, station)) continue;
            out.add(player);
        }
        return out;
    }

    public void pass(Player from, BroadcastStation station, Microphone mic, Player to) {
        if (!from.getUniqueId().equals(mic.holder()) || !this.isLive(station, mic)) {
            return;
        }
        if (!to.isOnline() || !this.inRange(to, station)) {
            from.sendMessage("\u00a7c" + this.msg(from, "broadcast.pass_gone", new Object[0]));
            return;
        }
        Tasks.onEntity((Plugin)this.plugin, (Entity)to, () -> {
            if (!from.getUniqueId().equals(mic.holder()) || !this.isLive(station, mic)) {
                return;
            }
            if (!this.giveLever(to, station, mic)) {
                Tasks.onEntity((Plugin)this.plugin, (Entity)from, () -> from.sendMessage("\u00a7c" + this.msg(from, "broadcast.pass_full", to.getName())));
                return;
            }
            String label = mic.color().chat() + MicrophoneItems.label(this.plugin, to, mic);
            to.sendMessage("\u00a7a" + this.msg(to, "broadcast.received", label, from.getName()));
            Tasks.onEntity((Plugin)this.plugin, (Entity)from, () -> {
                this.takeLever(from, mic.id());
                from.sendMessage("\u00a7a" + this.msg(from, "broadcast.passed", mic.color().chat() + MicrophoneItems.label(this.plugin, from, mic), to.getName()));
            });
        });
    }

    private void returnToHost(BroadcastStation station, Microphone mic, String reasonKey) {
        UUID previous = mic.holder();
        this.revoke(mic, reasonKey);
        if (!this.isLive(station, mic) || station.host() == null) {
            return;
        }
        Player host = Bukkit.getPlayer((UUID)station.host());
        if (host == null || host.getUniqueId().equals(previous)) {
            return;
        }
        Tasks.onEntity((Plugin)this.plugin, (Entity)host, () -> {
            if (!this.isLive(station, mic) || mic.holder() != null || !this.inRange(host, station)) {
                return;
            }
            if (this.giveLever(host, station, mic)) {
                host.sendMessage("\u00a7a" + this.msg(host, "broadcast.came_back", mic.color().chat() + MicrophoneItems.label(this.plugin, host, mic)));
            }
        });
    }

    private void revoke(Microphone mic, String reasonKey) {
        UUID previous = mic.holder();
        mic.setHolder(null);
        if (previous == null) {
            return;
        }
        Player holder = Bukkit.getPlayer((UUID)previous);
        if (holder == null) {
            return;
        }
        Tasks.onEntity((Plugin)this.plugin, (Entity)holder, () -> {
            this.takeLever(holder, mic.id());
            if (reasonKey != null) {
                holder.sendMessage("\u00a7e" + this.msg(holder, reasonKey, mic.color().chat() + MicrophoneItems.label(this.plugin, holder, mic)));
            }
        });
    }

    private boolean giveLever(Player player, BroadcastStation station, Microphone mic) {
        ItemStack lever = MicrophoneItems.create(this.plugin, player, mic, station.name());
        if (!player.getInventory().addItem(new ItemStack[]{lever}).isEmpty()) {
            this.takeLever(player, mic.id());
            return false;
        }
        mic.setHolder(player.getUniqueId());
        return true;
    }

    public void takeLever(Player player, UUID micId) {
        PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); ++slot) {
            if (!micId.equals(MicrophoneItems.micIdOf(inventory.getItem(slot)))) continue;
            inventory.setItem(slot, null);
        }
        if (micId.equals(MicrophoneItems.micIdOf(player.getItemOnCursor()))) {
            player.setItemOnCursor(null);
        }
    }

    public void validateLevers(Player player) {
        HashSet<UUID> seen = new HashSet<UUID>();
        PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); ++slot) {
            UUID id = MicrophoneItems.micIdOf(inventory.getItem(slot));
            if (id == null || this.holds(player, id) && seen.add(id)) continue;
            inventory.setItem(slot, null);
        }
        UUID cursor = MicrophoneItems.micIdOf(player.getItemOnCursor());
        if (!(cursor == null || this.holds(player, cursor) && seen.add(cursor))) {
            player.setItemOnCursor(null);
        }
    }

    private boolean holds(Player player, UUID micId) {
        Found found = this.find(micId);
        return found != null && player.getUniqueId().equals(found.mic().holder());
    }

    public void holderGone(Player player) {
        for (BroadcastStation station : this.stations.values()) {
            for (Microphone mic : station.mics()) {
                if (!player.getUniqueId().equals(mic.holder())) continue;
                this.takeLever(player, mic.id());
                mic.setHolder(null);
                this.returnToHost(station, mic, null);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        this.selecting.remove(event.getPlayer().getUniqueId());
        this.holderGone(event.getPlayer());
        UUID id = event.getPlayer().getUniqueId();
        this.forgetters.forEach(forget -> forget.accept(id));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Tasks.entityLater((Plugin)this.plugin, (Entity)player, () -> this.validateLevers(player), 2L);
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void onJukeboxBroken(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (block.getType() != Material.JUKEBOX) {
            return;
        }
        Tasks.regionLater((Plugin)this.plugin, block.getLocation(), () -> {
            if (this.stations.containsKey(block) || block.getType() == Material.JUKEBOX) {
                return;
            }
            Object object = this.saveLock;
            synchronized (object) {
                this.data.set(BroadcastManager.path(block), null);
            }
            this.saveLater();
        }, 2L);
    }

    private boolean inRange(Player player, BroadcastStation station) {
        Location at = player.getLocation();
        Block jukebox = station.jukebox();
        if (at.getWorld() == null || !at.getWorld().equals((Object)jukebox.getWorld())) {
            return false;
        }
        int range = this.plugin.cdiscConfig().getBroadcastHandheldRange();
        return at.distanceSquared(BroadcastManager.center(jukebox)) <= (double)range * (double)range;
    }

    @Override
    public boolean wants(UUID player, int distance) {
        return !this.stations.isEmpty() && !this.micsFor(player, distance).isEmpty();
    }

    @Override
    public void feed(UUID player, byte[] pcm, int distance) {
        for (Pick pick : this.micsFor(player, distance)) {
            pick.mic().hear(player, pcm, pick.gain());
        }
    }

    @Override
    public void ended(UUID player) {
    }

    @Override
    public void onForget(Consumer<UUID> forget) {
        this.forgetters.add(forget);
    }

    private List<Pick> micsFor(UUID id, int distance) {
        Player player = Bukkit.getPlayer((UUID)id);
        if (player == null) {
            return List.of();
        }
        ArrayList<Pick> out = new ArrayList<Pick>(1);
        Location at = null;
        for (BroadcastStation station : this.stations.values()) {
            for (Microphone mic : station.mics()) {
                double away;
                Location block;
                if (mic.mode() == Microphone.Mode.HANDHELD) {
                    if (!id.equals(mic.holder())) continue;
                    out.add(new Pick(mic, 1.0));
                    continue;
                }
                if (at == null) {
                    at = player.getEyeLocation();
                }
                if ((block = mic.block()) == null || block.getWorld() == null || !block.getWorld().equals((Object)at.getWorld()) || !((away = at.distance(block.add(0.5, 0.5, 0.5))) < (double)distance)) continue;
                out.add(new Pick(mic, 1.0 - away / (double)distance));
            }
        }
        return out;
    }

    private void mix() {
        for (BroadcastStation station : this.stations.values()) {
            boolean paused = this.audio().isPaused(station.jukebox());
            for (Microphone mic : station.mics()) {
                byte[] frame = mic.mix();
                Set<UUID> talkers = mic.talkers();
                if (mic.excludedChanged(talkers)) {
                    for (Microphone.Output output : mic.outputs()) {
                        output.session().setSilencedListeners(talkers);
                    }
                }
                if (frame == null || paused || mic.muted()) continue;
                for (Microphone.Output output : mic.outputs()) {
                    output.session().sendFrame(frame);
                }
            }
        }
    }

    private void reportMixFailure(Throwable t) {
        long now = System.currentTimeMillis();
        if (now - this.lastMixFailure < 60000L) {
            return;
        }
        this.lastMixFailure = now;
        this.plugin.getLogger().log(Level.WARNING, "[CDisc] A broadcast frame could not be mixed", t);
    }

    private void tick() {
        if (!this.tapInstalled && !this.stations.isEmpty()) {
            this.tapInstalled = PlasmoMicrophoneTap.install(this.plugin, this);
        }
        ++this.ticks;
        if (!this.plugin.cdiscConfig().isBroadcastEnabled()) {
            for (BroadcastStation station : this.stations.values()) {
                Tasks.region((Plugin)this.plugin, station.jukebox(), () -> this.deactivate(station.jukebox()));
            }
            return;
        }
        if (this.ticks % 4L == 0L) {
            this.resumeMissed();
        }
        long now = System.currentTimeMillis();
        this.selecting.values().removeIf(selection -> selection.until() < now);
        for (BroadcastStation station : this.stations.values()) {
            Tasks.region((Plugin)this.plugin, station.jukebox(), () -> this.keepUp(station));
            for (Microphone mic : station.mics()) {
                UUID holderId = mic.holder();
                if (mic.mode() != Microphone.Mode.HANDHELD || holderId == null) continue;
                Player holder = Bukkit.getPlayer((UUID)holderId);
                if (holder == null) {
                    mic.setHolder(null);
                    this.returnToHost(station, mic, null);
                    continue;
                }
                Tasks.onEntity((Plugin)this.plugin, (Entity)holder, () -> {
                    if (!holderId.equals(mic.holder()) || this.inRange(holder, station)) {
                        return;
                    }
                    holder.sendMessage("\u00a7c" + this.msg(holder, "broadcast.lost_range", mic.color().chat() + MicrophoneItems.label(this.plugin, holder, mic), this.plugin.cdiscConfig().getBroadcastHandheldRange()));
                    this.returnToHost(station, mic, null);
                });
            }
        }
        if (this.ticks % 4L == 0L) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                Tasks.onEntity((Plugin)this.plugin, (Entity)player, () -> this.validateLevers(player));
            }
        }
    }

    private void resumeMissed() {
        for (Block jukebox : this.audio().activeBlocks()) {
            PlaybackManager.PlaybackInfo info;
            if (this.stations.containsKey(jukebox) || (info = this.audio().getPlaybackInfo(jukebox)) == null || !BroadcastTrack.isAddress(info.uri())) continue;
            Tasks.region((Plugin)this.plugin, jukebox, () -> this.activate(jukebox, info.title()));
        }
    }

    private void keepUp(BroadcastStation station) {
        if (this.stations.get(station.jukebox()) != station) {
            return;
        }
        if (!this.audio().hasActiveSession(station.jukebox())) {
            this.deactivate(station.jukebox());
            return;
        }
        this.rebuildOutputs(station, false);
        for (Microphone mic : station.mics()) {
            Location at;
            World world;
            for (Microphone.Output output : mic.outputs()) {
                SpeakerSettings now = SpeakerSettings.of(output.at());
                if (now.equals(output.applied().getAndSet(now))) continue;
                output.session().applySpeakerSettings(now);
            }
            if (mic.mode() != Microphone.Mode.BLOCK || (world = (at = mic.block()).getWorld()) == null || !world.isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)) continue;
            if (at.getBlock().getType() != mic.blockType()) {
                this.removeMic(station, mic);
                this.notifyHost(station, "broadcast.block_broken", mic);
                continue;
            }
            if (this.ticks % 2L != 0L || DUST == null) continue;
            world.spawnParticle(DUST, at.clone().add(0.5, 1.2, 0.5), 4, 0.15, 0.1, 0.15, 0.0, (Object)new Particle.DustOptions(mic.color().color(), 1.2f));
        }
    }

    private void notifyHost(BroadcastStation station, String key, Microphone mic) {
        Player host;
        Player player = host = station.host() == null ? null : Bukkit.getPlayer((UUID)station.host());
        if (host == null) {
            return;
        }
        Tasks.onEntity((Plugin)this.plugin, (Entity)host, () -> host.sendMessage("\u00a7c" + this.msg(host, key, mic.color().chat() + MicrophoneItems.label(this.plugin, host, mic))));
    }

    private void rebuildOutputs(BroadcastStation station, boolean force) {
        List<PlaybackManager.AudibleAnchor> anchors = this.audio().audibleAnchors(station.jukebox());
        List<UUID> ids = anchors.stream().map(anchor -> anchor.entity().getUniqueId()).toList();
        if (!force && ids.equals(station.anchorIds())) {
            return;
        }
        station.setAnchorIds(ids);
        for (Microphone mic : station.mics()) {
            this.buildOutputs(station, mic, anchors);
        }
    }

    private void buildOutputs(BroadcastStation station, Microphone mic) {
        this.buildOutputs(station, mic, this.audio().audibleAnchors(station.jukebox()));
    }

    private void buildOutputs(BroadcastStation station, Microphone mic, List<PlaybackManager.AudibleAnchor> anchors) {
        VoiceBackend backend = this.output();
        ArrayList<Microphone.Output> fresh = new ArrayList<Microphone.Output>();
        if (backend != null && this.isLive(station, mic)) {
            float distance = this.audio().effectiveDistance(station.jukebox());
            for (PlaybackManager.AudibleAnchor anchor : anchors) {
                VoiceSession session = backend.createSyncedEntitySession(anchor.entity(), distance);
                if (session == null) continue;
                SpeakerSettings settings = SpeakerSettings.of(anchor.block());
                session.applySpeakerSettings(settings);
                fresh.add(new Microphone.Output(session, anchor.block(), new AtomicReference<SpeakerSettings>(settings)));
            }
        }
        for (Microphone.Output old : mic.replaceOutputs(fresh)) {
            old.session().close();
        }
    }

    private void closeOutputs(Microphone mic) {
        for (Microphone.Output old : mic.replaceOutputs(List.of())) {
            old.session().close();
        }
    }

    private void changed(BroadcastStation station) {
        this.persist(station);
        this.saveLater();
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private void persist(BroadcastStation station) {
        ArrayList list = new ArrayList();
        for (Microphone mic : station.mics()) {
            LinkedHashMap<String, Object> entry = new LinkedHashMap<String, Object>();
            entry.put("id", mic.id().toString());
            entry.put("color", mic.color().name());
            entry.put("mode", mic.mode().name());
            entry.put("volume", mic.volume());
            entry.put("muted", mic.muted());
            entry.put("host", station.host() == null ? "" : station.host().toString());
            if (mic.mode() == Microphone.Mode.BLOCK) {
                Location at = mic.block();
                entry.put("world", at.getWorld() == null ? "" : at.getWorld().getUID().toString());
                entry.put("x", at.getBlockX());
                entry.put("y", at.getBlockY());
                entry.put("z", at.getBlockZ());
                entry.put("type", mic.blockType().name());
            }
            list.add(entry);
        }
        String host = station.host() == null ? "" : station.host().toString();
        Object object = this.saveLock;
        synchronized (object) {
            for (Map kept : this.data.getMapList(BroadcastManager.path(station.jukebox()))) {
                Object owner = kept.get("host");
                if (owner == null || host.equals(String.valueOf(owner))) continue;
                LinkedHashMap copy = new LinkedHashMap();
                kept.forEach((key, value) -> copy.put(String.valueOf(key), value));
                list.add(copy);
            }
            this.data.set(BroadcastManager.path(station.jukebox()), list.isEmpty() ? null : list);
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private void restore(BroadcastStation station) {
        List list;
        Iterator iterator = this.saveLock;
        synchronized (iterator) {
            list = this.data.getMapList(BroadcastManager.path(station.jukebox()));
        }
        for (Map entry : list) {
            try {
                String host;
                Object owner = entry.get("host");
                String string = host = station.host() == null ? "" : station.host().toString();
                if (owner != null && !host.equals(String.valueOf(owner))) continue;
                UUID id = UUID.fromString(String.valueOf(entry.get("id")));
                MicColor color = MicColor.valueOf(String.valueOf(entry.get("color")));
                Microphone.Mode mode = Microphone.Mode.valueOf(String.valueOf(entry.get("mode")));
                Location at = null;
                Material type = null;
                if (mode == Microphone.Mode.BLOCK) {
                    World world = Bukkit.getWorld((UUID)UUID.fromString(String.valueOf(entry.get("world"))));
                    if (world == null) continue;
                    at = new Location(world, (double)BroadcastManager.number(entry.get("x")), (double)BroadcastManager.number(entry.get("y")), (double)BroadcastManager.number(entry.get("z")));
                    type = Material.valueOf((String)String.valueOf(entry.get("type")));
                }
                if (station.full() || station.mics().stream().anyMatch(mic -> mic.color() == color)) continue;
                Microphone mic2 = new Microphone(id, color, mode, at, type);
                mic2.setVolume(BroadcastManager.number(entry.get("volume")));
                mic2.setMuted(Boolean.TRUE.equals(entry.get("muted")));
                station.mics().add(mic2);
            }
            catch (RuntimeException runtimeException) {}
        }
    }

    private static int number(Object value) {
        int n;
        if (value instanceof Number) {
            Number number = (Number)value;
            n = number.intValue();
        } else {
            n = Integer.parseInt(String.valueOf(value));
        }
        return n;
    }

    private static String path(Block block) {
        return "jukeboxes." + String.valueOf(block.getWorld().getUID()) + "_" + block.getX() + "_" + block.getY() + "_" + block.getZ();
    }

    private void saveLater() {
        if (!this.plugin.isEnabled()) {
            this.saveNow();
            return;
        }
        if (this.savePending.compareAndSet(false, true)) {
            Tasks.asyncLater((Plugin)this.plugin, () -> {
                this.savePending.set(false);
                this.saveNow();
            }, 20L);
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private void saveNow() {
        Object object = this.saveLock;
        synchronized (object) {
            try {
                ConfigurationSection root = this.data.getConfigurationSection("jukeboxes");
                if (root != null && root.getKeys(false).isEmpty()) {
                    this.data.set("jukeboxes", null);
                }
                this.data.save(this.file);
            }
            catch (IOException e) {
                this.plugin.getLogger().warning("Couldn't write broadcasts.yml: " + e.getMessage());
            }
        }
    }

    private static Location center(Block block) {
        return block.getLocation().add(0.5, 0.5, 0.5);
    }

    private static boolean sameBlock(Location at, Block block) {
        return at != null && at.getWorld() != null && at.getWorld().equals((Object)block.getWorld()) && at.getBlockX() == block.getX() && at.getBlockY() == block.getY() && at.getBlockZ() == block.getZ();
    }

    private static Particle dust() {
        for (String name : new String[]{"DUST", "REDSTONE"}) {
            try {
                return Particle.valueOf((String)name);
            }
            catch (IllegalArgumentException illegalArgumentException) {
            }
        }
        return null;
    }

    public record Found(BroadcastStation station, Microphone mic) {
    }

    private record Selection(Block jukebox, UUID mic, long until) {
    }

    private record Pick(Microphone mic, double gain) {
    }
}

