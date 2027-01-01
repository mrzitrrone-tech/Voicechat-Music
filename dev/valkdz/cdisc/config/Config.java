/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.boss.BarColor
 *  org.bukkit.configuration.file.FileConfiguration
 */
package dev.valkdz.cdisc.config;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.audio.source.BackendNodes;
import dev.valkdz.cdisc.config.ConfigSplitMigration;
import dev.valkdz.cdisc.config.ConfigUpgrade;
import dev.valkdz.cdisc.config.GuiTheme;
import dev.valkdz.cdisc.config.SneakMode;
import dev.valkdz.cdisc.config.SourcesConfig;
import dev.valkdz.cdisc.config.Tokens;
import dev.valkdz.cdisc.config.YoutubeAutoSettings;
import dev.valkdz.cdisc.permission.PermissionsMigration;
import dev.valkdz.cdisc.util.Colors;
import dev.valkdz.cdisc.voice.anchor.AnchorType;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.bukkit.boss.BarColor;
import org.bukkit.configuration.file.FileConfiguration;

public final class Config {
    private final Main plugin;
    private final Tokens tokens;
    private final SourcesConfig sources;
    private volatile int generation;

    public Config(Main plugin) {
        this.plugin = plugin;
        this.tokens = new Tokens(plugin);
        this.sources = new SourcesConfig(plugin);
        ConfigSplitMigration.run(plugin, this.tokens, this.sources);
        PermissionsMigration.run(plugin);
        ConfigUpgrade.runAll(plugin);
        YoutubeAutoSettings.run(plugin);
        this.reload();
    }

    private FileConfiguration cfg() {
        return this.plugin.getConfig();
    }

    public Tokens tokens() {
        return this.tokens;
    }

    public void reload() {
        this.plugin.reloadConfig();
        this.tokens.reload();
        this.sources.reload();
        Colors.setWave(this.cfg().getDouble("wave.seconds", 3.0), "left".equalsIgnoreCase(this.cfg().getString("wave.direction", "right").trim()), this.cfg().getInt("wave.update-ticks", 2));
        ++this.generation;
    }

    public int generation() {
        return this.generation;
    }

    public boolean isYoutubeEnabled() {
        return this.sources.isEnabled("youtube", true);
    }

    public boolean isSoundcloudEnabled() {
        return this.sources.isEnabled("soundcloud", true);
    }

    public boolean isSpotifyEnabled() {
        return this.sources.isEnabled("spotify", true);
    }

    public boolean isYandexMusicEnabled() {
        return this.sources.isEnabled("yandex-music", true);
    }

    public boolean isVkMusicEnabled() {
        return this.sources.isEnabled("vk-music", true);
    }

    public boolean isTwitchEnabled() {
        return this.sources.isEnabled("twitch", true);
    }

    public boolean isTiktokEnabled() {
        return this.sources.isEnabled("tiktok", true);
    }

    public boolean isHttpEnabled() {
        return this.sources.isEnabled("http", false);
    }

    public boolean isDiscordEnabled() {
        return this.sources.isEnabled("discord", true);
    }

    public boolean isLocalEnabled() {
        return this.sources.isEnabled("local", true);
    }

    public String getLocalFolder() {
        return this.sources.localFolder();
    }

    public Set<String> getLocalExtensions() {
        return this.sources.localExtensions();
    }

    public int getLocalMaxFiles() {
        return this.sources.localMaxFiles();
    }

    public boolean isDownloadEnabled() {
        return this.sources.downloadEnabled();
    }

    public long getDownloadMaxBytes() {
        return this.sources.downloadMaxBytes();
    }

    public int getDownloadTimeoutSeconds() {
        return this.sources.downloadTimeoutSeconds();
    }

    public String getSpotifyClientId() {
        return this.tokens.spotifyClientId();
    }

    public String getSpotifyClientSecret() {
        return this.tokens.spotifyClientSecret();
    }

    public String getPOtoken() {
        return this.tokens.youtubePoToken();
    }

    public String getVisitorData() {
        return this.tokens.youtubeVisitorData();
    }

    public String getYandexMusicAccessToken() {
        return this.tokens.yandexAccessToken();
    }

    public void setYandexMusicAccessToken(String token) {
        this.tokens.setYandexAccessToken(token);
        this.tokens.save();
    }

    public String getVkMusicUserToken() {
        return this.tokens.vkUserToken();
    }

    public String getYandexMusicBackendUrl() {
        return this.sources.yandexMusicBackendUrl();
    }

    public List<BackendNodes.Node> getBackendNodes() {
        return this.sources.backendNodes();
    }

