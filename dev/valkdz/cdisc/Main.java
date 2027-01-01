/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.block.Block
 *  org.bukkit.command.CommandExecutor
 *  org.bukkit.command.PluginCommand
 *  org.bukkit.command.TabCompleter
 *  org.bukkit.entity.Player
 *  org.bukkit.event.Listener
 *  org.bukkit.plugin.Plugin
 *  org.bukkit.plugin.java.JavaPlugin
 */
package dev.valkdz.cdisc;

import dev.valkdz.cdisc.audio.player.PreloadingInput;
import dev.valkdz.cdisc.audio.source.youtube.PoTokenService;
import dev.valkdz.cdisc.command.CDiscCommand;
import dev.valkdz.cdisc.config.Config;
import dev.valkdz.cdisc.config.MessageManager;
import dev.valkdz.cdisc.disc.SearchResults;
import dev.valkdz.cdisc.feature.broadcast.BroadcastGui;
import dev.valkdz.cdisc.feature.broadcast.BroadcastManager;
import dev.valkdz.cdisc.feature.broadcast.MicrophoneItemListener;
import dev.valkdz.cdisc.feature.horn.HornPlayer;
import dev.valkdz.cdisc.feature.karaoke.TrackVersions;
import dev.valkdz.cdisc.feature.library.TrackLibrary;
import dev.valkdz.cdisc.feature.local.LocalDownloader;
import dev.valkdz.cdisc.feature.local.LocalMusicLibrary;
import dev.valkdz.cdisc.feature.local.TrackDownloader;
import dev.valkdz.cdisc.feature.lyrics.CarriedLyrics;
import dev.valkdz.cdisc.feature.lyrics.HologramPresets;
import dev.valkdz.cdisc.feature.lyrics.HologramPreview;
import dev.valkdz.cdisc.feature.lyrics.LyricsDisplay;
import dev.valkdz.cdisc.feature.lyrics.LyricsPrefs;
import dev.valkdz.cdisc.feature.lyrics.LyricsService;
import dev.valkdz.cdisc.feature.lyrics.PresetOffers;
import dev.valkdz.cdisc.feature.lyrics.chat.LiveChat;
import dev.valkdz.cdisc.feature.portable.PortableJukeboxListener;
import dev.valkdz.cdisc.feature.portable.PortableJukeboxManager;
import dev.valkdz.cdisc.feature.speaker.SpeakerGroupManager;
import dev.valkdz.cdisc.feature.speaker.SpeakerParticles;
import dev.valkdz.cdisc.feature.speaker.SpeakerProtectionListener;
import dev.valkdz.cdisc.feature.speaker.SpeakerSettings;
import dev.valkdz.cdisc.gui.JukeboxViewers;
import dev.valkdz.cdisc.gui.LibraryGuiListener;
import dev.valkdz.cdisc.gui.LibraryGuiManager;
import dev.valkdz.cdisc.gui.LocalConfigGuiListener;
import dev.valkdz.cdisc.gui.LocalConfigGuiManager;
import dev.valkdz.cdisc.gui.LyricsGuiListener;
import dev.valkdz.cdisc.gui.LyricsGuiManager;
import dev.valkdz.cdisc.gui.PairGuiListener;
import dev.valkdz.cdisc.gui.PairGuiManager;
import dev.valkdz.cdisc.gui.PlayerActions;
import dev.valkdz.cdisc.gui.PlayerGuiListener;
import dev.valkdz.cdisc.gui.PlayerGuiManager;
import dev.valkdz.cdisc.gui.PlaylistGuiListener;
import dev.valkdz.cdisc.gui.PlaylistGuiManager;
import dev.valkdz.cdisc.gui.QueueGuiListener;
import dev.valkdz.cdisc.gui.QueueGuiManager;
import dev.valkdz.cdisc.gui.ScreenPreferences;
import dev.valkdz.cdisc.integration.metrics.CDiscMetrics;
import dev.valkdz.cdisc.integration.placeholder.PlaceholderHook;
import dev.valkdz.cdisc.integration.worldguard.RegionGuard;
import dev.valkdz.cdisc.jukebox.JukeboxListener;
import dev.valkdz.cdisc.jukebox.LockedDiscGuard;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import dev.valkdz.cdisc.jukebox.PlaybackResume;
import dev.valkdz.cdisc.jukebox.TrackProgressDisplay;
import dev.valkdz.cdisc.permission.PermissionsConfig;
import dev.valkdz.cdisc.update.UpdateChecker;
import dev.valkdz.cdisc.util.BlockNbt;
import dev.valkdz.cdisc.util.IpFamily;
import dev.valkdz.cdisc.util.NetProxy;
import dev.valkdz.cdisc.util.Tasks;
import dev.valkdz.cdisc.voice.VoiceBackendManager;
import dev.valkdz.cdisc.voice.plasmovoice.PlasmoVoiceActivator;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.stream.Stream;
import org.bukkit.block.Block;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

