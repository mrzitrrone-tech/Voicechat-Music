/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.Chunk
 *  org.bukkit.Location
 *  org.bukkit.Material
 *  org.bukkit.NamespacedKey
 *  org.bukkit.World
 *  org.bukkit.block.Block
 *  org.bukkit.block.BlockState
 *  org.bukkit.block.Jukebox
 *  org.bukkit.command.CommandSender
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.event.Event
 *  org.bukkit.inventory.ItemStack
 *  org.bukkit.persistence.PersistentDataContainer
 *  org.bukkit.persistence.PersistentDataType
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.jukebox;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.api.NowPlaying;
import dev.valkdz.cdisc.api.event.DiscCreateEvent;
import dev.valkdz.cdisc.api.event.PlaybackStopEvent;
import dev.valkdz.cdisc.api.event.TrackStartEvent;
import dev.valkdz.cdisc.audio.player.AudioEventAdapter;
import dev.valkdz.cdisc.audio.player.AudioLoadResultHandler;
import dev.valkdz.cdisc.audio.player.AudioPlayer;
import dev.valkdz.cdisc.audio.player.AudioPlaylist;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.AudioTrackEndReason;
import dev.valkdz.cdisc.audio.player.AudioTrackInfo;
import dev.valkdz.cdisc.audio.player.LoadException;
import dev.valkdz.cdisc.audio.source.TrackLoader;
import dev.valkdz.cdisc.audio.source.youtube.CustomYoutubeApiResolver;
import dev.valkdz.cdisc.audio.source.youtube.SabrResolver;
import dev.valkdz.cdisc.config.Config;
import dev.valkdz.cdisc.config.PlayerPrefs;
import dev.valkdz.cdisc.disc.ItemUtils;
import dev.valkdz.cdisc.disc.LoadDiagnosis;
import dev.valkdz.cdisc.disc.SearchQuery;
import dev.valkdz.cdisc.disc.SearchResults;
import dev.valkdz.cdisc.feature.broadcast.BroadcastTrack;
import dev.valkdz.cdisc.feature.horn.GoatHorns;
import dev.valkdz.cdisc.feature.karaoke.BeatMatch;
import dev.valkdz.cdisc.feature.karaoke.TrackVersions;
import dev.valkdz.cdisc.feature.library.TrackLibrary;
import dev.valkdz.cdisc.feature.local.LocalMusicLibrary;
import dev.valkdz.cdisc.feature.local.LocalTrackSettings;
import dev.valkdz.cdisc.feature.lyrics.SyncedLyrics;
import dev.valkdz.cdisc.feature.portable.PortableJukeboxManager;
import dev.valkdz.cdisc.feature.speaker.SpeakerGroup;
import dev.valkdz.cdisc.feature.speaker.SpeakerSettings;
import dev.valkdz.cdisc.integration.metrics.CDiscMetrics;
import dev.valkdz.cdisc.jukebox.AudioSession;
import dev.valkdz.cdisc.jukebox.ChestPlaylist;
import dev.valkdz.cdisc.jukebox.JukeboxListener;
import dev.valkdz.cdisc.jukebox.NowPlayingBroadcaster;
import dev.valkdz.cdisc.jukebox.queue.DiscQueue;
import dev.valkdz.cdisc.jukebox.queue.PlayedPolicy;
import dev.valkdz.cdisc.jukebox.queue.QueueStore;
import dev.valkdz.cdisc.jukebox.queue.RepeatMode;
import dev.valkdz.cdisc.permission.Perms;
import dev.valkdz.cdisc.util.Tasks;
import dev.valkdz.cdisc.util.TimeUtils;
import dev.valkdz.cdisc.voice.VoiceBackend;
import dev.valkdz.cdisc.voice.VoiceSession;
import dev.valkdz.cdisc.voice.anchor.AnchorManager;
import dev.valkdz.cdisc.voice.anchor.SoundAnchor;
import java.io.File;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongUnaryOperator;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Jukebox;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

public class PlaybackManager {
    private final Main plugin;
    private final TrackLoader trackLoader;
    private final NowPlayingBroadcaster broadcaster;
    private final Map<Block, List<AudioSession>> sessions = new ConcurrentHashMap<Block, List<AudioSession>>();
    private final Map<Block, Integer> generation = new ConcurrentHashMap<Block, Integer>();
    private final AtomicInteger generations = new AtomicInteger();
    private final Map<Block, Integer> failedInRow = new ConcurrentHashMap<Block, Integer>();
    private final Map<Block, SoundAnchor> anchors = new ConcurrentHashMap<Block, SoundAnchor>();
    private final Map<Block, BlockRef> blockRefs = new ConcurrentHashMap<Block, BlockRef>();
    private final AnchorManager anchorManager;
    private final Map<Block, RepeatMode> repeatModes = new ConcurrentHashMap<Block, RepeatMode>();
    private final Map<Block, DiscQueue> queues = new ConcurrentHashMap<Block, DiscQueue>();
    private final Map<Block, Integer> savedRevisions = new ConcurrentHashMap<Block, Integer>();
    private final QueueStore queueStore;
    private Tasks.Handle queueSaveTask;
    private Tasks.Handle chestHoldTask;
    private final Set<Block> shuffled = ConcurrentHashMap.newKeySet();
    private final Map<Block, Integer> beaconRangeLevel = new ConcurrentHashMap<Block, Integer>();
    private final NamespacedKey beaconKey;
    private VoiceBackend voiceBackend;
    private float distance;
    private Consumer<Block> onSessionEnded;
    private static final long CROSSFADE_PRELOAD_MS = 10000L;
    private final Map<Block, Map<Block, SpeakerOutput>> speakerOutputs = new ConcurrentHashMap<Block, Map<Block, SpeakerOutput>>();
    private static final ItemStack TO_LIBRARY = new ItemStack(Material.PAPER);
    private final AtomicLong lastOperatorWarning = new AtomicLong();
    private static final long OPERATOR_WARNING_GAP_MS = 600000L;

    public PlaybackManager(Main plugin) {
        this.plugin = plugin;
        this.trackLoader = new TrackLoader(plugin);
        this.broadcaster = new NowPlayingBroadcaster(plugin);
        this.anchorManager = new AnchorManager(plugin);
        this.queueStore = new QueueStore(plugin);
        this.beaconKey = new NamespacedKey((Plugin)plugin, "beacon_range");
    }

    public void startQueuePersistence() {
        this.queueStore.load();
        this.queueSaveTask = Tasks.globalTimer((Plugin)this.plugin, () -> this.saveQueues(true), 100L, 40L);
        if (ChestPlaylist.supported()) {
            this.chestHoldTask = Tasks.globalTimer((Plugin)this.plugin, this::holdChestPlaylists, 100L, 100L);
        }
    }

    private void holdChestPlaylists() {
        JukeboxListener listener = this.plugin.getJukeboxListener();
        if (listener == null) {
            return;
        }
        for (Block block : this.activeBlocks()) {
            Tasks.region((Plugin)this.plugin, block, () -> {
                if (this.hasActiveSession(block) && ChestPlaylist.feeds(block)) {
                    listener.holdVanillaSong(block);
                }
            });
        }
    }

    private void handOverToChest(Block block, boolean failed) {
        int slot;
        BlockState blockState;
        if (!ChestPlaylist.feeds(block) || !((blockState = block.getState()) instanceof Jukebox)) {
            return;
        }
        Jukebox jukebox = (Jukebox)blockState;
        ItemStack record = jukebox.getRecord();
        if (!ItemUtils.isCdiscDisc(record)) {
            return;
        }
        DiscQueue queue = this.queues.get(block);
        int n = slot = queue == null ? -1 : PlaybackManager.slotHolding(queue, record);
        if (slot >= 0) {
            queue.setSlot(slot, null);
            if (queue.getCurrentIndex() == slot) {
                queue.setCurrentIndex(-1);
            }
            this.dropQueueIfEmpty(block, queue);
            this.refreshQueueGuis(block);
        }
        if (failed) {
            jukebox.eject();
        }
    }

    private static int slotHolding(DiscQueue queue, ItemStack record) {
        int current = queue.getCurrentIndex();
        if (current >= 0 && record.isSimilar(queue.getSlot(current))) {
            return current;
        }
        for (int i = 41; i >= 0; --i) {
            if (!record.isSimilar(queue.getSlot(i))) continue;
            return i;
        }
        return -1;
    }

    private void dropQueueIfEmpty(Block block, DiscQueue queue) {
        if (!queue.isEmpty()) {
            return;
        }
        this.queues.remove(block);
        this.queueStore.forget(block);
        this.queueStore.clearBlock(block);
        this.savedRevisions.remove(block);
    }

    public void saveQueues(boolean async) {
        this.evictSpentQueues();
        boolean migrated = this.queueStore.migratePending();
        if (!migrated && !this.queuesChanged()) {
            return;
        }
        this.queueStore.save(this.queues, async);
        this.savedRevisions.clear();
        for (Map.Entry<Block, DiscQueue> entry : this.queues.entrySet()) {
            this.savedRevisions.put(entry.getKey(), entry.getValue().getRevision());
        }
    }

    private boolean queuesChanged() {
        if (this.savedRevisions.size() != this.queues.size()) {
            return true;
        }
        for (Map.Entry<Block, DiscQueue> entry : this.queues.entrySet()) {
            Integer saved = this.savedRevisions.get(entry.getKey());
            if (saved != null && saved.intValue() == entry.getValue().getRevision()) continue;
            return true;
        }
        return false;
    }

    private void evictSpentQueues() {
        this.queues.entrySet().removeIf(entry -> {
            DiscQueue queue = (DiscQueue)entry.getValue();
            if (!queue.isEmpty() || queue.getCurrentIndex() >= 0) {
                return false;
            }
            if (queue.getPolicy() != PlayedPolicy.NOTHING) {
                return false;
            }
            if (!queue.isCrossfade()) {
                return false;
            }
            Block block = (Block)entry.getKey();
            if (this.hasActiveSession(block)) {
                return false;
            }
            if (this.plugin.getJukeboxViewers() != null && this.plugin.getJukeboxViewers().isClaimed(block)) {
                return false;
            }
            if (this.plugin.getQueueGuiManager() != null && this.plugin.getQueueGuiManager().hasViewer(block)) {
                return false;
            }
            if (!this.queueStore.clearBlock(block)) {
                return false;
            }
            this.savedRevisions.remove(block);
            return true;
        });
    }

    private static Block here(BlockRef ref, Block fallback) {
        return ref == null ? fallback : ref.get();
    }

    public AnchorManager getAnchorManager() {
        return this.anchorManager;
    }

    private Location audibleOrigin(Block block) {
        SoundAnchor anchor = this.anchors.get(block);
        if (anchor != null && anchor.isAlive()) {
            return anchor.entity().getLocation();
        }
        return block.getLocation().add(0.5, 0.5, 0.5);
    }

    public SoundAnchor getAnchor(Block block) {
        return this.anchors.get(block);
    }

    private void removeAnchor(Block block) {
        SoundAnchor anchor = this.anchors.remove(block);
        if (anchor != null) {
            anchor.remove();
        }
    }