    public int getBackendNodeTimeoutMs() {
        return this.sources.backendNodeTimeoutMs();
    }

    public String getVkMusicBackendUrl() {
        return this.sources.vkMusicBackendUrl();
    }

    public boolean isYandexMusicOnlyBackend() {
        return this.sources.musicOnlyBackend("yandex-music");
    }

    public boolean isYandexMusicProxyEnabled() {
        return this.sources.musicProxy("yandex-music") || this.isYandexMusicOnlyBackend();
    }

    public boolean isVkMusicOnlyBackend() {
        return this.sources.musicOnlyBackend("vk-music");
    }

    public boolean isVkMusicProxyEnabled() {
        return this.sources.musicProxy("vk-music") || this.isVkMusicOnlyBackend();
    }

    public int getSearchDefaultResults() {
        return this.sources.searchDefaultResults();
    }

    public int getSearchMaxResults(String sourceId) {
        return this.sources.searchMaxResults(sourceId);
    }

    public String getYoutubeSetupGuideUrl() {
        return this.sources.youtubeSetupGuideUrl();
    }

    public boolean getYoutubeCustomApi() {
        return this.sources.youtubeFallbackApi() || this.sources.youtubeOnlyBackend();
    }

    public boolean isSoundcloudProxyEnabled() {
        return this.sources.soundcloudProxy();
    }

    public String getSoundcloudProxyUrl() {
        return this.sources.soundcloudProxyUrl();
    }

    public boolean isYoutubeProxyEnabled() {
        return this.sources.youtubeProxy() || this.sources.youtubeOnlyBackend();
    }

    public boolean isYoutubeOnlyBackend() {
        return this.sources.youtubeOnlyBackend();
    }

    public boolean isYoutubeSabrEnabled() {
        return this.sources.youtubeSabr();
    }

    public int getYoutubeSignatureTimestamp() {
        return this.sources.youtubeSignatureTimestamp();
    }

    public boolean isYoutubeAccountEnabled() {
        return this.sources.youtubeAccount();
    }

    public String getYoutubeRefreshToken() {
        return this.tokens.youtubeRefreshToken();
    }

    public void setYoutubeRefreshToken(String token) {
        this.tokens.setYoutubeRefreshToken(token);
        this.tokens.save();
    }

    public String getYoutubeWebClientVersion() {
        return this.sources.youtubeWebClientVersion();
    }

    public String getLanguage() {
        String value = this.cfg().getString("language");
        return value == null ? "auto" : value.trim();
    }

    public boolean isUpdateCheckerEnabled() {
        return this.cfg().getBoolean("update-checker.enabled", true);
    }

    public boolean isUpdateNotifyOps() {
        return this.cfg().getBoolean("update-checker.notify-ops", true);
    }

    public int getUpdateIntervalHours() {
        return Math.max(0, this.cfg().getInt("update-checker.interval-hours", 6));
    }

    public void save() {
        this.tokens.save();
        this.plugin.saveConfig();
    }

    public String getProxyAddress() {
        return this.sources.proxyAddress();
    }

    public String getIpVersion() {
        return this.sources.ipVersion();
    }

    public String getProxyUsername() {
        return this.tokens.proxyUsername();
    }

    public String getProxyPassword() {
        return this.tokens.proxyPassword();
    }

    public String getRemoteCipherServerUrl() {
        return this.sources.remoteCipherUrl();
    }

    public String getRemoteCipherServerPassword() {
        return this.tokens.cipherPassword();
    }

    public String getPoTokenBackendUrl() {
        String configured = this.sources.poTokenBackendUrl();
        if (!configured.isBlank()) {
            return configured;
        }
        return this.sources.routeDefaultNode(this.tokens.poTokenBackendUrl(), "cdisc/public-youtube-data");
    }

    public int getPoTokenTimeoutSeconds() {
        return this.sources.poTokenTimeoutSeconds();
    }

    public String getPoTokenBackendPassword() {
        return this.tokens.poTokenBackendPassword();
    }

    public String getVoiceBackend() {
        return this.cfg().getString("voice-backend", "auto").toLowerCase();
    }

    public String getSvcCategoryId() {
        return this.cfg().getString("svc-config.voicecategory.id", "cdisc");
    }

    public String getSvcCategoryName() {
        return this.cfg().getString("svc-config.voicecategory.name", "CDisc Music");
    }

    public String getSvcCategoryDescription() {
        return this.cfg().getString("svc-config.voicecategory.description", "Custom music");
    }

    public double getSvcDistance() {
        return this.cfg().getDouble("svc-config.distance", 32.0);
    }