public final class Main
extends JavaPlugin {
    private static Main instance;
    private PlaybackManager audioPlayerManager;
    private MessageManager messageManager;
    private Config config;
    private TrackProgressDisplay trackProgressDisplay;
    private JukeboxListener jukeboxListener;
    private PlayerGuiManager playerGuiManager;
    private PlayerActions playerActions;
    private QueueGuiManager queueGuiManager;
    private LyricsGuiManager lyricsGuiManager;
    private HologramPresets hologramPresets;
    private ScreenPreferences screenPreferences;
    private HologramPreview hologramPreview;
    private final PresetOffers presetOffers = new PresetOffers();
    private JukeboxViewers jukeboxViewers;
    private VoiceBackendManager voiceBackendManager;
    private BroadcastManager broadcastManager;
    private BroadcastGui broadcastGui;
    private UpdateChecker updateChecker;
    private PortableJukeboxManager portableJukeboxManager;
    private HornPlayer hornPlayer;
    private SpeakerGroupManager speakerGroupManager;
    private PairGuiManager pairGuiManager;
    private SpeakerParticles speakerParticles;
    private PlaylistGuiManager playlistGuiManager;
    private TrackLibrary trackLibrary;
    private LibraryGuiManager libraryGuiManager;
    private LocalConfigGuiManager localConfigGuiManager;
    private SearchResults searchResults;
    private LocalMusicLibrary localMusic;
    private LocalDownloader localDownloader;
    private TrackDownloader trackDownloader;
    private PlaybackResume playbackResume;
    private PermissionsConfig permissions;
    private RegionGuard regionGuard;
    private PoTokenService poTokenService;
    private LyricsService lyricsService;
    private TrackVersions trackVersions;
    private LyricsDisplay lyricsDisplay;
    private LiveChat liveChat;
    private CarriedLyrics carriedLyrics;
    private Object plasmoAddon;

    public static Main getInstance() {
        return instance;
    }

    public void onLoad() {
        this.saveDefaultConfig();
        this.config = new Config(this);
        NetProxy.prepare();
        this.applyProxy();
        PreloadingInput.setLimitBytes(this.config.getPreloadBytes());
        RegionGuard.registerFlag(this);
        this.plasmoAddon = PlasmoVoiceActivator.tryLoad(this);
    }

    public void onEnable() {
        int strayLyrics;
        instance = this;
        this.messageManager = new MessageManager(this);
        this.permissions = new PermissionsConfig(this);
        this.regionGuard = new RegionGuard(this);
        this.speakerGroupManager = new SpeakerGroupManager(this);
        this.localMusic = new LocalMusicLibrary(this);
        if (this.localMusic.isEnabled()) {
            this.getLogger().info("Local music folder: " + String.valueOf(this.localMusic.root()));
            this.greetIfFolderEmpty();
        }
        this.localDownloader = new LocalDownloader(this);
        this.trackDownloader = new TrackDownloader(this);
        this.audioPlayerManager = new PlaybackManager(this);
        this.audioPlayerManager.startQueuePersistence();
        this.poTokenService = new PoTokenService(this);
        this.poTokenService.start();
        this.trackVersions = new TrackVersions(this);
        this.listen(this.trackVersions);
        this.lyricsService = new LyricsService(this);
        this.liveChat = new LiveChat(this);
        this.lyricsDisplay = new LyricsDisplay(this, this.lyricsService);
        this.lyricsDisplay.start();
        this.carriedLyrics = new CarriedLyrics(this, this.lyricsService);
        this.carriedLyrics.start();
        if (!BlockNbt.init()) {
            this.getLogger().warning("Block NBT access is not available on this server version. The jukebox spin animation may not resume and carried jukeboxes lose other plugins' block data; playback is unaffected.");
        }
        CDiscCommand command = new CDiscCommand(this);
        PluginCommand cdisc = Objects.requireNonNull(this.getCommand("cdisc"));
        cdisc.setExecutor((CommandExecutor)command);
        cdisc.setTabCompleter((TabCompleter)command);
        this.jukeboxListener = new JukeboxListener(this);
        this.listen(this.jukeboxListener);
        this.trackProgressDisplay = new TrackProgressDisplay(this);
        this.listen(this.trackProgressDisplay);
        this.trackProgressDisplay.start();
        this.jukeboxViewers = new JukeboxViewers();
        this.playerGuiManager = new PlayerGuiManager(this);
        this.playerActions = new PlayerActions(this);
        this.listen(new PlayerGuiListener(this));
        this.playerGuiManager.start();
        this.hologramPresets = new HologramPresets(this);
        this.screenPreferences = new ScreenPreferences(this);
        this.hologramPreview = new HologramPreview(this);
        this.lyricsGuiManager = new LyricsGuiManager(this);
        this.listen(new LyricsGuiListener(this));
        this.queueGuiManager = new QueueGuiManager(this);
        this.listen(new QueueGuiListener(this), new LockedDiscGuard(this));
        this.pairGuiManager = new PairGuiManager(this);
        this.listen(new PairGuiListener(this));
        this.playlistGuiManager = new PlaylistGuiManager(this);
        this.listen(new PlaylistGuiListener(this));
        this.trackLibrary = new TrackLibrary(this);
        this.libraryGuiManager = new LibraryGuiManager(this);
        this.listen(new LibraryGuiListener(this));
        this.localConfigGuiManager = new LocalConfigGuiManager(this);
        this.listen(new LocalConfigGuiListener(this));
        this.searchResults = new SearchResults(this);
        this.playbackResume = new PlaybackResume(this);
        this.listen(this.playbackResume);
        this.playbackResume.load();
        this.listen(new SpeakerProtectionListener(this));
        this.speakerParticles = new SpeakerParticles(this);
        this.speakerParticles.start();
        this.audioPlayerManager.setOnSessionEnded(block -> {
            this.playerGuiManager.forceCloseFor((Block)block);
            this.lyricsDisplay.clear((Block)block);
            SpeakerSettings.forget(block);
            this.queueGuiManager.forceCloseFor((Block)block);
            this.jukeboxViewers.clear((Block)block);
            this.jukeboxListener.clearControlled((Block)block);
            Main.ifSet(this.portableJukeboxManager, m -> m.onSessionEnded((Block)block));
        });
        this.portableJukeboxManager = new PortableJukeboxManager(this);
        this.listen(new PortableJukeboxListener(this));
        this.portableJukeboxManager.start();
        this.hornPlayer = new HornPlayer(this);
        this.listen(this.hornPlayer);
        this.hornPlayer.start();
        PlaceholderHook.register(this);
        this.updateChecker = new UpdateChecker(this);
        this.listen(this.updateChecker);
        this.updateChecker.check();
        this.voiceBackendManager = new VoiceBackendManager(this);
        this.voiceBackendManager.setup();
        if (!this.isEnabled()) {
            return;
        }
        if (this.voiceBackendManager.getBackend() != null) {
            this.audioPlayerManager.setVoiceBackend(this.voiceBackendManager.getBackend(), (float)this.config.getSvcDistance());
        }
        this.broadcastManager = new BroadcastManager(this);
        this.broadcastGui = new BroadcastGui(this);
        this.listen(this.broadcastManager, this.broadcastGui, new MicrophoneItemListener(this));
        this.broadcastManager.start();
        int orphans = this.audioPlayerManager.getAnchorManager().sweepOrphans();
        if (orphans > 0) {
            this.getLogger().info("Removed " + orphans + " leftover sound anchor(s) from a previous session.");
        }
        if ((strayLyrics = this.lyricsDisplay.sweepOrphans() + this.hologramPreview.sweepOrphans() + this.carriedLyrics.sweepOrphans()) > 0) {
            this.getLogger().info("Removed " + strayLyrics + " leftover lyrics hologram(s) from a previous session.");
        }
        this.playbackResume.start();
        Tasks.globalLater((Plugin)this, () -> {
            if (this.isEnabled() && this.playbackResume != null) {
                this.playbackResume.resumeLoadedChunks();
            }
        }, 100L);
        CDiscMetrics.start(this);
    }

    public void onDisable() {
        this.shutDown(this.localDownloader, LocalDownloader::shutdown);
        this.shutDown(this.broadcastManager, BroadcastManager::shutdown);
        this.shutDown(this.playbackResume, PlaybackResume::save);
        this.shutDown(this.speakerGroupManager, SpeakerGroupManager::flush);
        this.shutDown(this.localMusic, LocalMusicLibrary::flushSettings);
        this.shutDown(this.trackProgressDisplay, d -> {
            d.stop();
            d.clearAll();
        });
        this.shutDown(this.playerGuiManager, PlayerGuiManager::stop);
        this.shutDown(this.playlistGuiManager, PlaylistGuiManager::stop);
        this.shutDown(this.libraryGuiManager, LibraryGuiManager::stop);
        this.shutDown(this.trackLibrary, TrackLibrary::shutdown);
        this.shutDown(this.speakerParticles, SpeakerParticles::stop);
        this.shutDown(this.portableJukeboxManager, PortableJukeboxManager::stop);
        this.shutDown(this.hornPlayer, HornPlayer::stop);
        this.shutDown(this.hologramPreview, HologramPreview::hideAll);
        this.shutDown(this.hologramPresets, HologramPresets::saveNow);
        this.shutDown(this.screenPreferences, ScreenPreferences::saveNow);
        this.shutDown(this.carriedLyrics, l -> {
            l.stop();
            l.clearAll();
        });
        this.shutDown(this.lyricsDisplay, l -> {
            l.stop();
            l.clearAll();
        });
        this.shutDown(this.lyricsService, LyricsService::shutdown);
        this.shutDown(this.trackVersions, TrackVersions::shutdown);
        this.shutDown(this.liveChat, LiveChat::shutdown);
        this.shutDown(this.poTokenService, PoTokenService::stop);
        this.shutDown(this.audioPlayerManager, PlaybackManager::shutdown);
        this.shutDown(this.jukeboxListener, JukeboxListener::shutdown);
        this.shutDown(this.updateChecker, UpdateChecker::stop);
        IpFamily.shutdown();
        NetProxy.shutdown();
    }

    private void listen(Listener ... listeners) {
        for (Listener listener : listeners) {
            this.getServer().getPluginManager().registerEvents(listener, (Plugin)this);
        }
    }

    private static <T> void ifSet(T component, Consumer<T> action) {
        if (component != null) {
            action.accept(component);
        }
    }

    private <T> void shutDown(T component, Consumer<T> action) {
        if (component == null) {
            return;
        }
        try {
            action.accept(component);
        }
        catch (RuntimeException e) {
            this.getLogger().log(Level.WARNING, "Shutting down " + component.getClass().getSimpleName() + " failed", e);
        }
    }

    public void onSimpleVoiceChatReady(Object voicechatApi) {
        String categoryId = this.config.getSvcCategoryId();
        float distance = (float)this.config.getSvcDistance();
        this.voiceBackendManager.activateSimpleVoiceChat(voicechatApi, categoryId);
        this.audioPlayerManager.setVoiceBackend(this.voiceBackendManager.getBackend(), distance);
    }

    public PlaybackManager getAudioPlayerManager() {
        return this.audioPlayerManager;
    }

    public MessageManager getMessageManager() {
        return this.messageManager;
    }

    public Config cdiscConfig() {
        return this.config;
    }

    public PermissionsConfig getPermissions() {
        return this.permissions;
    }

    public RegionGuard getRegionGuard() {
        return this.regionGuard;
    }

    public TrackProgressDisplay getTrackProgressDisplay() {
        return this.trackProgressDisplay;
    }

    public PlayerGuiManager getPlayerGuiManager() {
        return this.playerGuiManager;
    }

    public PlayerActions getPlayerActions() {
        return this.playerActions;
    }

    public JukeboxViewers getJukeboxViewers() {
        return this.jukeboxViewers;
    }

    public QueueGuiManager getQueueGuiManager() {
        return this.queueGuiManager;
    }

    public LyricsGuiManager getLyricsGuiManager() {
        return this.lyricsGuiManager;
    }

    public HologramPresets getHologramPresets() {
        return this.hologramPresets;
    }

    public void presetChanged(Player player) {
        Main.ifSet(this.lyricsDisplay, d -> d.presetChanged(player));
        Main.ifSet(this.carriedLyrics, c -> c.presetChanged(player));
    }

    public ScreenPreferences getScreenPreferences() {
        return this.screenPreferences;
    }

    public HologramPreview getHologramPreview() {
        return this.hologramPreview;
    }

    public PresetOffers getPresetOffers() {
        return this.presetOffers;
    }

    public JukeboxListener getJukeboxListener() {
        return this.jukeboxListener;
    }

    public VoiceBackendManager getVoiceBackendManager() {
        return this.voiceBackendManager;
    }

    public BroadcastManager getBroadcastManager() {
        return this.broadcastManager;
    }

    public BroadcastGui getBroadcastGui() {
        return this.broadcastGui;
    }

    public UpdateChecker getUpdateChecker() {
        return this.updateChecker;
    }

    public PortableJukeboxManager getPortableJukeboxManager() {
        return this.portableJukeboxManager;
    }

    public HornPlayer getHornPlayer() {
        return this.hornPlayer;
    }

    public SpeakerGroupManager getSpeakerGroupManager() {
        return this.speakerGroupManager;
    }

    public PairGuiManager getPairGuiManager() {
        return this.pairGuiManager;
    }

    public PlaylistGuiManager getPlaylistGuiManager() {
        return this.playlistGuiManager;
    }

    public TrackLibrary getTrackLibrary() {
        return this.trackLibrary;
    }

    public LibraryGuiManager getLibraryGuiManager() {
        return this.libraryGuiManager;
    }

    public LocalConfigGuiManager getLocalConfigGuiManager() {
        return this.localConfigGuiManager;
    }

    public SearchResults getSearchResults() {
        return this.searchResults;
    }

    public LocalMusicLibrary getLocalMusic() {
        return this.localMusic;
    }

    public LocalDownloader getLocalDownloader() {
        return this.localDownloader;
    }

    public TrackDownloader getTrackDownloader() {
        return this.trackDownloader;
    }

    public PoTokenService getPoTokenService() {
        return this.poTokenService;
    }

    public LyricsService getLyricsService() {
        return this.lyricsService;
    }

    public TrackVersions getTrackVersions() {
        return this.trackVersions;
    }

    public LyricsDisplay getLyricsDisplay() {
        return this.lyricsDisplay;
    }

    public LiveChat getLiveChat() {
        return this.liveChat;
    }

    public CarriedLyrics getCarriedLyrics() {
        return this.carriedLyrics;
    }

    public Object getPlasmoAddon() {
        return this.plasmoAddon;
    }

    private void greetIfFolderEmpty() {
        Path folder = this.localMusic.root();
        if (folder == null) {
            return;
        }
        Tasks.async((Plugin)this, () -> {
            boolean empty;
            try (Stream<Path> entries = Files.list(folder);){
                empty = entries.findAny().isEmpty();
            }
            catch (IOException e) {
                return;
            }
            if (!empty) {
                return;
            }
            this.getLogger().info("Nothing to play yet. Drop an .mp3 into the folder above,");
            this.getLogger().info("then in game: /cdisc create local:<filename> \u2014 no keys needed.");
            this.getLogger().info("/cdisc doctor lists every source and what each one still wants.");
        });
    }

    private void applyProxy() {
        NetProxy.configure(this.config.getProxyAddress(), this.config.getProxyUsername(), this.config.getProxyPassword(), this.getLogger());
        IpFamily.configure(this.config.getIpVersion(), !this.config.getProxyAddress().isEmpty(), this.getLogger());
    }

    public void reloadEverything() {
        this.config.reload();
        this.applyProxy();
        PreloadingInput.setLimitBytes(this.config.getPreloadBytes());
        this.localMusic.reload();
        this.messageManager.reload();
        this.permissions.reload();
        this.speakerGroupManager.reload();
        this.audioPlayerManager.reload();
        this.updateChecker.check();
        this.poTokenService.start();
        this.lyricsService.clearCache();
        LyricsPrefs.forgetAll();
        this.lyricsDisplay.clearAll();
        this.lyricsDisplay.start();
    }

    public void disablePlugin() {
        this.setEnabled(false);
    }
}