    private void attachSpeakers(Block main, AudioSession session) {
        SpeakerGroup group = this.plugin.getSpeakerGroupManager().groupAt(main);
        if (group == null || !group.isMain(main.getLocation())) {
            return;
        }
        Map attached = this.speakerOutputs.computeIfAbsent(main, k -> new ConcurrentHashMap());
        for (Location location : group.speakers()) {
            World world = location.getWorld();
            if (world == null) continue;
            Tasks.inRegion((Plugin)this.plugin, location, () -> this.attachSpeaker(main, session, group, location, attached));
        }
    }

    private void attachSpeaker(Block main, AudioSession session, SpeakerGroup group, Location location, Map<Block, SpeakerOutput> attached) {
        World world = location.getWorld();
        if (!world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) {
            return;
        }
        Block speaker = location.getBlock();
        if (speaker.getType() != Material.JUKEBOX) {
            this.plugin.getSpeakerGroupManager().removeSpeaker(group, speaker);
            return;
        }
        SoundAnchor anchor = this.anchorManager.createFor(speaker);
        VoiceSession output = this.voiceBackend.createSyncedEntitySession(anchor.entity(), this.effectiveDistance(main));
        if (output == null) {
            anchor.remove();
            return;
        }
        session.addSpeakerOutput(output);
        attached.put(speaker, new SpeakerOutput(anchor, output));
    }

    private void detachSpeakers(Block main) {
        Map<Block, SpeakerOutput> attached = this.speakerOutputs.remove(main);
        if (attached == null) {
            return;
        }
        attached.values().forEach(output -> output.anchor().remove());
    }

    public void attachSpeakerLive(Block main, Block speaker) {
        List<AudioSession> list = this.sessions.get(main);
        if (list == null || list.isEmpty() || this.voiceBackend == null) {
            return;
        }
        if (!Tasks.owns(speaker.getLocation())) {
            Tasks.region((Plugin)this.plugin, speaker, () -> this.attachSpeakerLive(main, speaker));
            return;
        }
        if (speaker.getType() != Material.JUKEBOX) {
            return;
        }
        Map attached = this.speakerOutputs.computeIfAbsent(main, k -> new ConcurrentHashMap());
        if (attached.containsKey(speaker)) {
            return;
        }
        SoundAnchor anchor = this.anchorManager.createFor(speaker);
        VoiceSession output = this.voiceBackend.createSyncedEntitySession(anchor.entity(), this.effectiveDistance(main));
        if (output == null) {
            anchor.remove();
            return;
        }
        AudioSession session = list.get(0);
        session.addSpeakerOutput(output);
        session.getVoiceSession().setSynced(true);
        attached.put(speaker, new SpeakerOutput(anchor, output));
        this.applySpeakerSettings(main);
    }

    public void applySpeakerSettings(Block main) {
        List<AudioSession> list = this.sessions.get(main);
        if (list == null || list.isEmpty()) {
            return;
        }
        SpeakerSettings mainSettings = SpeakerSettings.of(main);
        for (AudioSession session : list) {
            session.getVoiceSession().applySpeakerSettings(mainSettings);
        }
        this.applyCarrierVolume(main, mainSettings);
        Map<Block, SpeakerOutput> attached = this.speakerOutputs.get(main);
        if (attached == null) {
            return;
        }
        for (Map.Entry<Block, SpeakerOutput> entry : attached.entrySet()) {
            entry.getValue().session().applySpeakerSettings(SpeakerSettings.of(entry.getKey()));
        }
    }

    public void applyCarrierVolume(Block main, SpeakerSettings settings) {
        if (this.plugin.getPortableJukeboxManager() == null) {
            return;
        }
        List<AudioSession> list = this.sessions.get(main);
        if (list == null || list.isEmpty()) {
            return;
        }
        PortableJukeboxManager.Carry carry = this.plugin.getPortableJukeboxManager().carryOfBlock(main);
        if (carry == null) {
            return;
        }
        Player carrier = Bukkit.getPlayer((UUID)carry.carrier());
        if (carrier == null) {
            return;
        }
        int volume = PlayerPrefs.effectiveLocalVolume(carrier, settings.volume());
        for (AudioSession session : list) {
            session.getVoiceSession().setDirectVolume(volume);
        }
    }

    public void applyCarrierVolume(Block main) {
        this.applyCarrierVolume(main, SpeakerSettings.of(main));
    }

    public void applySpeakerSettings(Block main, Block speaker) {
        if (main.equals((Object)speaker)) {
            List<AudioSession> list = this.sessions.get(main);
            if (list == null) {
                return;
            }
            SpeakerSettings settings = SpeakerSettings.of(main);
            for (AudioSession session : list) {
                session.getVoiceSession().applySpeakerSettings(settings);
            }
            return;
        }
        Map<Block, SpeakerOutput> attached = this.speakerOutputs.get(main);
        if (attached == null) {
            return;
        }
        SpeakerOutput output = attached.get(speaker);
        if (output != null) {
            output.session().applySpeakerSettings(SpeakerSettings.of(speaker));
        }
    }

    public void detachSpeakerLive(Block main, Block speaker) {
        Map<Block, SpeakerOutput> attached = this.speakerOutputs.get(main);
        if (attached == null) {
            return;
        }
        SpeakerOutput output = attached.remove(speaker);
        if (output == null) {
            return;
        }
        List<AudioSession> list = this.sessions.get(main);
        if (list != null && !list.isEmpty()) {
            AudioSession session = list.get(0);
            session.removeSpeakerOutput(output.session());
        }
        output.anchor().remove();
        if (attached.isEmpty()) {
            this.speakerOutputs.remove(main);
        }
    }

    public void setVoiceBackend(VoiceBackend backend, float distance) {
        this.voiceBackend = backend;
        this.distance = distance;
    }

    public VoiceSession createFollowingSession(Entity anchor, float distance) {
        return this.voiceBackend == null ? null : this.voiceBackend.createEntitySession(anchor, distance);
    }

    public boolean hasVoiceBackend() {
        return this.voiceBackend != null;
    }

    public TrackLoader getTrackLoader() {
        return this.trackLoader;
    }

    public void addToLibrary(Player player, String query) {
        this.createDisc(player, TO_LIBRARY, query);
    }

    public void addPickedToLibrary(Player player, AudioTrack track, String address) {
        this.writePickedTrack(player, TO_LIBRARY, track, address, null);
    }

    private static SearchResults.Kind kindFor(ItemStack item) {
        return item == TO_LIBRARY ? SearchResults.Kind.LIBRARY : SearchResults.Kind.DISC;
    }