    public int getBeaconRangeBoost(int level) {
        return switch (level) {
            case 1 -> this.cfg().getInt("beacon-range-boost.level-1", 16);
            case 2 -> this.cfg().getInt("beacon-range-boost.level-2", 32);
            case 3 -> this.cfg().getInt("beacon-range-boost.level-3", 64);
            default -> 0;
        };
    }

    public String getPlasmoSourcelineName() {
        return this.cfg().getString("pv-config.sourceline.name", "CDisc Music");
    }

    public AnchorType getAnchorType() {
        return AnchorType.parse(this.cfg().getString("sound-anchor.entity"), AnchorType.BLOCK_DISPLAY);
    }

    public boolean isPortableEnabled() {
        return this.cfg().getBoolean("portable-jukebox.enabled", true);
    }

    public int getPortableMaxPerPlayer() {
        return Math.max(1, this.cfg().getInt("portable-jukebox.max-per-player", 1));
    }

    public int getPortableParticleTicks() {
        return Math.max(20, this.cfg().getInt("portable-jukebox.particle-interval-ticks", 50));
    }

    public boolean isWorldGuardEnabled() {
        return this.cfg().getBoolean("worldguard.enabled", true);
    }

    public boolean usesWorldGuardDenyMessage() {
        return !"cdisc".equalsIgnoreCase(this.cfg().getString("worldguard.deny-message", "worldguard"));
    }

    public boolean isGoatHornEnabled() {
        return this.cfg().getBoolean("goat-horn.enabled", true);
    }

    public int getGoatHornMaxSeconds() {
        return Math.max(1, this.cfg().getInt("goat-horn.max-seconds", 15));
    }

    public boolean isGoatHornTrimming() {
        return !"refuse".equalsIgnoreCase(this.cfg().getString("goat-horn.too-long", "trim").trim());
    }

    public double getGoatHornDistance() {
        return Math.max(1.0, this.cfg().getDouble("goat-horn.distance", 64.0));
    }

    public boolean isSpeakerGroupEnabled() {
        return this.cfg().getBoolean("speaker-group.enabled", true);
    }

    public int getSpeakerMaxDistance() {
        return Math.max(1, this.cfg().getInt("speaker-group.max-distance", 64));
    }

    public int getSpeakerMaxPerGroup() {
        return Math.max(2, this.cfg().getInt("speaker-group.max-per-group", 8));
    }

    public boolean isSpeakerProtectionEnabled() {
        return this.cfg().getBoolean("speaker-group.protect-members", true);
    }

    public boolean isBroadcastEnabled() {
        return this.cfg().getBoolean("broadcast.enabled", true);
    }

    public int getBroadcastBlockRange() {
        return Math.max(1, this.cfg().getInt("broadcast.block-range", 16));
    }

    public int getBroadcastHandheldRange() {
        return Math.max(1, this.cfg().getInt("broadcast.handheld-range", 24));
    }

    public long getPreloadBytes() {
        return (long)Math.max(0, Math.min(64, this.cfg().getInt("preload-mb", 5))) * 1024L * 1024L;
    }

    public int getTitleShowLimit() {
        return Math.max(0, this.cfg().getInt("disc-title-showlimit", 0));
    }

    public BarColor getBossBarColor(boolean live) {
        return live ? Config.barColor(this.cfg().getString("bossbar.live-color"), BarColor.RED) : Config.barColor(this.cfg().getString("bossbar.color"), BarColor.WHITE);
    }

    static BarColor barColor(String name, BarColor fallback) {
        if (name == null) {
            return fallback;
        }
        for (BarColor color : BarColor.values()) {
            if (!color.name().equalsIgnoreCase(name.trim())) continue;
            return color;
        }
        return fallback;
    }

    public int getCrossfadeSeconds() {
        return Math.max(0, Math.min(15, this.cfg().getInt("crossfade", 5)));
    }

    public int getVolume() {
        return this.cfg().getInt("volume", 80);
    }

    public boolean isTrackVersionsEnabled() {
        return this.cfg().getBoolean("track-versions", true);
    }

    public int getLibrarySize() {
        return Math.max(0, this.cfg().getInt("library-size", 270));
    }

    public boolean isLyricsEnabled() {
        return this.cfg().getBoolean("lyrics.enabled", true);
    }

    public boolean isLyricsDefaultOn() {
        return this.cfg().getBoolean("lyrics.default-on", false);
    }

    public List<String> getLyricsProviders() {
        List<String> configured = this.cfg().getStringList("lyrics.providers");
        return configured.isEmpty() ? List.of("lrclib", "netease") : configured;
    }

    public int getLyricsSize() {
        return Math.max(1, Math.min(10, this.cfg().getInt("lyrics.size", 5)));
    }

    public int getLyricsUpdateTicks() {
        return Math.max(1, this.cfg().getInt("lyrics.update-ticks", 4));
    }

    public double getLyricsHeight() {
        return this.cfg().getDouble("lyrics.height", 1.6);
    }

    public int getLyricsLinesBefore() {
        return Math.max(0, this.cfg().getInt("lyrics.lines-before", 1));
    }

    public int getLyricsLinesAfter() {
        return Math.max(0, this.cfg().getInt("lyrics.lines-after", 2));
    }

    public String getLyricsCurrentColor() {
        return Colors.prefix(this.cfg().getString("lyrics.color.current", "&f"));
    }

    public String getLyricsOtherColor() {
        return Colors.prefix(this.cfg().getString("lyrics.color.other", "&7"));
    }

    public String getLyricsTrackColor() {
        return Colors.prefix(this.cfg().getString("lyrics.color.track", "&6"));
    }

    public int getLyricsFadeTicks() {
        return Math.max(0, Math.min(20, this.cfg().getInt("lyrics.animation.fade-ticks", 6)));
    }

    public boolean isLyricsSlideEnabled() {
        return this.cfg().getBoolean("lyrics.animation.slide", true);
    }

    public boolean isLyricsCountdownEnabled() {
        return this.cfg().getBoolean("lyrics.countdown.enabled", true);
    }

    public int getLyricsCountdownSeconds() {
        return Math.max(0, Math.min(10, this.cfg().getInt("lyrics.countdown.seconds", 3)));
    }

    public String getLyricsCountdownFilled() {
        return this.cfg().getString("lyrics.countdown.filled", "\u25cf");
    }

    public String getLyricsCountdownEmpty() {
        return this.cfg().getString("lyrics.countdown.empty", "\u25cb");
    }

    public int getLyricsLineWidth() {
        return Math.max(40, this.cfg().getInt("lyrics.line-width", 220));
    }

    public int getLyricsBackgroundOpacity() {
        return Math.max(0, Math.min(255, this.cfg().getInt("lyrics.background-opacity", 60)));
    }

    public int getLyricsTextOpacity() {
        return Math.max(0, Math.min(255, this.cfg().getInt("lyrics.text-opacity", 255)));
    }

    public int getLyricsBrightness() {
        int value = this.cfg().getInt("lyrics.brightness", -1);
        return value < 0 ? -1 : Math.min(15, value);
    }

    public boolean isLyricsShadowed() {
        return this.cfg().getBoolean("lyrics.shadow", false);
    }

    public boolean isLyricsSeeThrough() {
        return this.cfg().getBoolean("lyrics.see-through", false);
    }

    public float getLyricsViewRange() {
        return (float)Math.max(0.1, this.cfg().getDouble("lyrics.view-range", 1.0));
    }

    public SneakMode getSneakMode() {
        return SneakMode.parse(this.cfg().getString("sneak-mode", "toggle"), SneakMode.TOGGLE);
    }

    public GuiTheme getGuiTheme() {
        return GuiTheme.forServer(this.cfg().getString("gui-theme", "auto"), LocalDate.now());
    }

    public boolean isConfigDialogEnabled() {
        return this.cfg().getBoolean("config-dialog", true);
    }

    public boolean isApiDiscsReal() {
        return this.cfg().getBoolean("api.allow-discs-in-queue", false);
    }

    public String getApiDiscMaterial() {
        return this.cfg().getString("api.disc-material", "MUSIC_DISC_13");
    }

    public boolean isLogUploadEnabled() {
        return this.cfg().getBoolean("log-upload", true);
    }

    public boolean isDebug() {
        return this.cfg().getBoolean("debug", false);
    }

    public boolean isLyricsInGui() {
        return this.cfg().getBoolean("lyrics.gui.enabled", true);
    }

    public int getLyricsGuiLinesBefore() {
        return Math.max(0, this.cfg().getInt("lyrics.gui.lines-before", 2));
    }

    public int getLyricsGuiLinesAfter() {
        return Math.max(0, this.cfg().getInt("lyrics.gui.lines-after", 4));
    }

    public int getLyricsTimeoutSeconds() {
        return Math.max(1, this.cfg().getInt("lyrics.timeout-seconds", 6));
    }

    public boolean isLyricsDebug() {
        return this.cfg().getBoolean("lyrics.debug", false);
    }

    public boolean isLiveChatEnabled() {
        return this.cfg().getBoolean("lyrics.live-chat.enabled", true);
    }

    public int getLiveChatMaxLength() {
        return Math.max(0, this.cfg().getInt("lyrics.live-chat.max-length", 120));
    }
}