    public void createDisc(Player player, ItemStack item, String query) {
        SearchQuery parsed = SearchQuery.parse(query);
        if (LocalMusicLibrary.isLocalQuery(parsed.text())) {
            this.createLocalDisc(player, item, parsed);
            return;
        }
        String resolved = this.trackLoader.resolveQuery(parsed.text());
        if (resolved == null) {
            player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, "lavaplayer.track.invalid_query", new Object[0]));
            return;
        }
        if (TrackLoader.isSearch(resolved)) {
            int ceiling = this.plugin.cdiscConfig().getSearchMaxResults(TrackLoader.sourceIdOf(parsed.text()));
            int wanted = parsed.requestedResults() == 0 ? this.plugin.cdiscConfig().getSearchDefaultResults() : parsed.requestedResults();
            this.search(player, item, parsed.text(), resolved, Math.min(wanted, ceiling), parsed.version());
            return;
        }
        this.loadForDisc(player, item, parsed.text(), resolved, parsed.version());
    }

    private void createLocalDisc(Player player, ItemStack item, SearchQuery parsed) {
        LocalMusicLibrary library = this.plugin.getLocalMusic();
        if (!library.isEnabled()) {
            player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, "local.disabled", new Object[0]));
            return;
        }
        String name = LocalMusicLibrary.stripPrefix(parsed.text());
        String exact = library.find(name);
        if (exact != null) {
            if (!library.mayUse((CommandSender)player, exact)) {
                player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, "local.no_permission", new Object[0]));
                return;
            }
            this.writeLocalDisc(player, item, exact, parsed.version());
            return;
        }
        int ceiling = this.plugin.cdiscConfig().getSearchMaxResults("local");
        int wanted = parsed.requestedResults() == 0 ? this.plugin.cdiscConfig().getSearchDefaultResults() : parsed.requestedResults();
        List<String> hits = library.search(name, Math.min(wanted, ceiling), entry -> library.mayUse((CommandSender)player, (String)entry));
        if (hits.isEmpty()) {
            String key = library.index().isEmpty() ? "local.empty" : "local.not_found";
            player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, key, new Object[0]));
            return;
        }
        if (hits.size() == 1) {
            this.writeLocalDisc(player, item, hits.get(0), parsed.version());
            return;
        }
        this.showLocalResults(player, item, parsed.text(), hits, parsed.version());
    }

    private void writeLocalDisc(Player player, ItemStack item, String relative, String version) {
        File file = this.plugin.getLocalMusic().fileFor(relative);
        if (file == null) {
            player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, "local.not_found", new Object[0]));
            return;
        }
        this.loadForDisc(player, item, "local:" + relative, file.getAbsolutePath(), version);
    }

    private void showLocalResults(Player player, ItemStack item, String query, List<String> relatives, String version) {
        LocalMusicLibrary library = this.plugin.getLocalMusic();
        final AudioTrack[] loaded = new AudioTrack[relatives.size()];
        final AtomicInteger remaining = new AtomicInteger(relatives.size());
        final Runnable finish = () -> {
            ArrayList<SearchResults.Entry> entries = new ArrayList<SearchResults.Entry>();
            for (int i = 0; i < loaded.length; ++i) {
                if (loaded[i] == null) continue;
                String relative = (String)relatives.get(i);
                entries.add(new SearchResults.Entry(loaded[i], library.titleFor(relative, loaded[i].getInfo().title), "local:" + relative));
            }
            Tasks.entity((Plugin)this.plugin, (Entity)player, () -> {
                if (entries.isEmpty()) {
                    player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, "lavaplayer.track.notfound", new Object[0]));
                } else {
                    this.plugin.getSearchResults().show((CommandSender)player, query, entries, PlaybackManager.kindFor(item), version);
                }
            });
        };
        for (int i = 0; i < relatives.size(); ++i) {
            final int slot = i;
            File file = this.plugin.getLocalMusic().fileFor(relatives.get(i));
            if (file == null) {
                if (remaining.decrementAndGet() != 0) continue;
                finish.run();
                continue;
            }
            this.trackLoader.loadItem(file.getAbsolutePath(), new AudioLoadResultHandler(){
                final /* synthetic */ PlaybackManager this$0;
                {
                    this.this$0 = this$0;
                }

                @Override
                public void trackLoaded(AudioTrack track) {
                    loaded[slot] = track;
                    this.done();
                }

                @Override
                public void playlistLoaded(AudioPlaylist playlist) {
                    if (!playlist.getTracks().isEmpty()) {
                        loaded[slot] = playlist.getTracks().get(0);
                    }
                    this.done();
                }

                @Override
                public void noMatches() {
                    this.done();
                }

                @Override
                public void loadFailed(LoadException e) {
                    this.done();
                }

                private void done() {
                    if (remaining.decrementAndGet() == 0) {
                        finish.run();
                    }
                }
            });
        }
    }

    private void loadForDisc(final Player player, final ItemStack item, final String query, final String resolved, final String version) {
        this.trackLoader.loadForDisc(resolved, new AudioLoadResultHandler(){
            final /* synthetic */ PlaybackManager this$0;
            {
                this.this$0 = this$0;
            }

            @Override
            public void trackLoaded(AudioTrack track) {
                this.this$0.writeToDisc(player, item, track, query, resolved, version);
            }

            @Override
            public void playlistLoaded(AudioPlaylist playlist) {
                if (playlist.getTracks().isEmpty()) {
                    return;
                }
                AudioTrack first = playlist.getSelectedTrack() != null ? playlist.getSelectedTrack() : playlist.getTracks().get(0);
                String address = this.this$0.addressOf(first, query);
                this.this$0.writeToDisc(player, item, first, address, address, version);
                int rest = playlist.getTracks().size() - 1;
                if (rest > 0) {
                    Tasks.entity((Plugin)this.this$0.plugin, (Entity)player, () -> player.sendMessage("\u00a7e" + this.this$0.plugin.getMessageManager().get(player, "playlist.truncated", String.valueOf(rest))));
                }
            }

            @Override
            public void noMatches() {
                String hint = LoadDiagnosis.explain(this.this$0.plugin, player, query);
                Tasks.entity((Plugin)this.this$0.plugin, (Entity)player, () -> {
                    player.sendMessage("\u00a7c" + this.this$0.plugin.getMessageManager().get(player, "lavaplayer.track.notfound", new Object[0]));
                    if (hint != null) {
                        player.sendMessage("\u00a77" + hint);
                    }
                });
            }

            @Override
            public void loadFailed(LoadException e) {
                Tasks.entity((Plugin)this.this$0.plugin, (Entity)player, () -> player.sendMessage("\u00a7c" + this.this$0.plugin.getMessageManager().get(player, "lavaplayer.track.error", String.valueOf(e.getMessage()))));
            }
        });
    }

    private void warnOperators(AudioTrack track) {
        long last;
        if (!this.trackLoader.isYoutubeIdentifier(track.getInfo().uri)) {
            return;
        }
        Config config = this.plugin.cdiscConfig();
        if (config.getYoutubeCustomApi()) {
            return;
        }
        if (!config.getPOtoken().isEmpty() && !config.getVisitorData().isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - (last = this.lastOperatorWarning.get()) < 600000L) {
            return;
        }
        if (!this.lastOperatorWarning.compareAndSet(last, now)) {
            return;
        }
        String url = config.getYoutubeSetupGuideUrl();
        Tasks.global((Plugin)this.plugin, () -> {
            for (Player op : Bukkit.getOnlinePlayers()) {
                if (!Perms.isAdmin((CommandSender)op)) continue;
                Tasks.onEntity((Plugin)this.plugin, (Entity)op, () -> {
                    op.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(op, "diagnose.youtube_operator", new Object[0]));
                    op.sendMessage("\u00a77" + this.plugin.getMessageManager().get(op, url.isEmpty() ? "diagnose.youtube_operator_where" : "diagnose.youtube_operator_link", url));
                });
            }
        });
    }

    private void search(final Player player, final ItemStack item, final String query, final String resolved, final int limit, final String version) {
        final CompletableFuture<List<CustomYoutubeApiResolver.Hit>> alsoAsked = this.trackLoader.searchBackend(TrackLoader.searchTextOf(resolved), limit);
        this.trackLoader.loadItem(resolved, new AudioLoadResultHandler(){
            final /* synthetic */ PlaybackManager this$0;
            {
                this.this$0 = this$0;
            }

            @Override
            public void trackLoaded(AudioTrack track) {
                this.this$0.writeToDisc(player, item, track, this.this$0.addressOf(track, query), resolved, version);
            }

            @Override
            public void playlistLoaded(AudioPlaylist playlist) {
                this.this$0.offerBoth(player, item, query, limit, playlist.getTracks(), alsoAsked, version, this);
            }

            @Override
            public void noMatches() {
                this.this$0.offerBoth(player, item, query, limit, List.of(), alsoAsked, version, this);
            }

            @Override
            public void loadFailed(LoadException e) {
                Tasks.entity((Plugin)this.this$0.plugin, (Entity)player, () -> player.sendMessage("\u00a7c" + this.this$0.plugin.getMessageManager().get(player, "lavaplayer.track.error", String.valueOf(e.getMessage()))));
            }
        });
    }

    private void offerBoth(Player player, ItemStack item, String query, int limit, List<AudioTrack> local, CompletableFuture<List<CustomYoutubeApiResolver.Hit>> alsoAsked, String version, AudioLoadResultHandler handler) {
        Offer offer = this.offerable(player, item, local, limit);
        ArrayList<SearchResults.Entry> shown = new ArrayList<SearchResults.Entry>(offer.tracks().stream().map(found -> new SearchResults.Entry((AudioTrack)found, found.getInfo().title, this.addressOf((AudioTrack)found, query))).toList());
        HashSet<String> already = new HashSet<String>();
        for (AudioTrack found2 : local) {
            already.add(found2.getInfo().identifier);
        }
        for (CustomYoutubeApiResolver.Hit hit : alsoAsked.join()) {
            if (shown.size() >= limit) break;
            if (!already.add(hit.videoId()) || this.plugin.getPermissions().trackRejection(player, false, hit.lengthMs()) != null) continue;
            this.trackLoader.routeThroughBackend(hit.videoId());
            shown.add(SearchResults.Entry.remote(hit.title(), "https://www.youtube.com/watch?v=" + hit.videoId(), hit.author(), hit.lengthMs()));
        }
        if (shown.isEmpty()) {
            if (offer.refusal() != null) {
                this.refuse(player, offer.refusal());
                return;
            }
            String hint = LoadDiagnosis.explain(this.plugin, player, query);
            Tasks.entity((Plugin)this.plugin, (Entity)player, () -> {
                player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, "lavaplayer.track.notfound", new Object[0]));
                if (hint != null) {
                    player.sendMessage("\u00a77" + hint);
                }
            });
            return;
        }
        if (shown.size() == 1 && ((SearchResults.Entry)shown.get(0)).track() != null) {
            handler.trackLoaded(((SearchResults.Entry)shown.get(0)).track());
            return;
        }
        Tasks.entity((Plugin)this.plugin, (Entity)player, () -> this.plugin.getSearchResults().show((CommandSender)player, query, shown, PlaybackManager.kindFor(item), version));
    }

    private Offer offerable(Player player, ItemStack item, List<AudioTrack> results, int limit) {
        ArrayList<AudioTrack> allowed = new ArrayList<AudioTrack>();
        String refusal = null;
        boolean horn = GoatHorns.isHorn(item);
        for (AudioTrack found : results) {
            String why;
            String string = why = !horn && TrackLoader.isPreviewOnly(found) ? "lavaplayer.track.preview_only" : this.plugin.getPermissions().trackRejection(player, found.getInfo().isStream, found.getInfo().length);
            if (why == null) {
                allowed.add(found);
                if (allowed.size() < limit) continue;
                break;
            }
            if (refusal != null) continue;
            refusal = why;
        }
        return new Offer(allowed, refusal);
    }

    private void refuse(Player player, String refusal) {
        String key = refusal == null ? "lavaplayer.track.notfound" : (refusal.equals("perms.track_too_long") ? "perms.search_all_too_long" : refusal);
        String limit = TimeUtils.format((long)this.plugin.getPermissions().maxTrackSeconds() * 1000L);
        Tasks.entity((Plugin)this.plugin, (Entity)player, () -> player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, key, limit)));
    }

    public void writePickedTrack(Player player, ItemStack item, AudioTrack track, String address, String version) {
        if (track == null) {
            this.loadForDisc(player, item, address, address, version);
            return;
        }
        this.writeToDisc(player, item, track, address, address, version);
    }

    private String addressOf(AudioTrack track, String query) {
        String local = this.plugin.getLocalMusic().addressOf(track);
        if (local != null) {
            return local;
        }
        String uri = track.getInfo().uri;
        return uri == null || uri.isBlank() ? query : uri;
    }

    private static boolean usable(String tag) {
        return tag != null && !tag.isBlank() && !tag.equals("Unknown title") && !tag.equals("Unknown artist");
    }

    private void writeToDisc(Player player, ItemStack item, AudioTrack track, String query, String resolved, String version) {
        String title;
        String author;
        String rejection;
        String refusal;
        if (GoatHorns.isHorn(item) && (refusal = GoatHorns.refusal(this.plugin, player, track.getInfo())) != null) {
            Tasks.entity((Plugin)this.plugin, (Entity)player, () -> player.sendMessage("\u00a7c" + refusal));
            return;
        }
        if (!GoatHorns.isHorn(item) && TrackLoader.isPreviewOnly(track)) {
            Tasks.entity((Plugin)this.plugin, (Entity)player, () -> player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, "lavaplayer.track.preview_only", new Object[0])));
            return;
        }
        String string = rejection = LocalMusicLibrary.isLocalQuery(query) || GoatHorns.isHorn(item) ? null : this.plugin.getPermissions().trackRejection(player, track.getInfo().isStream, track.getInfo().length);
        if (rejection != null) {
            int maxSeconds = this.plugin.getPermissions().maxTrackSeconds();
            Tasks.entity((Plugin)this.plugin, (Entity)player, () -> player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, rejection, TimeUtils.format((long)maxSeconds * 1000L))));
            return;
        }
        String twitchChannel = this.trackLoader.twitchChannelOf(query);
        String localFile = LocalMusicLibrary.stripPrefix(query);
        String discordFile = this.trackLoader.discordTitleOf(query);
        if (twitchChannel != null) {
            author = "Twitch";
        } else if (discordFile != null) {
            author = PlaybackManager.usable(track.getInfo().author) ? track.getInfo().author : "Discord";
        } else {
            String string2 = author = track.getInfo().author != null ? track.getInfo().author : "Unknown";
        }
        if (twitchChannel != null) {
            title = twitchChannel;
        } else if (localFile != null) {
            title = this.plugin.getLocalMusic().titleFor(localFile, track.getInfo().title);
        } else if (discordFile != null) {
            title = PlaybackManager.usable(track.getInfo().title) ? track.getInfo().title : discordFile;
        } else {
            String string3 = title = track.getInfo().title != null ? track.getInfo().title : "No name";
        }
        if (localFile != null) {
            LocalTrackSettings.Shown shown = this.plugin.getLocalMusic().shown(query, title, author);
            title = shown.title();
            author = shown.author();
        }
        String authorN = Normalizer.normalize(author, Normalizer.Form.NFC);
        String titleN = Normalizer.normalize(title, Normalizer.Form.NFC);
        this.storeLater(player, item, track, query, null, titleN, authorN, null, resolved, version);
    }

    private void storeLater(Player player, ItemStack item, AudioTrack track, String query, String fallback, String title, String author, String fetch, String resolved, String version) {
        String videoId = SabrResolver.videoIdOf(resolved);
        if (videoId == null) {
            videoId = SabrResolver.videoIdOf(track.getInfo().identifier);
        }
        boolean substituted = this.trackLoader.wasSubstituted(resolved, track);
        String notice = this.trackLoader.reuploaded(resolved) ? "age_substituted" : "region_substituted";
        this.trackLoader.hintLater(videoId, track).whenComplete((hint, ex) -> Tasks.entity((Plugin)this.plugin, (Entity)player, () -> {
            if (substituted) {
                player.sendMessage("\u00a7e" + this.plugin.getMessageManager().get(player, "lavaplayer.track." + notice, new Object[0]));
            }
            this.stored(player, item, track, query, fallback, title, author, fetch, (ItemUtils.Hint)hint, version);
        }));
    }

    private void stored(Player player, ItemStack captured, AudioTrack track, String query, String fallback, String title, String author, String fetch, ItemUtils.Hint hint, String version) {
        if (captured == TO_LIBRARY) {
            boolean live = track.getInfo().isStream;
            long length = hint != null && hint.lengthMs() > 0L ? hint.lengthMs() : track.getInfo().length;
            TrackLibrary.Track entry = new TrackLibrary.Track(query, fallback, title, author, fetch, live || length == Long.MAX_VALUE ? 0L : Math.max(0L, length), live, System.currentTimeMillis(), null);
            this.plugin.getLibraryGuiManager().announce(player, this.plugin.getTrackLibrary().add(player.getUniqueId(), entry), entry);
            return;
        }
        ItemStack item = this.writable(player, captured);
        if (item == null) {
            String hold = this.plugin.cdiscConfig().isGoatHornEnabled() ? "horn.hold" : "cdisc.hold_disc";
            player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, hold, new Object[0]));
            return;
        }
        DiscCreateEvent event = new DiscCreateEvent(player, item, fallback != null ? fallback : query, title, author, track.getInfo().length);
        Bukkit.getPluginManager().callEvent((Event)event);
        if (event.isCancelled()) {
            return;
        }
        ItemUtils.saveTrackToDisc(player, item, query, fallback, title, author, fetch, hint, GoatHorns.isHorn(item) ? null : version);
        long length = track.getInfo().length;
        if (!GoatHorns.isHorn(item)) {
            player.sendMessage("\u00a7a" + this.plugin.getMessageManager().track(player, "lavaplayer.track.loaded", 1, title, author, TimeUtils.format(length)));
            return;
        }
        long clip = GoatHorns.record(this.plugin, player, item, length);
        if (this.plugin.getHornPlayer() != null) {
            this.plugin.getHornPlayer().prefetch(item);
        }
        player.sendMessage("\u00a7a" + this.plugin.getMessageManager().track(player, "horn.recorded", 1, title, author, TimeUtils.format(clip)));
        if (GoatHorns.trimmed(length, clip)) {
            player.sendMessage("\u00a7e" + this.plugin.getMessageManager().get(player, "horn.trimmed", TimeUtils.format(length), TimeUtils.format(clip)));
        }
    }

    private ItemStack writable(Player player, ItemStack captured) {
        if (captured != null && !captured.getType().isAir() && captured.getAmount() > 0) {
            return captured;
        }
        ItemStack disc = ItemUtils.getDiscInHand(player);
        return disc != null ? disc : GoatHorns.inHand(this.plugin, player);
    }

    public void startPlaying(Block block, String query) {
        this.startPlaying(block, query, null, null, null, null);
    }

    public void startPlaying(Block block, String query, String fallbackQuery, String discTitle, String discAuthor) {
        this.startPlaying(block, query, fallbackQuery, discTitle, discAuthor, null);
    }

    public void startPlaying(Block block, String query, String fallbackQuery, String discTitle, String discAuthor, String musicFetch) {
        this.startPlaying(block, query, fallbackQuery, discTitle, discAuthor, musicFetch, 0L);
    }

    public void startPlaying(Block block, String query, final String fallbackQuery, String storedTitle, String storedAuthor, String musicFetch, final long startAtMs) {
        VoiceSession voiceSession;
        LocalTrackSettings.Shown shown = this.plugin.getLocalMusic().shown(query, storedTitle, storedAuthor);
        final String discTitle = shown.title();
        final String discAuthor = shown.author();
        if (!Tasks.owns(block.getLocation())) {
            Tasks.region((Plugin)this.plugin, block, () -> this.startPlaying(block, query, fallbackQuery, discTitle, discAuthor, musicFetch, startAtMs));
            return;
        }
        final String resolved = this.trackLoader.resolveQuery(query);
        if (resolved == null || this.voiceBackend == null) {
            return;
        }
        JukeboxListener listener = this.plugin.getJukeboxListener();
        if (listener != null) {
            listener.markCustomDisc(block);
        }
        if (this.hasActiveSession(block)) {
            this.stopPlaying(block, this.getGeneration(block));
        }
        final AudioPlayer player = this.trackLoader.createPlayer();
        SoundAnchor anchor = this.anchorManager.createFor(block);
        boolean synced = this.plugin.getSpeakerGroupManager().isMain(block);
        VoiceSession voiceSession2 = voiceSession = synced ? this.voiceBackend.createSyncedEntitySession(anchor.entity(), this.effectiveDistance(block)) : this.voiceBackend.createEntitySession(anchor.entity(), this.effectiveDistance(block));
        if (voiceSession == null) {
            anchor.remove();
            return;
        }
        this.anchors.put(block, anchor);
        final int gen = this.generations.incrementAndGet();
        final AudioSession session = new AudioSession(player, voiceSession, discTitle, discAuthor);
        this.sessions.put(block, Collections.singletonList(session));
        this.generation.put(block, gen);
        this.attachSpeakers(block, session);
        this.applySpeakerSettings(block);
        final BlockRef ref = new BlockRef(block);
        this.blockRefs.put(block, ref);
        long fadeMs = this.crossfadeMs();
        if (fadeMs > 0L) {
            session.watchEnd(fadeMs + 10000L, () -> Tasks.region((Plugin)this.plugin, ref.get(), () -> this.prepareCrossfade(ref.get(), gen, session, fadeMs)));
        }
        AudioLoadResultHandler handler = new AudioLoadResultHandler(){
            final /* synthetic */ PlaybackManager this$0;
            {
                this.this$0 = this$0;
            }

            @Override
            public void trackLoaded(AudioTrack track) {
                if (this.this$0.generation.getOrDefault(ref.get(), 0) != gen) {
                    return;
                }
                if (TrackLoader.isPreviewOnly(track)) {
                    this.this$0.previewOnly(track);
                    this.this$0.fallBack(ref, gen, fallbackQuery, discTitle, discAuthor);
                    return;
                }
                if (startAtMs > 0L && track.isSeekable() && startAtMs < track.getDuration()) {
                    track.setPosition(startAtMs);
                }
                player.playTrack(track);
                player.setVolume(this.this$0.volumeFor(track));
                CDiscMetrics.recordTrackPlayed(track.getSourceManager() != null ? track.getSourceManager().getSourceName() : null);
                player.addListener(this.this$0.trackEvents(ref, gen, session, resolved));
                this.this$0.broadcaster.broadcast(ref.get(), this.this$0.audibleOrigin(ref.get()), track, discTitle, discAuthor, (int)this.this$0.effectiveDistance(ref.get()), this.this$0::hasActiveSession);
                this.this$0.announce(ref.get(), track, discTitle, discAuthor, TrackStartEvent.Cause.DISC);
            }

            @Override
            public void playlistLoaded(AudioPlaylist p) {
                if (!p.getTracks().isEmpty()) {
                    this.trackLoaded(p.getTracks().get(0));
                }
            }

            @Override
            public void noMatches() {
                this.this$0.fallBack(ref, gen, fallbackQuery, discTitle, discAuthor);
            }

            @Override
            public void loadFailed(LoadException e) {
                this.this$0.plugin.getLogger().log(Level.WARNING, "Loading a disc's track failed, trying its fallback", e);
                this.this$0.fallBack(ref, gen, fallbackQuery, discTitle, discAuthor);
            }
        };
        this.prepareVersions(block, resolved, discTitle, discAuthor);
        this.trackLoader.load(resolved, musicFetch, discTitle, discAuthor, handler);
    }

    public void prepareVersions(Block block, ItemStack disc) {
        ItemUtils.DiscData data = ItemUtils.readDiscData(disc);
        if (data == null || data.query() == null) {
            return;
        }
        LocalTrackSettings.Shown shown = this.plugin.getLocalMusic().shown(data.query(), data.title(), data.author());
        TrackVersions versions = this.plugin.getTrackVersions();
        if (versions != null) {
            versions.prepare(block, this.trackLoader.resolveQuery(data.query()), shown.title(), shown.author(), data.version());
        }
    }

    private void prepareVersions(Block block, String resolved, String title, String author) {
        TrackVersions versions = this.plugin.getTrackVersions();
        if (versions != null) {
            versions.prepare(block, resolved, title, author, this.wantedVersion(block, resolved));
        }
    }

    private String wantedVersion(Block block, String resolved) {
        ItemUtils.DiscData data;
        DiscQueue queue = this.queues.get(block);
        ItemUtils.DiscData discData = data = queue == null ? null : ItemUtils.readDiscData(queue.getCurrent());
        if (data == null || data.version() == null) {
            return null;
        }
        return Objects.equals(this.trackLoader.resolveQuery(data.query()), resolved) ? data.version() : null;
    }

    public void forgetWantedVersion(Block block) {
        ItemStack record;
        Jukebox jukebox;
        BlockState blockState;
        ItemStack current;
        DiscQueue queue = this.queues.get(block);
        ItemStack itemStack = current = queue == null ? null : queue.getCurrent();
        if (current != null && ItemUtils.dropVersion(current)) {
            queue.setSlot(queue.getCurrentIndex(), current);
        }
        if ((blockState = block.getState()) instanceof Jukebox && (jukebox = (Jukebox)blockState).hasRecord() && ItemUtils.dropVersion(record = jukebox.getRecord())) {
            this.plugin.getJukeboxListener().rewriteRecord(block, record);
        }
    }

    public void tellListeners(Block block, Function<Player, String> message) {
        Location origin = this.audibleOrigin(block);
        double reach = this.effectiveDistance(block);
        for (Player listener : Bukkit.getOnlinePlayers()) {
            if (!PlayerPrefs.showsTrackMessages(listener) || !listener.getWorld().equals((Object)origin.getWorld()) || listener.getLocation().distanceSquared(origin) > reach * reach) continue;
            Tasks.onEntity((Plugin)this.plugin, (Entity)listener, () -> listener.sendMessage((String)message.apply(listener)));
        }
    }

    private AudioEventAdapter trackEvents(final BlockRef ref, final int gen, final AudioSession session, final String resolved) {
        return new AudioEventAdapter(this){
            final /* synthetic */ PlaybackManager this$0;
            {
                this.this$0 = this$0;
            }

            @Override
            public void onTrackEnd(AudioPlayer p, AudioTrack t, AudioTrackEndReason r) {
                if (this.this$0.generation.getOrDefault(ref.get(), 0) != gen) {
                    return;
                }
                if (session.getPlayer() != p) {
                    return;
                }
                if (t.getInfo().isStream && (r == AudioTrackEndReason.FINISHED || r == AudioTrackEndReason.LOAD_FAILED) && session.allowStreamReconnect()) {
                    p.playTrack(t.makeClone());
                    return;
                }
                if (r == AudioTrackEndReason.LOAD_FAILED && this.this$0.trackLoader.hasNextSource(t, resolved)) {
                    Bukkit.getLogger().warning("[CDisc] " + String.valueOf(t.getUserData()) + " could not play this track; trying the next source...");
                    this.this$0.trackLoader.nextSourceAsync(t, resolved, replacement -> {
                        if (this.this$0.generation.getOrDefault(ref.get(), 0) != gen) {
                            return;
                        }
                        if (replacement == null) {
                            Bukkit.getLogger().severe("[CDisc] Nothing else could serve it either.");
                            Tasks.region((Plugin)this.this$0.plugin, ref.get(), () -> this.this$0.advanceOrStop(ref.get(), gen));
                            return;
                        }
                        p.playTrack((AudioTrack)replacement);
                    });
                    return;
                }
                if (r != AudioTrackEndReason.FINISHED) {
                    return;
                }
                if (this.this$0.getRepeatMode(ref.get()) == RepeatMode.TRACK) {
                    AudioTrack again = t.makeClone();
                    p.playTrack(again);
                    this.this$0.announce(ref.get(), again, session.getDiscTitle(), session.getDiscAuthor(), TrackStartEvent.Cause.REPEAT);
                    return;
                }
                Tasks.region((Plugin)this.this$0.plugin, ref.get(), () -> this.this$0.advanceOrStop(ref.get(), gen));
            }

            @Override
            public void onTrackException(AudioPlayer p, AudioTrack t, LoadException e) {
                boolean willRetry = this.this$0.trackLoader.hasNextSource(t, resolved);
                String reason = e.getMessage() == null ? "" : e.getMessage().split("\n", 2)[0];
                Bukkit.getLogger().warning("[CDisc] Playback failed for \"" + t.getInfo().title + "\" (" + t.getInfo().uri + ", via " + t.getSourceManager().getSourceName() + "): " + reason);
                if (!willRetry) {
                    Throwable cause = e.getCause() != null ? e.getCause() : e;
                    this.this$0.plugin.getLogger().log(Level.WARNING, "Playing \"" + t.getInfo().title + "\" failed", cause);
                    this.this$0.warnOperators(t);
                }
            }

            @Override
            public void onTrackStuck(AudioPlayer p, AudioTrack t, long thresholdMs) {
                if (t instanceof BroadcastTrack) {
                    return;
                }
                Bukkit.getLogger().warning("[CDisc] Track stalled (no frames for over " + thresholdMs + "ms): \"" + t.getInfo().title + "\" (" + t.getInfo().uri + ", via " + t.getSourceManager().getSourceName() + ")");
            }
        };
    }

    public int crossfadeSeconds() {
        return (int)(this.crossfadeMs() / 1000L);
    }

    private long crossfadeMs() {
        return (long)this.plugin.cdiscConfig().getCrossfadeSeconds() * 1000L;
    }

    private void prepareCrossfade(final Block block, final int gen, final AudioSession session, final long fadeMs) {
        int nextIndex;
        if (this.generation.getOrDefault(block, 0) != gen || !this.getSessions(block).contains(session)) {
            return;
        }
        final RepeatMode mode = this.getRepeatMode(block);
        final DiscQueue queue = this.queues.get(block);
        if (mode == RepeatMode.TRACK || queue == null || !queue.isCrossfade()) {
            return;
        }
        int current = queue.getCurrentIndex();
        final boolean shuffle = this.isShuffle(block);
        int n = nextIndex = shuffle ? this.randomOther(queue, current) : queue.nextFilledAfter(current);
        if (nextIndex < 0 && mode == RepeatMode.QUEUE) {
            nextIndex = queue.firstFilled();
        }
        if (nextIndex < 0 || nextIndex == current) {
            return;
        }
        final int next = nextIndex;
        final ItemStack disc = queue.getSlot(next);
        ItemUtils.DiscData data = ItemUtils.readDiscData(disc);
        this.trackLoader.remember(data);
        if (data == null) {
            return;
        }
        TrackVersions versions = this.plugin.getTrackVersions();
        if (data.version() != null && versions != null && versions.isEnabled()) {
            return;
        }
        final String resolved = this.trackLoader.resolveQuery(data.query());
        if (resolved == null) {
            return;
        }
        LocalTrackSettings.Shown shown = this.plugin.getLocalMusic().shown(data.query(), data.title(), data.author());
        final String title = shown.title() != null ? Normalizer.normalize(shown.title(), Normalizer.Form.NFC) : null;
        final String author = shown.author() != null ? Normalizer.normalize(shown.author(), Normalizer.Form.NFC) : null;
        final int revision = queue.getRevision();
        final BlockRef ref = this.blockRefs.get(block);
        final AudioPlayer incoming = this.trackLoader.createPlayer();
        incoming.setPaused(true);
        this.trackLoader.load(resolved, data.fetch(), title, author, new AudioLoadResultHandler(){
            final /* synthetic */ PlaybackManager this$0;
            {
                this.this$0 = this$0;
            }

            @Override
            public void trackLoaded(AudioTrack track) {
                Block here = PlaybackManager.here(ref, block);
                if (this.this$0.generation.getOrDefault(here, 0) != gen || !this.this$0.getSessions(here).contains(session) || TrackLoader.isPreviewOnly(track)) {
                    incoming.destroy();
                    return;
                }
                incoming.playTrack(track);
                incoming.setVolume(this.this$0.volumeFor(track));
                incoming.addListener(this.this$0.trackEvents(ref, gen, session, resolved));
                session.stage(incoming, fadeMs, title, author, () -> queue.getRevision() == revision && this.this$0.getRepeatMode(PlaybackManager.here(ref, block)) == mode && this.this$0.isShuffle(PlaybackManager.here(ref, block)) == shuffle, () -> Tasks.region((Plugin)this.this$0.plugin, PlaybackManager.here(ref, block), () -> this.this$0.crossfaded(PlaybackManager.here(ref, block), gen, queue, next, disc, track, title, author)));
            }

            @Override
            public void playlistLoaded(AudioPlaylist p) {
                if (p.getTracks().isEmpty()) {
                    incoming.destroy();
                } else {
                    this.trackLoaded(p.getTracks().get(0));
                }
            }

            @Override
            public void noMatches() {
                incoming.destroy();
            }

            @Override
            public void loadFailed(LoadException e) {
                incoming.destroy();
            }
        });
    }

    private void crossfaded(Block block, int gen, DiscQueue queue, int next, ItemStack disc, AudioTrack track, String title, String author) {
        if (this.generation.getOrDefault(block, 0) != gen) {
            return;
        }
        int current = queue.getCurrentIndex();
        if (current >= 0 && current != next && queue.getSlot(current) != null) {
            switch (queue.getPolicy()) {
                case EJECT: {
                    ItemStack finished = queue.getSlot(current);
                    queue.setSlot(current, null);
                    this.dropDisc(block, finished);
                    break;
                }
                case MOVE_TO_END: {
                    queue.moveToEnd(current);
                    break;
                }
            }
        }
        queue.setCurrentIndex(next);
        this.plugin.getJukeboxListener().swapDiscVisual(block, disc);
        this.broadcaster.broadcast(block, this.audibleOrigin(block), track, title, author, (int)this.effectiveDistance(block), this::hasActiveSession);
        this.refreshQueueGuis(block);
        this.fireTrackStart(block, track, title, author, TrackStartEvent.Cause.CROSSFADE);
    }

    private void announce(Block block, AudioTrack track, String title, String author, TrackStartEvent.Cause cause) {
        if (block == null) {
            return;
        }
        Tasks.region((Plugin)this.plugin, block, () -> this.fireTrackStart(block, track, title, author, cause));
    }

    private void fireTrackStart(Block block, AudioTrack track, String title, String author, TrackStartEvent.Cause cause) {
        if (!this.hasActiveSession(block)) {
            return;
        }
        String shownTitle = title != null ? title : track.getInfo().title;
        String shownAuthor = author != null ? author : track.getInfo().author;
        String source = track.getSourceManager() != null ? track.getSourceManager().getSourceName() : null;
        Bukkit.getPluginManager().callEvent((Event)new TrackStartEvent(block, shownTitle, shownAuthor, track.getInfo().uri, track.getInfo().isStream ? -1L : track.getDuration(), track.getInfo().isStream, source, cause));
    }

    private void previewOnly(AudioTrack track) {
        this.plugin.getLogger().warning("SoundCloud now serves only a 30-second preview of \"" + track.getInfo().title + "\" (" + track.getInfo().uri + "), so it is skipped");
    }

    private void fallBack(BlockRef ref, int gen, String fallbackQuery, String discTitle, String discAuthor) {
        Tasks.region((Plugin)this.plugin, ref.get(), () -> {
            if (this.generation.getOrDefault(ref.get(), 0) != gen) {
                return;
            }
            this.stopPlaying(ref.get(), gen);
            if (fallbackQuery != null) {
                this.startPlaying(ref.get(), fallbackQuery, null, discTitle, discAuthor, null);
            }
        });
    }

    public void setOnSessionEnded(Consumer<Block> callback) {
        this.onSessionEnded = callback;
    }

    public void stopPlaying(Block block, int gen) {
        if (this.generation.getOrDefault(block, 0) != gen) {
            return;
        }
        if (!Tasks.owns(block.getLocation())) {
            Tasks.region((Plugin)this.plugin, block, () -> this.stopPlaying(block, gen));
            return;
        }
        List<AudioSession> list = this.sessions.remove(block);
        if (list != null) {
            list.forEach(AudioSession::stop);
        }
        this.detachSpeakers(block);
        this.removeAnchor(block);
        this.generation.remove(block);
        this.failedInRow.remove(block);
        this.blockRefs.remove(block);
        this.repeatModes.remove(block);
        this.shuffled.remove(block);
        this.beaconRangeLevel.remove(block);
        if (this.onSessionEnded != null) {
            this.onSessionEnded.accept(block);
        }
        if (list != null) {
            Bukkit.getPluginManager().callEvent((Event)new PlaybackStopEvent(block));
        }
    }

    public boolean isPlaying(Block block) {
        List<AudioSession> list = this.sessions.get(block);
        return list != null && !list.isEmpty() && !list.get(0).getPlayer().isPaused();
    }

    public Set<Block> activeBlocks() {
        return new HashSet<Block>(this.sessions.keySet());
    }

    public Set<Block> activeBlockView() {
        return Collections.unmodifiableSet(this.sessions.keySet());
    }

    public boolean hasActiveSession(Block block) {
        List<AudioSession> list = this.sessions.get(block);
        return list != null && !list.isEmpty();
    }

    public void togglePause(Block block) {
        AudioPlayer p;
        List<AudioSession> list = this.sessions.get(block);
        if (list == null || list.isEmpty()) {
            return;
        }
        p.setPaused(!(p = list.get(0).getPlayer()).isPaused());
    }

    public void setPaused(Block block, boolean paused) {
        List<AudioSession> list = this.sessions.get(block);
        if (list == null || list.isEmpty()) {
            return;
        }
        list.get(0).getPlayer().setPaused(paused);
    }

    public boolean isPaused(Block block) {
        List<AudioSession> list = this.sessions.get(block);
        return list != null && !list.isEmpty() && list.get(0).getPlayer().isPaused();
    }

    public ItemStack nextDisc(Block block) {
        DiscQueue queue = this.queues.get(block);
        if (queue == null || queue.isEmpty()) {
            return null;
        }
        if (this.isShuffle(block)) {
            return null;
        }
        int current = queue.getCurrentIndex();
        if (this.getRepeatMode(block) == RepeatMode.TRACK) {
            return current >= 0 ? queue.getSlot(current) : null;
        }
        int next = queue.nextFilledAfter(current);
        if (next < 0 && this.getRepeatMode(block) == RepeatMode.QUEUE) {
            next = queue.firstFilled();
        }
        return next >= 0 ? queue.getSlot(next) : null;
    }

    public boolean isShuffle(Block block) {
        return this.shuffled.contains(block);
    }

    public boolean toggleShuffle(Block block) {
        if (this.shuffled.remove(block)) {
            return false;
        }
        this.shuffled.add(block);
        return true;
    }

    public void setShuffle(Block block, boolean on) {
        if (on) {
            this.shuffled.add(block);
        } else {
            this.shuffled.remove(block);
        }
    }

    public Set<Block> blocksWithPlaybackModes() {
        LinkedHashSet<Block> blocks = new LinkedHashSet<Block>(this.repeatModes.keySet());
        blocks.addAll(this.shuffled);
        return blocks;
    }

    private int randomOther(DiscQueue queue, int current) {
        ArrayList<Integer> choices = new ArrayList<Integer>();
        for (int i = 0; i < 42; ++i) {
            if (i == current || queue.getSlot(i) == null) continue;
            choices.add(i);
        }
        if (choices.isEmpty()) {
            return current >= 0 && queue.getSlot(current) != null ? current : -1;
        }
        return (Integer)choices.get(ThreadLocalRandom.current().nextInt(choices.size()));
    }

    public RepeatMode getRepeatMode(Block block) {
        return this.repeatModes.getOrDefault(block, RepeatMode.OFF);
    }

    public void setRepeatMode(Block block, RepeatMode mode) {
        if (mode == RepeatMode.OFF) {
            this.repeatModes.remove(block);
        } else {
            this.repeatModes.put(block, mode);
        }
    }

    public RepeatMode cycleRepeat(Block block) {
        RepeatMode next = this.getRepeatMode(block).next();
        if (next == RepeatMode.OFF) {
            this.repeatModes.remove(block);
        } else {
            this.repeatModes.put(block, next);
        }
        return next;
    }

    public DiscQueue getQueue(Block block) {
        DiscQueue live = this.queues.get(block);
        if (live != null) {
            return live;
        }
        DiscQueue restored = this.queueStore.take(block);
        if (restored == null) {
            restored = this.queueStore.readBlock(block);
        }
        if (restored == null) {
            return null;
        }
        this.queues.put(block, restored);
        return restored;
    }

    public DiscQueue liveQueue(Block block) {
        return this.queues.get(block);
    }

    public DiscQueue getOrCreateQueue(Block block) {
        DiscQueue queue = this.getQueue(block);
        return queue != null ? queue : this.queues.computeIfAbsent(block, b -> new DiscQueue());
    }

    public List<ItemStack> drainQueue(Block block) {
        DiscQueue queue = this.getQueue(block);
        this.queues.remove(block);
        this.queueStore.forget(block);
        this.queueStore.clearBlock(block);
        this.savedRevisions.remove(block);
        return queue == null ? Collections.emptyList() : queue.drainAll();
    }

    public void handlePhysicalEject(Block block) {
        DiscQueue queue = this.getQueue(block);
        if (queue != null) {
            int current = queue.getCurrentIndex();
            if (current >= 0) {
                queue.setSlot(current, null);
            }
            queue.setCurrentIndex(-1);
            this.dropQueueIfEmpty(block, queue);
            this.refreshQueueGuis(block);
        }
        if (this.hasActiveSession(block)) {
            this.stopPlaying(block, this.getGeneration(block));
        }
    }

    public void releaseCurrentDisc(Block block, ItemStack disc) {
        Jukebox jukebox;
        BlockState blockState;
        DiscQueue queue = this.getQueue(block);
        if (queue != null) {
            queue.setCurrentIndex(-1);
        }
        if ((blockState = block.getState()) instanceof Jukebox && disc.isSimilar((jukebox = (Jukebox)blockState).getRecord())) {
            this.plugin.getJukeboxListener().clearPhysicalRecord(block);
        }
    }

    public void seedQueue(Block block, ItemStack currentDisc) {
        this.seedQueue(block, currentDisc, true);
    }

    public void seedQueue(Block block, ItemStack currentDisc, boolean restoring) {
        int saved;
        DiscQueue queue = this.getOrCreateQueue(block);
        if (restoring && (saved = queue.getCurrentIndex()) >= 0 && currentDisc != null && currentDisc.isSimilar(queue.getSlot(saved))) {
            return;
        }
        int slot = queue.firstEmpty();
        if (slot < 0) {
            this.plugin.getJukeboxListener().clearPhysicalRecord(block);
            this.dropDisc(block, currentDisc);
            return;
        }
        queue.setSlot(slot, currentDisc);
        queue.setCurrentIndex(slot);
    }

    private void advanceOrStop(Block block, int gen) {
        if (this.generation.getOrDefault(block, 0) != gen) {
            return;
        }
        DiscQueue queue = this.queues.get(block);
        RepeatMode mode = this.getRepeatMode(block);
        boolean currentEjected = false;
        if (queue != null && !queue.isEmpty()) {
            int next;
            int cur = queue.getCurrentIndex();
            if (cur >= 0 && queue.getSlot(cur) != null) {
                switch (queue.getPolicy()) {
                    case EJECT: {
                        ItemStack finished = queue.getSlot(cur);
                        queue.setSlot(cur, null);
                        this.dropDisc(block, finished);
                        currentEjected = true;
                        break;
                    }
                    case MOVE_TO_END: {
                        queue.moveToEnd(cur);
                        break;
                    }
                }
            }
            int n = next = this.isShuffle(block) ? this.randomOther(queue, cur) : queue.nextFilledAfter(cur);
            if (next < 0 && mode == RepeatMode.QUEUE) {
                next = queue.firstFilled();
            }
            if (next >= 0) {
                this.playQueueIndex(block, queue, next, gen);
                return;
            }
        }
        if (currentEjected) {
            this.plugin.getJukeboxListener().clearPhysicalRecord(block);
        }
        this.handOverToChest(block, this.failedInRow.getOrDefault(block, 0) > 0);
        BlockState blockState = block.getState();
        if (blockState instanceof Jukebox) {
            Jukebox jukebox = (Jukebox)blockState;
            jukebox.stopPlaying();
        }
        this.stopPlaying(block, gen);
    }

    private void playQueueIndex(Block block, DiscQueue queue, int index, int gen) {
        queue.setCurrentIndex(index);
        ItemStack disc = queue.getSlot(index);
        ItemUtils.DiscData data = ItemUtils.readDiscData(disc);
        this.trackLoader.remember(data);
        if (data == null) {
            queue.setSlot(index, null);
            this.dropDisc(block, disc);
            this.advanceOrStop(block, gen);
            return;
        }
        List<AudioSession> list = this.sessions.get(block);
        if (list == null || list.isEmpty()) {
            this.startPlaying(block, data.query(), data.fallback(), data.title(), data.author(), data.fetch());
            return;
        }
        AudioSession session = list.get(0);
        session.dropStaged();
        LocalTrackSettings.Shown shown = this.plugin.getLocalMusic().shown(data.query(), data.title(), data.author());
        String title = shown.title() != null ? Normalizer.normalize(shown.title(), Normalizer.Form.NFC) : null;
        String author = shown.author() != null ? Normalizer.normalize(shown.author(), Normalizer.Form.NFC) : null;
        session.setDiscMeta(title, author);
        this.plugin.getJukeboxListener().swapDiscVisual(block, disc);
        this.loadInto(block, session.getPlayer(), data.query(), data.fallback(), title, author, data.fetch(), gen);
        this.refreshQueueGuis(block);
    }

    private void loadInto(final Block block, final AudioPlayer player, String query, final String fallback, final String title, final String author, String fetch, final int gen) {
        final BlockRef ref = this.blockRefs.get(block);
        String resolved = this.trackLoader.resolveQuery(query);
        if (resolved == null) {
            Tasks.region((Plugin)this.plugin, block, () -> this.advanceOrStop(block, gen));
            return;
        }
        this.prepareVersions(block, resolved, title, author);
        this.trackLoader.load(resolved, fetch, title, author, new AudioLoadResultHandler(){
            final /* synthetic */ PlaybackManager this$0;
            {
                this.this$0 = this$0;
            }

            @Override
            public void trackLoaded(AudioTrack track) {
                if (this.this$0.generation.getOrDefault(PlaybackManager.here(ref, block), 0) != gen) {
                    return;
                }
                if (TrackLoader.isPreviewOnly(track)) {
                    this.this$0.previewOnly(track);
                    this.noMatches();
                    return;
                }
                this.this$0.failedInRow.remove(PlaybackManager.here(ref, block));
                player.playTrack(track);
                player.setVolume(this.this$0.volumeFor(track));
                this.this$0.broadcaster.broadcast(PlaybackManager.here(ref, block), this.this$0.audibleOrigin(PlaybackManager.here(ref, block)), track, title, author, (int)this.this$0.effectiveDistance(PlaybackManager.here(ref, block)), this.this$0::hasActiveSession);
                Tasks.region((Plugin)this.this$0.plugin, PlaybackManager.here(ref, block), () -> this.this$0.refreshQueueGuis(PlaybackManager.here(ref, block)));
                this.this$0.announce(PlaybackManager.here(ref, block), track, title, author, TrackStartEvent.Cause.QUEUE);
            }

            @Override
            public void playlistLoaded(AudioPlaylist p) {
                if (!p.getTracks().isEmpty()) {
                    this.trackLoaded(p.getTracks().get(0));
                }
            }

            @Override
            public void noMatches() {
                if (fallback != null) {
                    this.this$0.loadInto(PlaybackManager.here(ref, block), player, fallback, null, title, author, null, gen);
                } else {
                    Tasks.region((Plugin)this.this$0.plugin, PlaybackManager.here(ref, block), () -> this.this$0.skipFailed(PlaybackManager.here(ref, block), gen));
                }
            }

            @Override
            public void loadFailed(LoadException e) {
                if (fallback != null) {
                    this.this$0.loadInto(PlaybackManager.here(ref, block), player, fallback, null, title, author, null, gen);
                } else {
                    Tasks.region((Plugin)this.this$0.plugin, PlaybackManager.here(ref, block), () -> this.this$0.skipFailed(PlaybackManager.here(ref, block), gen));
                }
            }
        });
    }

    private void skipFailed(Block block, int gen) {
        if (this.generation.getOrDefault(block, 0) != gen) {
            return;
        }
        DiscQueue queue = this.queues.get(block);
        int failed = this.failedInRow.merge(block, 1, Integer::sum);
        if (queue == null || queue.getPolicy() == PlayedPolicy.EJECT || failed < queue.filledCount()) {
            this.advanceOrStop(block, gen);
            return;
        }
        Bukkit.getLogger().warning("[CDisc] None of the " + queue.filledCount() + " discs in this jukebox's queue could load; stopping it.");
        this.handOverToChest(block, true);
        BlockState blockState = block.getState();
        if (blockState instanceof Jukebox) {
            Jukebox jukebox = (Jukebox)blockState;
            jukebox.stopPlaying();
        }
        this.stopPlaying(block, gen);
    }

    public boolean playInsertedDisc(Block block) {
        BlockState blockState = block.getState();
        if (!(blockState instanceof Jukebox)) {
            return false;
        }
        Jukebox jukebox = (Jukebox)blockState;
        if (!jukebox.hasRecord()) {
            return false;
        }
        ItemStack record = jukebox.getRecord();
        ItemUtils.DiscData data = ItemUtils.readDiscData(record);
        this.trackLoader.remember(data);
        if (data == null || data.query() == null) {
            return false;
        }
        this.seedQueue(block, record.clone());
        this.startPlaying(block, data.query(), data.fallback(), data.title(), data.author(), data.fetch());
        return true;
    }

    public void playQueueEntry(Block block, int index) {
        DiscQueue queue = this.queues.get(block);
        if (queue == null || queue.getSlot(index) == null) {
            return;
        }
        if (!this.hasActiveSession(block)) {
            this.startQueueEntry(block, queue, index);
            return;
        }
        this.playQueueIndex(block, queue, index, this.getGeneration(block));
    }

    private void startQueueEntry(Block block, DiscQueue queue, int index) {
        ItemStack disc = queue.getSlot(index);
        ItemUtils.DiscData data = ItemUtils.readDiscData(disc);
        this.trackLoader.remember(data);
        if (data == null) {
            return;
        }
        queue.setCurrentIndex(index);
        this.plugin.getJukeboxListener().swapDiscVisual(block, disc);
        this.startPlaying(block, data.query(), data.fallback(), data.title(), data.author(), data.fetch());
    }

    public void skipToNext(Block block) {
        DiscQueue queue = this.queues.get(block);
        if (queue == null) {
            return;
        }
        int next = queue.nextFilledAfter(queue.getCurrentIndex());
        if (next < 0) {
            next = queue.firstFilled();
        }
        if (next >= 0) {
            this.playQueueEntry(block, next);
        }
    }

    public void skipToPrevious(Block block) {
        DiscQueue queue = this.queues.get(block);
        if (queue == null) {
            return;
        }
        int prev = queue.prevFilledBefore(queue.getCurrentIndex());
        if (prev < 0) {
            prev = queue.lastFilled();
        }
        if (prev >= 0) {
            this.playQueueEntry(block, prev);
        }
    }

    public void rebindAnchor(Block block, Location where) {
        if (where == null || where.getWorld() == null || this.voiceBackend == null) {
            return;
        }
        if (!Tasks.owns(where)) {
            Tasks.region((Plugin)this.plugin, where, () -> this.rebindAnchor(block, where));
            return;
        }
        SoundAnchor anchor = this.anchors.get(block);
        List<AudioSession> playing = this.sessions.get(block);
        if (anchor == null || playing == null || playing.isEmpty()) {
            return;
        }
        if (anchor.inWorld(where.getWorld())) {
            return;
        }
        this.rebuildAnchor(block, anchor, playing, where);
    }

    public void reviveAnchors(Chunk chunk) {
        if (this.voiceBackend == null) {
            return;
        }
        for (Map.Entry<Block, SoundAnchor> entry : this.anchors.entrySet()) {
            List<AudioSession> playing;
            Block block = entry.getKey();
            SoundAnchor anchor = entry.getValue();
            if (!PlaybackManager.inChunk(block, chunk) || anchor.isAlive() || this.plugin.getPortableJukeboxManager() != null && this.plugin.getPortableJukeboxManager().isCarried(block) || (playing = this.sessions.get(block)) == null || playing.isEmpty()) continue;
            this.rebuildAnchor(block, anchor, playing, block.getLocation().add(0.5, 0.5, 0.5));
        }
        for (Map.Entry<Block, Object> entry : this.speakerOutputs.entrySet()) {
            for (Map.Entry output : ((Map)entry.getValue()).entrySet()) {
                if (!PlaybackManager.inChunk((Block)output.getKey(), chunk) || ((SpeakerOutput)output.getValue()).anchor().isAlive()) continue;
                this.detachSpeakerLive(entry.getKey(), (Block)output.getKey());
                this.attachSpeakerLive(entry.getKey(), (Block)output.getKey());
            }
        }
    }

    public boolean hasDeadAnchorIn(Chunk chunk) {
        for (Map.Entry<Block, SoundAnchor> entry : this.anchors.entrySet()) {
            if (!PlaybackManager.inChunk(entry.getKey(), chunk) || entry.getValue().isAlive()) continue;
            return true;
        }
        for (Map map : this.speakerOutputs.values()) {
            for (Map.Entry output : map.entrySet()) {
                if (!PlaybackManager.inChunk((Block)output.getKey(), chunk) || ((SpeakerOutput)output.getValue()).anchor().isAlive()) continue;
                return true;
            }
        }
        return false;
    }

    private static boolean inChunk(Block block, Chunk chunk) {
        return block.getWorld().equals((Object)chunk.getWorld()) && block.getX() >> 4 == chunk.getX() && block.getZ() >> 4 == chunk.getZ();
    }

    private void rebuildAnchor(Block block, SoundAnchor anchor, List<AudioSession> playing, Location where) {
        this.anchorManager.moveTo(anchor, where);
        boolean synced = this.plugin.getSpeakerGroupManager().isMain(block);
        for (AudioSession session : playing) {
            VoiceSession fresh = synced ? this.voiceBackend.createSyncedEntitySession(anchor.entity(), this.effectiveDistance(block)) : this.voiceBackend.createEntitySession(anchor.entity(), this.effectiveDistance(block));
            session.replaceVoiceSession(fresh);
        }
        this.applySpeakerSettings(block);
    }

    public void relocateSession(Block from, Block to) {
        if (from.equals((Object)to)) {
            return;
        }
        PlaybackManager.moveEntry(this.sessions, from, to);
        PlaybackManager.moveEntry(this.generation, from, to);
        PlaybackManager.moveEntry(this.repeatModes, from, to);
        PlaybackManager.moveEntry(this.queues, from, to);
        PlaybackManager.moveEntry(this.beaconRangeLevel, from, to);
        Integer beacon = this.beaconRangeLevel.get(to);
        if (beacon != null) {
            this.storeBeaconRangeLevel(to, beacon);
        }
        PlaybackManager.moveEntry(this.anchors, from, to);
        if (this.shuffled.remove(from)) {
            this.shuffled.add(to);
        }
        this.savedRevisions.remove(from);
        this.queueStore.forget(from);
        this.queueStore.clearBlock(from);
        this.queueStore.forget(to);
        PlaybackManager.moveEntry(this.blockRefs, from, to);
        BlockRef ref = this.blockRefs.get(to);
        if (ref != null) {
            ref.block = to;
        }
        if (this.plugin.getTrackVersions() != null) {
            this.plugin.getTrackVersions().relocate(from, to);
        }
    }

    private static <V> void moveEntry(Map<Block, V> map, Block from, Block to) {
        V value = map.remove(from);
        if (value != null) {
            map.put(to, value);
        }
    }

    public int queueSize(Block block) {
        DiscQueue queue = this.queues.get(block);
        return queue == null ? 0 : queue.filledCount();
    }

    private void dropDisc(Block block, ItemStack disc) {
        if (disc == null || ItemUtils.isLocked(disc)) {
            return;
        }
        Location loc = block.getLocation().add(0.5, ChestPlaylist.dropHeight(block) + 0.1, 0.5);
        block.getWorld().dropItemNaturally(loc, disc);
    }

    private void refreshQueueGuis(Block block) {
        this.plugin.getQueueGuiManager().refreshOpen(block);
    }

    public float getBaseDistance() {
        return this.distance;
    }

    public int getBeaconRangeLevel(Block block) {
        BlockState blockState;
        Integer known = this.beaconRangeLevel.get(block);
        if (known != null) {
            return known;
        }
        if (!Tasks.owns(block.getLocation()) || !((blockState = block.getState()) instanceof Jukebox)) {
            return 0;
        }
        Jukebox jukebox = (Jukebox)blockState;
        Integer stored = (Integer)jukebox.getPersistentDataContainer().get(this.beaconKey, PersistentDataType.INTEGER);
        int level = stored == null ? 0 : Math.max(0, stored);
        this.beaconRangeLevel.put(block, level);
        return level;
    }

    private void storeBeaconRangeLevel(Block block, int level) {
        if (!Tasks.owns(block.getLocation())) {
            if (this.plugin.isEnabled()) {
                Tasks.region((Plugin)this.plugin, block, () -> this.storeBeaconRangeLevel(block, level));
            }
            return;
        }
        BlockState blockState = block.getState();
        if (!(blockState instanceof Jukebox)) {
            return;
        }
        Jukebox jukebox = (Jukebox)blockState;
        PersistentDataContainer pdc = jukebox.getPersistentDataContainer();
        if (level <= 0) {
            if (!pdc.has(this.beaconKey, PersistentDataType.INTEGER)) {
                return;
            }
            pdc.remove(this.beaconKey);
        } else {
            pdc.set(this.beaconKey, PersistentDataType.INTEGER, (Object)level);
        }
        JukeboxListener.updateQuietly((BlockState)jukebox);
    }

    public float effectiveDistance(Block block) {
        int boost = this.plugin.cdiscConfig().getBeaconRangeBoost(this.getBeaconRangeLevel(block));
        return this.distance + (float)boost;
    }

    public void setBeaconRangeLevel(Block block, int level) {
        level = Math.max(0, level);
        this.beaconRangeLevel.put(block, level);
        this.storeBeaconRangeLevel(block, level);
        List<AudioSession> list = this.sessions.get(block);
        if (list == null || list.isEmpty()) {
            return;
        }
        float newDistance = this.effectiveDistance(block);
        for (AudioSession session : list) {
            for (VoiceSession output : session.allOutputs()) {
                output.setDistance(newDistance);
            }
        }
    }

    public void setPrivateListener(Block block, UUID listener) {
        List<AudioSession> list = this.sessions.get(block);
        if (list == null || list.isEmpty()) {
            return;
        }
        for (AudioSession session : list) {
            session.getVoiceSession().setPrivateListener(listener);
        }
        if (listener == null) {
            for (AudioSession session : list) {
                session.getVoiceSession().setDirectVolume(-1);
            }
            return;
        }
        Player carrier = Bukkit.getPlayer((UUID)listener);
        if (carrier == null) {
            return;
        }
        int volume = PlayerPrefs.effectiveLocalVolume(carrier, SpeakerSettings.of(block).volume());
        for (AudioSession session : list) {
            session.getVoiceSession().setDirectVolume(volume);
        }
    }

    public void seek(Block block, long deltaMs) {
        AudioTrack track;
        AudioSession session = this.firstSession(block);
        AudioTrack audioTrack = track = session == null ? null : session.getPlayer().getPlayingTrack();
        if (track == null || !track.isSeekable()) {
            return;
        }
        this.seekTo(block, this.getPosition(block) + deltaMs);
    }

    public void seekTo(Block block, long positionMs) {
        AudioTrack track;
        AudioSession session = this.firstSession(block);
        AudioTrack audioTrack = track = session == null ? null : session.getPlayer().getPlayingTrack();
        if (track == null || !track.isSeekable()) {
            return;
        }
        BeatMatch.Result clock = this.clockOf(block, track);
        long target = clock == null ? positionMs : clock.toCandidate(positionMs);
        long duration = track.getDuration();
        long clamped = Math.max(0L, duration > 0L && duration != Long.MAX_VALUE ? Math.min(target, duration) : target);
        session.seeking(track, clamped);
        track.setPosition(clamped);
    }

    public long lyricsPosition(Block block, PlaybackInfo info, SyncedLyrics lyrics) {
        TrackVersions versions = this.plugin.getTrackVersions();
        if (versions == null || lyrics == null || lyrics == info.ownLyrics()) {
            return info.position();
        }
        return versions.lyricsTime(block, info.position());
    }

    public long getPosition(Block block) {
        AudioTrack track;
        AudioSession session = this.firstSession(block);
        AudioTrack audioTrack = track = session == null ? null : session.getPlayer().getPlayingTrack();
        if (track == null) {
            return -1L;
        }
        BeatMatch.Result clock = this.clockOf(block, track);
        long position = session.positionOf(track);
        return clock == null ? position : Math.max(0L, clock.toOriginal(position));
    }

    private BeatMatch.Result clockOf(Block block, AudioTrack track) {
        TrackVersions versions = this.plugin.getTrackVersions();
        return versions == null ? null : versions.clockOf(block, track);
    }

    private AudioTrackInfo shownInfo(Block block, AudioTrack track, BeatMatch.Result clock) {
        AudioTrackInfo original = clock == null ? null : this.plugin.getTrackVersions().originalInfo(block);
        return original != null ? original : track.getInfo();
    }

    public boolean swapVersion(Block block, AudioTrack track, LongUnaryOperator map, double gainDb, Runnable done, Runnable failed) {
        return this.swapVersion(block, track, null, map, gainDb, done, failed);
    }

    public boolean swapVersion(Block block, AudioPlayer ready, LongUnaryOperator map, double gainDb, Runnable done, Runnable failed) {
        return this.swapVersion(block, null, ready, map, gainDb, done, failed);
    }

    private boolean swapVersion(Block block, AudioTrack track, AudioPlayer ready, LongUnaryOperator map, double gainDb, Runnable done, Runnable failed) {
        final AudioSession session = this.firstSession(block);
        final BlockRef ref = this.blockRefs.get(block);
        if (session == null || ref == null) {
            return false;
        }
        AudioTrack current = session.getPlayer().getPlayingTrack();
        if (current != null && current.getInfo().isStream) {
            return false;
        }
        int gen = this.getGeneration(block);
        if (ready == null && current != null) {
            track.setPosition(map.applyAsLong(session.positionOf(current)));
        }
        AudioPlayer incoming = ready != null ? ready : this.trackLoader.createPlayer();
        AudioTrack original = this.plugin.getTrackVersions() == null ? null : this.plugin.getTrackVersions().originalTrack(block);
        incoming.setVolume(original != null ? this.volumeFor(original) : session.getPlayer().getVolume());
        final AudioEventAdapter events = this.trackEvents(ref, gen, session, "");
        incoming.addListener(new AudioEventAdapter(this){
            final /* synthetic */ PlaybackManager this$0;
            {
                this.this$0 = this$0;
            }

            @Override
            public void onTrackEnd(AudioPlayer p, AudioTrack t, AudioTrackEndReason r) {
                if (r == AudioTrackEndReason.LOAD_FAILED) {
                    if (session.getPlayer() == p && this.this$0.plugin.getTrackVersions() != null) {
                        Tasks.region((Plugin)this.this$0.plugin, ref.get(), () -> this.this$0.plugin.getTrackVersions().versionFailed(ref.get(), t));
                    }
                    return;
                }
                events.onTrackEnd(p, t, r);
            }

            @Override
            public void onTrackException(AudioPlayer p, AudioTrack t, LoadException e) {
                Bukkit.getLogger().warning("[CDisc] Another version of the song failed to play (" + t.getInfo().uri + "): " + (e.getMessage() == null ? "" : e.getMessage().split("\n", 2)[0]));
            }

            @Override
            public void onTrackStuck(AudioPlayer p, AudioTrack t, long thresholdMs) {
                events.onTrackStuck(p, t, thresholdMs);
            }
        });
        if (ready == null) {
            incoming.playTrack(track);
        }
        session.swapTo(incoming, map, gainDb, done, failed);
        return true;
    }

    private AudioSession firstSession(Block block) {
        List<AudioSession> list = this.sessions.get(block);
        return list == null || list.isEmpty() ? null : list.get(0);
    }

    public long getDuration(Block block) {
        AudioTrack track = this.getPlayingTrack(block);
        if (track == null) {
            return -1L;
        }
        return this.shownInfo((Block)block, (AudioTrack)track, (BeatMatch.Result)this.clockOf((Block)block, (AudioTrack)track)).length;
    }

    private AudioTrack getPlayingTrack(Block block) {
        List<AudioSession> list = this.sessions.get(block);
        if (list == null || list.isEmpty()) {
            return null;
        }
        return list.get(0).getPlayer().getPlayingTrack();
    }

    public boolean isLive(Block block) {
        AudioTrack track = this.getPlayingTrack(block);
        return track != null && track.getInfo().isStream;
    }

    private int volumeFor(AudioTrack track) {
        LocalTrackSettings own = this.plugin.getLocalMusic().settingsOf(track);
        return own != null && own.volume() != null ? own.volume().intValue() : this.plugin.cdiscConfig().getVolume();
    }

    public PlaybackInfo getPlaybackInfo(Block block) {
        String rawAuthor;
        List<AudioSession> list = this.sessions.get(block);
        if (list == null || list.isEmpty()) {
            return null;
        }
        AudioSession session = list.get(0);
        AudioPlayer player = session.getPlayer();
        AudioTrack track = player.getPlayingTrack();
        if (track == null) {
            return null;
        }
        BeatMatch.Result clock = this.clockOf(block, track);
        AudioTrackInfo shown = this.shownInfo(block, track, clock);
        String string = session.getDiscAuthor() != null ? session.getDiscAuthor() : (rawAuthor = shown.author != null ? shown.author : "Unknown");
        String rawTitle = session.getDiscTitle() != null ? session.getDiscTitle() : (shown.title != null ? shown.title : "No name");
        long position = session.positionOf(track);
        return new PlaybackInfo(session.nfcTitle(rawTitle), session.nfcAuthor(rawAuthor), clock == null ? position : Math.max(0L, clock.toOriginal(position)), shown.length, player.isPaused(), this.getRepeatMode(block), shown.isStream, this.plugin.getLocalMusic().lyricsOf(track), shown.uri);
    }

    public NowPlaying nowPlaying(Block block) {
        PlaybackInfo info = this.getPlaybackInfo(block);
        if (info == null) {
            return null;
        }
        return new NowPlaying(block, info.title(), info.author(), info.uri(), info.position(), info.live() ? -1L : info.duration(), info.paused(), info.live());
    }

    public Block nearestAudible(Location where) {
        if (where == null || where.getWorld() == null) {
            return null;
        }
        Block nearest = null;
        double best = Double.MAX_VALUE;
        for (Block block : this.sessions.keySet()) {
            double distance = this.audibleDistanceSquared(block, where);
            if (!(distance < best)) continue;
            best = distance;
            nearest = block;
        }
        return nearest;
    }

    public List<AudibleAnchor> audibleAnchors(Block main) {
        Map<Block, SpeakerOutput> attached;
        ArrayList<AudibleAnchor> out = new ArrayList<AudibleAnchor>();
        SoundAnchor anchor = this.anchors.get(main);
        if (anchor != null && anchor.isAlive()) {
            out.add(new AudibleAnchor(main, anchor.entity()));
        }
        if ((attached = this.speakerOutputs.get(main)) != null) {
            for (Map.Entry<Block, SpeakerOutput> entry : attached.entrySet()) {
                SoundAnchor speaker = entry.getValue().anchor();
                if (!speaker.isAlive()) continue;
                out.add(new AudibleAnchor(entry.getKey(), speaker.entity()));
            }
        }
        return out;
    }

    public boolean canHear(Block block, Location where) {
        return this.hasActiveSession(block) && this.audibleDistanceSquared(block, where) < Double.MAX_VALUE;
    }

    private double audibleDistanceSquared(Block block, Location where) {
        if (where == null || where.getWorld() == null) {
            return Double.MAX_VALUE;
        }
        double range = this.effectiveDistance(block);
        ArrayList<Location> origins = new ArrayList<Location>();
        origins.add(this.audibleOrigin(block));
        Map<Block, SpeakerOutput> attached = this.speakerOutputs.get(block);
        if (attached != null) {
            for (SpeakerOutput output : attached.values()) {
                if (!output.anchor().isAlive()) continue;
                origins.add(output.anchor().entity().getLocation());
            }
        }
        double best = Double.MAX_VALUE;
        for (Location origin : origins) {
            double distance;
            if (!where.getWorld().equals((Object)origin.getWorld()) || !((distance = origin.distanceSquared(where)) <= range * range)) continue;
            best = Math.min(best, distance);
        }
        return best;
    }

    public int getGeneration(Block block) {
        return this.generation.getOrDefault(block, 0);
    }

    public List<AudioSession> getSessions(Block block) {
        return this.sessions.getOrDefault(block, Collections.emptyList());
    }

    public void shutdown() {
        if (this.queueSaveTask != null) {
            this.queueSaveTask.cancel();
            this.queueSaveTask = null;
        }
        if (this.chestHoldTask != null) {
            this.chestHoldTask.cancel();
            this.chestHoldTask = null;
        }
        this.saveQueues(false);
        this.sessions.values().forEach(list -> list.forEach(AudioSession::stop));
        this.sessions.clear();
        this.anchors.values().forEach(SoundAnchor::remove);
        this.anchors.clear();
        this.speakerOutputs.values().forEach(map -> map.values().forEach(output -> output.anchor().remove()));
        this.speakerOutputs.clear();
        this.generation.clear();
        this.trackLoader.shutdown();
    }

    public void reload() {
        this.trackLoader.reloadSources();
    }

    private static final class BlockRef {
        private volatile Block block;

        BlockRef(Block block) {
            this.block = block;
        }

        Block get() {
            return this.block;
        }
    }

    private record SpeakerOutput(SoundAnchor anchor, VoiceSession session) {
    }

    private record Offer(List<AudioTrack> tracks, String refusal) {
    }

    public record PlaybackInfo(String title, String author, long position, long duration, boolean paused, RepeatMode repeatMode, boolean live, SyncedLyrics ownLyrics, String uri) {
    }

    public record AudibleAnchor(Block block, Entity entity) {
    }
}

