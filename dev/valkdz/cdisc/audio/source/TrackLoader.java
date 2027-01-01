/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.audio.source;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.audio.player.AudioItem;
import dev.valkdz.cdisc.audio.player.AudioLoadResultHandler;
import dev.valkdz.cdisc.audio.player.AudioPlayer;
import dev.valkdz.cdisc.audio.player.AudioPlaylist;
import dev.valkdz.cdisc.audio.player.AudioSourceManager;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.HttpAudioTrack;
import dev.valkdz.cdisc.audio.player.LoadException;
import dev.valkdz.cdisc.audio.source.BackendNodes;
import dev.valkdz.cdisc.audio.source.DiscordSource;
import dev.valkdz.cdisc.audio.source.LocalFileSourceManager;
import dev.valkdz.cdisc.audio.source.ScopedHttpAudioSourceManager;
import dev.valkdz.cdisc.audio.source.music.BackendMusicSourceManager;
import dev.valkdz.cdisc.audio.source.music.VkMusicSourceManager;
import dev.valkdz.cdisc.audio.source.music.YandexMusicSourceManager;
import dev.valkdz.cdisc.audio.source.soundcloud.SoundCloudProxySourceManager;
import dev.valkdz.cdisc.audio.source.soundcloud.SoundCloudSourceManager;
import dev.valkdz.cdisc.audio.source.spotify.SpotifyBridge;
import dev.valkdz.cdisc.audio.source.spotify.SpotifyEntryTrack;
import dev.valkdz.cdisc.audio.source.spotify.SpotifySourceManager;
import dev.valkdz.cdisc.audio.source.tiktok.TikTokSourceManager;
import dev.valkdz.cdisc.audio.source.twitch.TwitchSourceManager;
import dev.valkdz.cdisc.audio.source.youtube.CustomYoutubeApiResolver;
import dev.valkdz.cdisc.audio.source.youtube.DirectAudioTrack;
import dev.valkdz.cdisc.audio.source.youtube.InnerTubePlayer;
import dev.valkdz.cdisc.audio.source.youtube.LiveAudioTrack;
import dev.valkdz.cdisc.audio.source.youtube.PlaybackRefused;
import dev.valkdz.cdisc.audio.source.youtube.SabrAudioTrack;
import dev.valkdz.cdisc.audio.source.youtube.SabrResolver;
import dev.valkdz.cdisc.audio.source.youtube.YouTubePlaylist;
import dev.valkdz.cdisc.audio.source.youtube.YouTubeSearch;
import dev.valkdz.cdisc.audio.source.youtube.YouTubeSourceManager;
import dev.valkdz.cdisc.audio.source.youtube.YoutubeAccount;
import dev.valkdz.cdisc.config.Config;
import dev.valkdz.cdisc.config.SourcesConfig;
import dev.valkdz.cdisc.disc.ItemUtils;
import dev.valkdz.cdisc.feature.broadcast.BroadcastTrack;
import dev.valkdz.cdisc.feature.local.LocalMusicLibrary;
import dev.valkdz.cdisc.util.IpFamily;
import dev.valkdz.cdisc.util.NetProxy;
import dev.valkdz.cdisc.util.Tasks;
import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

public class TrackLoader {
    private volatile String backendBase;
    private static final Pattern TWITCH_URL = Pattern.compile("^https?://(?:www\\.|go\\.|m\\.)?twitch\\.tv/([A-Za-z0-9_]{2,25})/?(?:\\?.*)?$");
    private final Main plugin;
    private final List<AudioSourceManager> sources = new CopyOnWriteArrayList<AudioSourceManager>();
    private static final String WEB_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private CustomYoutubeApiResolver customApiResolver;
    private SabrResolver sabrResolver;
    private final YoutubeAccount youtubeAccount = new YoutubeAccount();
    private SpotifyBridge spotifyBridge;
    private YouTubeSearch youtubeSearch;
    private volatile CustomYoutubeApiResolver ageGateApi;
    private final ExecutorService resolveExecutor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "cdisc-yt-resolve");
        t.setDaemon(true);
        return t;
    });
    private static final long ROUTE_TTL_MS = 21600000L;
    private final Map<String, Route> routes = new ConcurrentHashMap<String, Route>();
    private final Set<String> preferBackend = ConcurrentHashMap.newKeySet();
    private static final int DIRECT_MISSES_TO_PAUSE = 3;
    private static final long DIRECT_PAUSE_MS = 600000L;
    private final AtomicInteger directMisses = new AtomicInteger();
    private volatile long directPausedUntil;
    private volatile boolean switchedSinceSuccess;
    private final Map<String, Blocked> blockedByRegion = new ConcurrentHashMap<String, Blocked>();
    private final Map<String, Long> missingVideos = new ConcurrentHashMap<String, Long>();
    private static final int MISSING_REMEMBERED = 256;
    private static final long MISSING_FOR_MS = 600000L;
    private static final long REUPLOAD_SLACK_SECONDS = 3L;
    private static final String REUPLOAD_PLAN = "reupload";
    private final Map<String, String> reuploads = new ConcurrentHashMap<String, String>();
    private final Map<String, CompletableFuture<CustomYoutubeApiResolver.Info>> inflight = new ConcurrentHashMap<String, CompletableFuture<CustomYoutubeApiResolver.Info>>();
    private boolean accountLossReported;

    private Route route(String videoId) {
        Route route = this.routes.get(videoId);
        if (route == null) {
            return null;
        }
        if (System.currentTimeMillis() - route.at() > 21600000L) {
            this.routes.remove(videoId);
            return null;
        }
        return route;
    }

    private void remember(String videoId, CustomYoutubeApiResolver.Info info) {
        String region = this.sabrResolver == null ? null : this.sabrResolver.region();
        Route known = this.route(videoId);
        Boolean allowed = known != null && Boolean.FALSE.equals(known.allowedHere()) ? Boolean.FALSE : (info.playable() ? info.allowedIn(region) : Boolean.FALSE);
        this.routes.put(videoId, new Route(info.contentType(), info.lengthMs(), info.live(), allowed, System.currentTimeMillis(), known == null ? null : known.plan()));
    }

    public CompletableFuture<List<CustomYoutubeApiResolver.Hit>> searchBackend(String query, int limit) {
        if (this.customApiResolver == null || TrackLoader.isBlank(query)) {
            return CompletableFuture.completedFuture(List.of());
        }
        return this.customApiResolver.searchAsync(query, limit);
    }

    public void routeThroughBackend(String videoId) {
        if (videoId != null) {
            this.preferBackend.add(videoId);
        }
    }

    public static String searchTextOf(String resolved) {
        int colon = resolved == null ? -1 : resolved.indexOf(58);
        return colon < 0 ? resolved : resolved.substring(colon + 1);
    }

    public boolean reuploaded(String resolved) {
        String videoId = SabrResolver.videoIdOf(resolved);
        return videoId != null && this.reuploads.containsKey(videoId);
    }

    private AudioTrack reupload(String videoId, String title, String author) {
        if (videoId == null || this.youtubeSearch == null || TrackLoader.isBlank(title)) {
            return null;
        }
        String artist = author == null ? null : author.replaceFirst("\\s*-\\s*Topic$", "");
        String known = this.reuploads.get(videoId);
        if (known != null) {
            AudioTrack again = this.attemptDirect(known, title, artist, true, false).track();
            if (again != null) {
                return again;
            }
            this.reuploads.remove(videoId);
        }
        try {
            List<YouTubeSearch.Result> results = this.youtubeSearch.search((String)(TrackLoader.isBlank(artist) ? title : title + " " + artist), this.sabrResolver.visitorDataOrNull(), 10);
            long length = results.stream().filter(found -> videoId.equals(found.videoId())).mapToLong(YouTubeSearch.Result::durationSeconds).findFirst().orElse(0L);
            if (length <= 0L) {
                Route route = this.route(videoId);
                long l = length = route == null ? 0L : route.lengthMs() / 1000L;
            }
            if (length <= 0L) {
                return null;
            }
            for (YouTubeSearch.Result found2 : results) {
                AudioTrack track;
                if (videoId.equals(found2.videoId()) || Math.abs(found2.durationSeconds() - length) > 3L || (track = this.attemptDirect(found2.videoId(), title, artist, true, false).track()) == null) continue;
                this.reuploads.put(videoId, found2.videoId());
                Bukkit.getLogger().info("[CDisc] \"" + title + "\" needs a YouTube account; playing " + found2.videoId() + ", another upload of the same length, instead.");
                return track;
            }
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        catch (Exception e) {
            Bukkit.getLogger().warning("[CDisc] No other upload could be found: " + e.getMessage());
        }
        return null;
    }

    public boolean blockedByRegion(String resolved) {
        String videoId = SabrResolver.videoIdOf(resolved);
        return videoId != null && this.blockedByRegion.containsKey(videoId);
    }

    public boolean wasSubstituted(String resolved, AudioTrack track) {
        if (track == null) {
            return false;
        }
        String asked = SabrResolver.videoIdOf(resolved);
        String got = SabrResolver.videoIdOf(track.getInfo().identifier);
        return asked != null && got != null && !asked.equals(got);
    }

    private AudioTrack substitute(String videoId) {
        Blocked blocked = this.blockedByRegion.get(videoId);
        if (blocked == null || this.youtubeSearch == null || TrackLoader.isBlank(blocked.title())) {
            return null;
        }
        String query = TrackLoader.isBlank(blocked.author()) ? blocked.title() : blocked.title() + " " + blocked.author();
        try {
            List<YouTubeSearch.Result> results = this.youtubeSearch.search(query, this.sabrResolver == null ? null : this.sabrResolver.visitorDataOrNull(), 8);
            for (YouTubeSearch.Result found : results) {
                AudioTrack track;
                if (videoId.equals(found.videoId()) || (track = this.attemptDirect(found.videoId(), blocked.title(), blocked.author(), false).track()) == null) continue;
                Bukkit.getLogger().info("[CDisc] \"" + blocked.title() + "\" is not offered in " + (this.sabrResolver == null ? "this region" : this.sabrResolver.region()) + "; playing " + found.videoId() + " instead.");
                return track;
            }
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        catch (Exception e) {
            Bukkit.getLogger().warning("[CDisc] No regional replacement could be found: " + e.getMessage());
        }
        return null;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private void markBlocked(String videoId) {
        if (videoId == null) {
            return;
        }
        Route known = this.route(videoId);
        this.routes.put(videoId, new Route(known == null ? null : known.contentType(), known == null ? 0L : known.lengthMs(), known != null && known.live(), Boolean.FALSE, System.currentTimeMillis(), known == null ? null : known.plan()));
    }

    public void remember(ItemUtils.DiscData data) {
        if (data == null || data.hint() == null || !data.hint().fresh()) {
            return;
        }
        String videoId = SabrResolver.videoIdOf(data.query());
        if (videoId == null || this.routes.containsKey(videoId)) {
            return;
        }
        ItemUtils.Hint hint = data.hint();
        this.routes.put(videoId, new Route(hint.contentType(), hint.lengthMs(), hint.live(), hint.allowedHere(), hint.writtenAt(), hint.plan()));
    }

    public ItemUtils.Hint hintFor(String videoId) {
        Route route = videoId == null ? null : this.route(videoId);
        return route == null ? null : new ItemUtils.Hint(route.contentType(), route.lengthMs(), route.live(), route.allowedHere(), route.at(), route.plan());
    }

    private CompletableFuture<CustomYoutubeApiResolver.Info> infoFor(String videoId) {
        if (videoId == null || this.customApiResolver == null) {
            return CompletableFuture.completedFuture(null);
        }
        return this.inflight.computeIfAbsent(videoId, id -> this.customApiResolver.infoAsync((String)id).whenComplete((info, ex) -> {
            this.inflight.remove(id);
            if (info != null) {
                this.remember((String)id, (CustomYoutubeApiResolver.Info)info);
            }
        }));
    }

    public CompletableFuture<ItemUtils.Hint> hintLater(String videoId, AudioTrack track) {
        ItemUtils.Hint local = this.localHint(videoId, track);
        if (local != null && local.contentType() != null) {
            if (videoId != null) {
                this.routes.put(videoId, new Route(local.contentType(), local.lengthMs(), local.live(), local.allowedHere(), local.writtenAt(), local.plan()));
            }
            return CompletableFuture.completedFuture(local);
        }
        if (videoId == null) {
            return CompletableFuture.completedFuture(local);
        }
        if (this.route(videoId) != null) {
            return CompletableFuture.completedFuture(this.hintFor(videoId));
        }
        return ((CompletableFuture)this.infoFor(videoId).thenApply(ignored -> {
            ItemUtils.Hint asked = this.hintFor(videoId);
            return asked != null ? asked : local;
        })).completeOnTimeout(local, 3L, TimeUnit.SECONDS);
    }

    private ItemUtils.Hint localHint(String videoId, AudioTrack track) {
        if (track == null) {
            return null;
        }
        Route known = videoId == null ? null : this.route(videoId);
        long length = track.getInfo().length;
        return new ItemUtils.Hint(TrackLoader.contentTypeOf(track), length == Long.MAX_VALUE ? 0L : length, track.getInfo().isStream, (Boolean)(TrackLoader.readDirectly(track) ? Boolean.TRUE : (known == null ? null : known.allowedHere())), System.currentTimeMillis(), this.planFor(videoId, known));
    }

    private String planFor(String videoId, Route known) {
        String learned;
        if (videoId != null && this.reuploads.containsKey(videoId)) {
            return REUPLOAD_PLAN;
        }
        String string = learned = this.sabrResolver == null ? null : this.sabrResolver.planOf(videoId);
        return learned != null ? learned : (known == null ? null : known.plan());
    }

    private static boolean readDirectly(AudioTrack track) {
        return track instanceof DirectAudioTrack || track instanceof SabrAudioTrack || track instanceof LiveAudioTrack;
    }

    private static String contentTypeOf(AudioTrack track) {
        if (track instanceof DirectAudioTrack) {
            DirectAudioTrack direct = (DirectAudioTrack)track;
            return TrackLoader.bareType(direct.mimeType());
        }
        if (track instanceof SabrAudioTrack) {
            SabrAudioTrack sabr = (SabrAudioTrack)track;
            return TrackLoader.bareType(sabr.mimeType());
        }
        if (track instanceof LiveAudioTrack) {
            return "audio/mp4";
        }
        if (track instanceof HttpAudioTrack) {
            HttpAudioTrack http = (HttpAudioTrack)track;
            return TrackLoader.bareType(http.mimeType());
        }
        return null;
    }

    private static String bareType(String mimeType) {
        if (mimeType == null) {
            return null;
        }
        int parameters = mimeType.indexOf(59);
        return parameters < 0 ? mimeType.trim() : mimeType.substring(0, parameters).trim();
    }

    public TrackLoader(Main plugin) {
        this.plugin = plugin;
        BackendNodes nodes = new BackendNodes(plugin);
        this.backendBase = nodes.baseUrl();
        SourcesConfig.selectBackendBase(this.backendBase);
        this.registerSources();
        Tasks.asyncTimer((Plugin)plugin, this::keepAccountFresh, 1200L, 1200L);
    }

    private void keepAccountFresh() {
        this.youtubeAccount.renewIfDue();
        boolean lost = this.youtubeAccount.signedOut();
        if (lost && !this.accountLossReported) {
            this.plugin.getLogger().warning("Google signed out the linked YouTube account; age-restricted videos go to the backend until /cdisc admin oauth-setup links one again.");
        }
        this.accountLossReported = lost;
    }

    public YoutubeAccount youtubeAccount() {
        return this.youtubeAccount;
    }

    private void registerSources() {
        String token;
        Config config = this.plugin.cdiscConfig();
        this.sources.clear();
        if (config.isYoutubeEnabled()) {
            boolean onlyBackend;
            String rcUrl = config.getRemoteCipherServerUrl();
            String rcPass = config.getRemoteCipherServerPassword();
            boolean customApi = config.getYoutubeCustomApi();
            boolean useProxy = config.isYoutubeProxyEnabled();
            CustomYoutubeApiResolver customYoutubeApiResolver = this.customApiResolver = customApi ? new CustomYoutubeApiResolver(this.backendBase, useProxy) : null;
            if (this.customApiResolver != null) {
                this.customApiResolver.setObserver(info -> this.remember(info.videoId(), (CustomYoutubeApiResolver.Info)info));
            }
            this.youtubeAccount.useToken((onlyBackend = config.isYoutubeOnlyBackend()) ? null : config.getYoutubeRefreshToken());
            if (onlyBackend) {
                this.sabrResolver = null;
                this.plugin.getLogger().info("YouTube: work-only-on-backend is on; every YouTube load, search and Spotify match goes to " + this.backendBase);
            } else {
                this.sabrResolver = new SabrResolver(this::sabrIdentity, rcUrl, rcPass, config.isYoutubeSabrEnabled(), config.isYoutubeAccountEnabled() ? this.youtubeAccount : null);
                this.sabrResolver.warmUp();
            }
            HttpClient bridgeHttp = NetProxy.apply(HttpClient.newBuilder()).connectTimeout(Duration.ofSeconds(10L)).build();
            this.youtubeSearch = onlyBackend ? YouTubeSearch.viaBackend(bridgeHttp, this.backendBase) : new YouTubeSearch(bridgeHttp, config.getYoutubeWebClientVersion());
            this.spotifyBridge = new SpotifyBridge(bridgeHttp, this.youtubeSearch, () -> onlyBackend ? "" : config.getSpotifyClientId(), () -> onlyBackend ? "" : config.getSpotifyClientSecret(), () -> onlyBackend ? this.backendBase : config.getPoTokenBackendUrl(), config::getPoTokenBackendPassword, () -> this.sabrResolver == null ? null : this.sabrResolver.visitorDataOrNull());
            this.sources.add(new YouTubeSourceManager(this.youtubeSearch, new YouTubePlaylist(config.getYoutubeWebClientVersion()), () -> this.sabrResolver == null ? null : this.sabrResolver.visitorDataOrNull(), info -> this.youtubeNow(info.uri, info.title, info.author)));
        }
        if (config.isTiktokEnabled()) {
            this.sources.add(new TikTokSourceManager());
        }
        if (config.isSoundcloudEnabled()) {
            if (config.isSoundcloudProxyEnabled()) {
                this.sources.add(new SoundCloudProxySourceManager(config.getSoundcloudProxyUrl()));
            }
            this.sources.add(new SoundCloudSourceManager());
        }
        if (config.isSpotifyEnabled() && this.spotifyBridge != null) {
            this.sources.add(new SpotifySourceManager(this.spotifyBridge, info -> this.spotifyNow(info.identifier)));
        }
        if (config.isYandexMusicEnabled()) {
            token = config.isYandexMusicOnlyBackend() ? "" : config.getYandexMusicAccessToken();
            this.registerBackendMusic(BackendMusicSourceManager.Service.YANDEX, config.getYandexMusicBackendUrl(), !token.isEmpty(), config.isYandexMusicProxyEnabled(), config.isYandexMusicOnlyBackend());
            if (!token.isEmpty()) {
                this.sources.add(new YandexMusicSourceManager(token));
            }
        }
        if (config.isVkMusicEnabled()) {
            token = config.isVkMusicOnlyBackend() ? "" : config.getVkMusicUserToken();
            this.registerBackendMusic(BackendMusicSourceManager.Service.VK, config.getVkMusicBackendUrl(), !token.isEmpty(), config.isVkMusicProxyEnabled(), config.isVkMusicOnlyBackend());
            if (!token.isEmpty()) {
                this.sources.add(new VkMusicSourceManager(token));
            }
        }
        if (config.isTwitchEnabled()) {
            this.sources.add(new TwitchSourceManager());
        }
        if (config.isHttpEnabled()) {
            this.sources.add(new ScopedHttpAudioSourceManager(new String[0]));
        } else if (config.isDiscordEnabled()) {
            this.sources.add(new ScopedHttpAudioSourceManager(DiscordSource.URL_PREFIXES));
        }
        if (config.isLocalEnabled()) {
            this.sources.add(new LocalFileSourceManager());
        }
    }

    private void registerBackendMusic(BackendMusicSourceManager.Service service, String url, boolean hasToken, boolean proxy, boolean onlyBackend) {
        if (url.isEmpty()) {
            if (onlyBackend) {
                this.plugin.getLogger().warning(service.label() + ": work-only-on-backend is on but backend-url is blank, so it plays nothing.");
            }
            return;
        }
        this.sources.add(new BackendMusicSourceManager(service, url, hasToken, proxy, this.plugin.getLogger()));
    }

    public void reloadSources() {
        BackendNodes nodes = new BackendNodes(this.plugin);
        this.backendBase = nodes.baseUrl();
        SourcesConfig.selectBackendBase(this.backendBase);
        this.registerSources();
    }

    public AudioPlayer createPlayer() {
        return new AudioPlayer();
    }

    public List<YouTubeSearch.Result> searchYoutube(String query, int limit) throws IOException, InterruptedException {
        YouTubeSearch search = this.youtubeSearch;
        if (search == null) {
            return List.of();
        }
        return search.search(query, this.sabrResolver == null ? null : this.sabrResolver.visitorDataOrNull(), limit);
    }

    public AudioItem searchSoundCloud(String query) {
        for (AudioSourceManager source : this.sources) {
            if (!(source instanceof SoundCloudSourceManager)) continue;
            SoundCloudSourceManager soundCloud = (SoundCloudSourceManager)source;
            return soundCloud.loadItem("scsearch:" + query);
        }
        return AudioItem.NONE;
    }

    public boolean hasCustomApi() {
        return this.customApiResolver != null;
    }

    public void loadItem(String resolved, AudioLoadResultHandler handler) {
        if (TrackLoader.loadBroadcast(resolved, null, null, handler)) {
            return;
        }
        if (this.interceptSpotifyCollection(resolved, handler)) {
            return;
        }
        if (this.interceptSpotify(resolved, handler)) {
            return;
        }
        if (this.isYoutubeIdentifier(resolved) && !TrackLoader.isSearch(resolved) && !resolved.contains("list=")) {
            this.loadSmart(resolved, handler);
            return;
        }
        this.loadFromSources(resolved, handler);
    }

    private void loadYoutubePlaylist(String identifier, AudioLoadResultHandler handler) {
        this.resolveExecutor.submit(() -> {
            AudioItem item = null;
            try {
                for (AudioSourceManager source : this.sources) {
                    if (!(source instanceof YouTubeSourceManager)) continue;
                    YouTubeSourceManager youtube = (YouTubeSourceManager)source;
                    item = youtube.loadItem(identifier);
                    break;
                }
            }
            catch (LoadException e) {
                handler.loadFailed(e);
                return;
            }
            catch (RuntimeException e) {
                handler.loadFailed(new LoadException("Something broke while loading this track: " + String.valueOf(e), e));
                return;
            }
            this.invokeHandler(item, handler);
        });
    }

    public boolean isMissing(String videoId) {
        Long at = videoId == null ? null : this.missingVideos.get(videoId);
        return at != null && System.currentTimeMillis() - at < 600000L;
    }

    private void loadFromSources(String identifier, AudioLoadResultHandler handler) {
        this.resolveExecutor.submit(() -> {
            AudioItem item = null;
            try {
                AudioSourceManager source;
                Iterator<AudioSourceManager> i$ = this.sources.iterator();
                while (i$.hasNext() && (item = (source = i$.next()).loadItem(identifier)) == null) {
                }
            }
            catch (LoadException e) {
                handler.loadFailed(e);
                return;
            }
            catch (RuntimeException e) {
                handler.loadFailed(new LoadException("Something broke while loading this track: " + String.valueOf(e), e));
                return;
            }
            this.invokeHandler(item, handler);
        });
    }

    private AudioTrack youtubeNow(String url, String title, String author) {
        AudioTrack direct = this.attemptDirect(url, title, author, false).track();
        if (direct != null) {
            return direct;
        }
        CustomYoutubeApiResolver api = this.customApiResolver;
        return api == null ? null : api.resolve(url);
    }

    private AudioTrack spotifyNow(String trackId) throws Exception {
        SpotifyBridge.Match match = this.spotifyBridge.resolve(trackId);
        return this.youtubeNow(match.youtubeUrl(), match.title(), match.artist());
    }

    private boolean interceptSpotifyCollection(String resolved, AudioLoadResultHandler handler) {
        String collection = SpotifyBridge.collectionOf(resolved);
        if (collection == null || this.spotifyBridge == null || !this.spotifyBridge.isUsable()) {
            return false;
        }
        if (!this.plugin.cdiscConfig().isSpotifyEnabled()) {
            return false;
        }
        this.resolveExecutor.submit(() -> {
            try {
                SpotifyBridge.Collection read = this.spotifyBridge.readCollection(collection);
                ArrayList<AudioTrack> tracks = new ArrayList<AudioTrack>();
                for (SpotifyBridge.Entry entry : read.entries()) {
                    tracks.add(new SpotifyEntryTrack(entry, info -> this.spotifyNow(info.identifier)));
                }
                handler.playlistLoaded(new AudioPlaylist(read.name(), tracks, null, false));
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            catch (Exception e) {
                handler.loadFailed(new LoadException("Could not read the Spotify " + collection + ": " + e.getMessage(), e));
            }
        });
        return true;
    }

    public String resolvePlaylistQuery(String query) {
        String list;
        String q = query == null ? "" : query.trim();
        String string = list = q.contains("youtube.com") || q.contains("youtu.be") ? this.queryParam(q, "list") : null;
        if (list == null || list.isEmpty()) {
            return this.resolveQuery(query);
        }
        String video = this.normalizeYoutubeUrl(q);
        return video.contains("watch?v=") ? video + "&list=" + list : "https://www.youtube.com/playlist?list=" + list;
    }

    public void loadForDisc(String resolved, AudioLoadResultHandler handler) {
        String trackId = SpotifyBridge.trackIdOf(resolved);
        if (trackId == null || this.spotifyBridge == null || !this.spotifyBridge.isUsable()) {
            this.loadItem(resolved, handler);
            return;
        }
        this.resolveExecutor.submit(() -> {
            SpotifyBridge.Entry entry;
            try {
                entry = this.spotifyBridge.entry(trackId);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            catch (Exception e) {
                this.loadItem(resolved, handler);
                return;
            }
            handler.trackLoaded(new SpotifyEntryTrack(entry, info -> this.spotifyNow(info.identifier)));
            try {
                this.spotifyBridge.resolve(trackId);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            catch (Exception e) {
                Bukkit.getLogger().warning("[CDisc] \"" + entry.title() + "\" has no match on YouTube yet (" + e.getMessage() + "); the disc will look again when it plays.");
            }
        });
    }

    private boolean interceptSpotify(String resolved, AudioLoadResultHandler handler) {
        String trackId = SpotifyBridge.trackIdOf(resolved);
        if (trackId == null || this.spotifyBridge == null || !this.spotifyBridge.isUsable()) {
            return false;
        }
        this.resolveExecutor.submit(() -> this.resolveSpotify(trackId, resolved, handler));
        return true;
    }

    public void load(String resolved, String musicFetch, String discTitle, String discAuthor, AudioLoadResultHandler handler) {
        String youtube;
        if (TrackLoader.loadBroadcast(resolved, discTitle, discAuthor, handler)) {
            return;
        }
        String string = youtube = "backend".equals(musicFetch) ? this.youtubeUrlOf(resolved) : resolved;
        if (youtube.equals(resolved)) {
            this.loadSmart(resolved, handler);
        } else {
            this.loadSmart(youtube, handler, discTitle, discAuthor);
        }
    }

    private static boolean loadBroadcast(String resolved, String title, String author, AudioLoadResultHandler handler) {
        if (!BroadcastTrack.isAddress(resolved)) {
            return false;
        }
        handler.trackLoaded(new BroadcastTrack(resolved.trim(), title, author));
        return true;
    }

    private void loadSmart(String resolved, AudioLoadResultHandler handler) {
        this.loadSmart(resolved, handler, null, null);
    }

    private void loadSmart(String resolved, AudioLoadResultHandler handler, String preferredTitle, String preferredAuthor) {
        Route known;
        if (this.interceptSpotifyCollection(resolved, handler)) {
            return;
        }
        if (this.interceptSpotify(resolved, handler)) {
            return;
        }
        if (!this.isYoutubeIdentifier(resolved)) {
            this.loadFromSources(resolved, handler);
            return;
        }
        if (this.sabrResolver == null) {
            this.loadViaBackend(resolved, handler);
            return;
        }
        String videoId = SabrResolver.videoIdOf(resolved);
        if (videoId == null && !resolved.startsWith("ytsearch:")) {
            this.loadYoutubePlaylist(resolved, handler);
            return;
        }
        Route route = known = videoId == null ? null : this.route(videoId);
        if (videoId != null && this.preferBackend.contains(videoId)) {
            this.loadViaBackend(resolved, handler);
            return;
        }
        if (this.customApiResolver != null && known != null && Boolean.FALSE.equals(known.allowedHere())) {
            Bukkit.getLogger().info("[CDisc] This one is not offered in " + this.sabrResolver.region() + "; going straight to the backend.");
            this.loadViaBackend(resolved, handler);
            return;
        }
        if (this.customApiResolver != null && System.currentTimeMillis() < this.directPausedUntil) {
            this.loadViaBackend(resolved, handler);
            return;
        }
        ((CompletableFuture)CompletableFuture.supplyAsync(() -> this.attemptDirect(resolved, preferredTitle, preferredAuthor, preferredTitle != null), this.resolveExecutor).exceptionally(ex -> Direct.NOTHING)).whenComplete((direct, ex) -> {
            Direct answer;
            Direct direct2 = answer = direct == null ? Direct.NOTHING : direct;
            if (answer.track() != null) {
                this.directMisses.set(0);
                this.switchedSinceSuccess = false;
            }
            if (answer.addressRefused()) {
                this.noteDirectMiss();
            }
            if (answer.track() != null) {
                this.setTrackSourceMetadata(answer.track(), TrackLoader.directLabel(answer.track()));
                this.announce(answer.track());
                this.invokeHandler(answer.track(), handler);
                return;
            }
            if (answer.ageRestricted()) {
                this.loadAgeRestricted(resolved, handler);
                return;
            }
            if (answer.missing()) {
                Bukkit.getLogger().info("[CDisc] YouTube has no video " + videoId + "; nothing to play.");
                if (this.missingVideos.size() > 256) {
                    this.missingVideos.clear();
                }
                this.missingVideos.put(videoId, System.currentTimeMillis());
                handler.noMatches();
                return;
            }
            Bukkit.getLogger().info("[CDisc] YouTube would not hand this track over directly; asking the backend.");
            this.loadViaBackend(resolved, handler);
        });
    }

    private void noteDirectMiss() {
        boolean firstSwitch;
        if (this.directMisses.incrementAndGet() < 3) {
            return;
        }
        this.directMisses.set(0);
        boolean bl = firstSwitch = !this.switchedSinceSuccess;
        if (IpFamily.flip(this.plugin.getLogger())) {
            this.switchedSinceSuccess = true;
            if (firstSwitch) {
                return;
            }
        }
        if (this.customApiResolver == null) {
            return;
        }
        this.directPausedUntil = System.currentTimeMillis() + 600000L;
        Bukkit.getLogger().info("[CDisc] YouTube refused this server's direct reads 3 times in a row; playing YouTube through the backend for the next 10 minutes.");
    }

    private void resolveSpotify(String trackId, String original, AudioLoadResultHandler handler) {
        try {
            SpotifyBridge.Match match = this.spotifyBridge.resolve(trackId);
            Bukkit.getLogger().info("[CDisc] Spotify: \"" + match.title() + "\" by " + match.artist() + " matched by " + match.matchedBy() + " to " + match.youtubeUrl());
            this.loadSmart(match.youtubeUrl(), handler, match.title(), match.artist());
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        catch (Exception e) {
            Bukkit.getLogger().warning("[CDisc] Could not match this Spotify track to a YouTube video (" + e.getMessage() + "); falling back to the registered sources.");
            this.loadFromSources(original, handler);
        }
    }

    private void loadViaBackend(String resolved, AudioLoadResultHandler handler) {
        this.loadViaBackend(resolved, handler, false);
    }

    private void loadViaBackend(String resolved, AudioLoadResultHandler handler, boolean backendAlreadyTried) {
        this.resolveExecutor.submit(() -> {
            try {
                this.askBackend(resolved, handler, backendAlreadyTried);
            }
            catch (RuntimeException e) {
                handler.loadFailed(new LoadException("Something broke while loading this track: " + String.valueOf(e), e));
            }
        });
    }

    private void askBackend(String resolved, AudioLoadResultHandler handler, boolean backendAlreadyTried) {
        AudioTrack replacement;
        AudioTrack backend = null;
        if (this.customApiResolver != null && !backendAlreadyTried) {
            try {
                backend = this.customApiResolver.resolve(resolved);
            }
            catch (Exception e) {
                backend = null;
            }
        }
        if (backend != null) {
            this.setTrackSourceMetadata(backend, "Custom API (Backend)");
            this.announce(backend);
            this.invokeHandler(backend, handler);
            return;
        }
        String videoId = SabrResolver.videoIdOf(resolved);
        AudioTrack audioTrack = replacement = videoId == null ? null : this.substitute(videoId);
        if (replacement != null) {
            this.setTrackSourceMetadata(replacement, TrackLoader.directLabel(replacement));
            this.invokeHandler(replacement, handler);
            return;
        }
        Bukkit.getLogger().severe("[CDisc] No source could load this track.");
        handler.noMatches();
    }

    private static String directLabel(AudioTrack track) {
        if (track instanceof SabrAudioTrack) {
            return "YouTube SABR";
        }
        String source = track.getSourceManager().getSourceName();
        if ("youtube-account".equals(source)) {
            return "YouTube direct (TV, linked account)";
        }
        return "youtube-embedded".equals(source) ? "YouTube direct (embedded player)" : "YouTube direct (VISIONOS)";
    }

    private void announce(AudioTrack track) {
        if (!this.plugin.cdiscConfig().isDebug()) {
            return;
        }
        Bukkit.getLogger().info("[CDisc] \"" + track.getInfo().title + "\" via " + String.valueOf(track.getUserData()) + ".");
    }

    private void invokeHandler(AudioItem item, AudioLoadResultHandler handler) {
        if (item instanceof AudioTrack) {
            AudioTrack track = (AudioTrack)item;
            handler.trackLoaded(track);
        } else if (item instanceof AudioPlaylist) {
            AudioPlaylist playlist = (AudioPlaylist)item;
            handler.playlistLoaded(playlist);
        } else {
            handler.noMatches();
        }
    }

    private void setTrackSourceMetadata(AudioItem item, String sourceName) {
        if (item instanceof AudioTrack) {
            AudioTrack track = (AudioTrack)item;
            track.setUserData(sourceName);
        } else if (item instanceof AudioPlaylist) {
            AudioPlaylist playlist = (AudioPlaylist)item;
            for (AudioTrack track : playlist.getTracks()) {
                track.setUserData(sourceName);
            }
        }
    }

    public boolean hasNextSource(AudioTrack failed, String resolved) {
        return this.customApiResolver != null && !"Custom API (Backend)".equals(failed.getUserData()) && this.isYoutubeIdentifier(this.youtubeUrlOf(resolved));
    }

    public void nextSourceAsync(AudioTrack failed, String resolved, Consumer<AudioTrack> callback) {
        String url = this.youtubeUrlOf(resolved);
        this.resolveExecutor.submit(() -> {
            AudioTrack track = null;
            try {
                CustomYoutubeApiResolver api = this.customApiResolver;
                if (api != null) {
                    track = api.resolve(url);
                }
            }
            catch (Exception e) {
                Bukkit.getLogger().warning("[CDisc] The backend had no replacement: " + e.getMessage());
            }
            if (track != null) {
                Bukkit.getLogger().info("[CDisc] Found a replacement: going through the backend.");
                this.setTrackSourceMetadata(track, "Custom API (Backend)");
            }
            callback.accept(track);
        });
    }

    private String youtubeUrlOf(String resolved) {
        String videoId = this.backendForAgeGate().extractIdFromOwnStreamUrl(resolved);
        return videoId == null ? resolved : "https://www.youtube.com/watch?v=" + videoId;
    }

    public String backendDownloadUrlFor(String identifier) {
        String videoId = SabrResolver.videoIdOf(identifier);
        return videoId == null ? null : this.backendForAgeGate().proxyStreamUrlFor(videoId);
    }

    public static boolean isPreviewOnly(AudioTrack track) {
        if (track == null || track.getSourceManager() == null) {
            return false;
        }
        String identifier = track.getInfo().identifier;
        return "soundcloud".equals(track.getSourceManager().getSourceName()) && identifier != null && identifier.contains("/preview/");
    }

    public static boolean isSearch(String resolved) {
        int colon = resolved.indexOf(58);
        return colon > 0 && resolved.substring(0, colon).endsWith("search");
    }

    public static boolean spotifySearchable(Config config) {
        return !config.isYoutubeEnabled() || config.isSpotifyEnabled() && !config.getSpotifyClientId().isEmpty() && !config.getSpotifyClientSecret().isEmpty();
    }

    public static String sourceIdOf(String query) {
        String q;
        String string = q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.startsWith("sc:")) {
            return "soundcloud";
        }
        if (q.startsWith("sp:")) {
            return "spotify";
        }
        if (q.startsWith("ym:")) {
            return "yandex-music";
        }
        if (q.startsWith("vk:")) {
            return "vk-music";
        }
        if (q.startsWith("tt:")) {
            return "tiktok";
        }
        if (LocalMusicLibrary.isLocalQuery(q)) {
            return "local";
        }
        return "youtube";
    }

    public boolean isYoutubeIdentifier(String identifier) {
        return identifier.startsWith("ytsearch:") || identifier.contains("youtube.com") || identifier.contains("youtu.be");
    }

    public boolean hasAlternative() {
        return this.hasCustomApi() || this.sabrResolver != null;
    }

    private InnerTubePlayer.ClientIdentity sabrIdentity() {
        Config config = this.plugin.cdiscConfig();
        return InnerTubePlayer.ClientIdentity.web(config.getYoutubeWebClientVersion(), WEB_USER_AGENT, config.getPOtoken(), config.getVisitorData(), null, config.getYoutubeSignatureTimestamp());
    }

    public AudioTrack resolveViaSabr(String identifier, String discTitle, String discAuthor) {
        return this.resolveViaSabr(identifier, discTitle, discAuthor, false);
    }

    public AudioTrack resolveViaSabr(String identifier, String discTitle, String discAuthor, boolean namesWin) {
        return this.attemptDirect(identifier, discTitle, discAuthor, namesWin).track();
    }

    private Direct attemptDirect(String identifier, String discTitle, String discAuthor, boolean namesWin) {
        return this.attemptDirect(identifier, discTitle, discAuthor, namesWin, true);
    }

    private Direct attemptDirect(String identifier, String discTitle, String discAuthor, boolean namesWin, boolean mayReupload) {
        AudioTrack again;
        Route known;
        if (this.sabrResolver == null) {
            return Direct.NOTHING;
        }
        String videoId = SabrResolver.videoIdOf(identifier);
        Route route = known = videoId == null ? null : this.route(videoId);
        if (mayReupload && known != null && REUPLOAD_PLAN.equals(known.plan()) && (again = this.reupload(videoId, discTitle, discAuthor)) != null) {
            return new Direct(again, false);
        }
        try {
            AudioTrack track = this.sabrResolver.resolve(identifier, discTitle, discAuthor, namesWin, known == null ? null : known.plan());
            return new Direct(track, false, track == null);
        }
        catch (Exception e) {
            PlaybackRefused refused;
            PlaybackRefused refused2;
            if (TrackLoader.looksAgeRestricted(e.getMessage())) {
                PlaybackRefused r;
                if (!mayReupload) {
                    return new Direct(null, true);
                }
                PlaybackRefused refused3 = e instanceof PlaybackRefused ? (r = (PlaybackRefused)e) : null;
                AudioTrack other = this.reupload(videoId, TrackLoader.isBlank(discTitle) && refused3 != null ? refused3.title() : discTitle, TrackLoader.isBlank(discAuthor) && refused3 != null ? refused3.author() : discAuthor);
                if (other != null) {
                    return new Direct(other, false);
                }
                Bukkit.getLogger().info("[CDisc] YouTube wants an account for this one (age-restricted); going through the backend.");
                return new Direct(null, true);
            }
            if (e instanceof PlaybackRefused && (refused2 = (PlaybackRefused)e).regional()) {
                this.blockedByRegion.put(refused2.videoId(), new Blocked(refused2.title(), refused2.author()));
            }
            if (TrackLoader.looksRefused(e.getMessage())) {
                this.markBlocked(SabrResolver.videoIdOf(identifier));
            }
            if (e instanceof PlaybackRefused && (refused2 = (PlaybackRefused)e).missing()) {
                return new Direct(null, false, false, true);
            }
            Bukkit.getLogger().warning("[CDisc] The direct read could not serve the track: " + e.getMessage());
            String accountSaid = this.sabrResolver.takeAccountProblem();
            if (accountSaid != null) {
                Bukkit.getLogger().warning("[CDisc] The linked YouTube account couldn't play it either, " + accountSaid);
            }
            boolean addressRefused = !(e instanceof PlaybackRefused) || (refused = (PlaybackRefused)e).botCheck();
            return new Direct(null, false, addressRefused);
        }
    }

    private static boolean looksRefused(String message) {
        if (message == null || !message.contains("will not play")) {
            return false;
        }
        String said = message.toUpperCase(Locale.ROOT);
        if (said.contains("NOT A BOT")) {
            return false;
        }
        return said.contains("UNPLAYABLE") || said.contains("LOGIN_REQUIRED") || said.contains("ERROR") || said.contains("CONTENT_CHECK_REQUIRED");
    }

    private static boolean looksAgeRestricted(String message) {
        if (message == null) {
            return false;
        }
        String said = message.toUpperCase(Locale.ROOT);
        return said.contains("AGE_VERIFICATION_REQUIRED") || said.contains("AGE_CHECK_REQUIRED") || said.contains("CONFIRM YOUR AGE") || said.contains("AGE-RESTRICTED") || said.contains("LOGIN_REQUIRED") && said.contains("AGE");
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private CustomYoutubeApiResolver backendForAgeGate() {
        if (this.customApiResolver != null) {
            return this.customApiResolver;
        }
        CustomYoutubeApiResolver made = this.ageGateApi;
        if (made != null) {
            return made;
        }
        TrackLoader trackLoader = this;
        synchronized (trackLoader) {
            if (this.ageGateApi == null) {
                this.ageGateApi = new CustomYoutubeApiResolver(this.backendBase, this.plugin.cdiscConfig().isYoutubeProxyEnabled());
            }
            return this.ageGateApi;
        }
    }

    private void loadAgeRestricted(String resolved, AudioLoadResultHandler handler) {
        CustomYoutubeApiResolver backend = this.backendForAgeGate();
        this.resolveExecutor.submit(() -> {
            AudioTrack track = null;
            try {
                track = backend.resolve(resolved);
            }
            catch (Exception e) {
                Bukkit.getLogger().warning("[CDisc] The backend could not serve the age-restricted track: " + e.getMessage());
            }
            if (track != null) {
                this.setTrackSourceMetadata(track, "Custom API (Backend)");
                this.invokeHandler(track, handler);
                return;
            }
            Bukkit.getLogger().warning("[CDisc] The backend had nothing for this age-restricted track either.");
            this.loadViaBackend(resolved, handler, true);
        });
    }

    public String resolveQuery(String query) {
        if (query == null || query.isBlank()) {
            return null;
        }
        String q = query.trim();
        if (BroadcastTrack.isAddress(q)) {
            return q;
        }
        if (LocalMusicLibrary.isLocalQuery(q)) {
            return this.plugin.getLocalMusic().resolveToPath(q);
        }
        if (q.startsWith("yt:")) {
            return "ytsearch:" + q.substring(3);
        }
        if (q.startsWith("sc:")) {
            return "scsearch:" + q.substring(3);
        }
        if (q.startsWith("sp:")) {
            return TrackLoader.spotifySearchable(this.plugin.cdiscConfig()) ? "spsearch:" + q.substring(3) : "ytsearch:" + q.substring(3);
        }
        if (q.startsWith("ym:")) {
            return "ymsearch:" + q.substring(3);
        }
        if (q.startsWith("vk:")) {
            return "vksearch:" + q.substring(3);
        }
        if (q.startsWith("tt:")) {
            String rest = q.substring(3).trim();
            return rest.matches("\\d{15,21}") || rest.startsWith("http") ? rest : "ttsearch:" + rest;
        }
        if (q.startsWith("http")) {
            String twitch = this.twitchChannelUrl(q);
            if (twitch != null) {
                return twitch;
            }
            return this.normalizeYoutubeUrl(q);
        }
        return "ytsearch:" + q;
    }

    private String twitchChannelUrl(String url) {
        if (!this.plugin.cdiscConfig().isTwitchEnabled()) {
            return null;
        }
        Matcher m = TWITCH_URL.matcher(url.trim());
        if (!m.matches()) {
            return null;
        }
        return "https://www.twitch.tv/" + m.group(1);
    }

    public String twitchChannelOf(String query) {
        if (query == null) {
            return null;
        }
        Matcher m = TWITCH_URL.matcher(query.trim());
        return m.matches() ? m.group(1) : null;
    }

    public String discordTitleOf(String query) {
        if (!this.plugin.cdiscConfig().isDiscordEnabled()) {
            return null;
        }
        if (Bukkit.isPrimaryThread()) {
            return DiscordSource.titleOf(query);
        }
        return DiscordSource.bestTitleOf(query);
    }

    private String normalizeYoutubeUrl(String url) {
        if (!url.contains("youtube.com") && !url.contains("youtu.be")) {
            return url;
        }
        int shortIdx = url.indexOf("youtu.be/");
        if (shortIdx >= 0) {
            String id = url.substring(shortIdx + "youtu.be/".length());
            int cut = this.indexOfAny(id, '?', '&', '/');
            if (cut >= 0) {
                id = id.substring(0, cut);
            }
            return id.isEmpty() ? url : "https://www.youtube.com/watch?v=" + id;
        }
        String videoId = this.queryParam(url, "v");
        if (videoId != null && !videoId.isEmpty()) {
            return "https://www.youtube.com/watch?v=" + videoId;
        }
        return url;
    }

    private String queryParam(String url, String key) {
        int q = url.indexOf(63);
        if (q < 0) {
            return null;
        }
        for (String pair : url.substring(q + 1).split("&")) {
            int eq = pair.indexOf(61);
            if (eq <= 0 || !pair.substring(0, eq).equals(key)) continue;
            return pair.substring(eq + 1);
        }
        return null;
    }

    private int indexOfAny(String s, char ... chars) {
        int best = -1;
        for (char c : chars) {
            int i = s.indexOf(c);
            if (i < 0 || best >= 0 && i >= best) continue;
            best = i;
        }
        return best;
    }

    public void shutdown() {
        CustomYoutubeApiResolver aged;
        this.resolveExecutor.shutdownNow();
        this.sources.forEach(AudioSourceManager::shutdown);
        if (this.customApiResolver != null) {
            this.customApiResolver.shutdown();
        }
        if ((aged = this.ageGateApi) != null && aged != this.customApiResolver) {
            aged.shutdown();
        }
    }

    public record Route(String contentType, long lengthMs, boolean live, Boolean allowedHere, long at, String plan) {
    }

    public record Direct(AudioTrack track, boolean ageRestricted, boolean addressRefused, boolean missing) {
        static final Direct NOTHING = new Direct(null, false);

        Direct(AudioTrack track, boolean ageRestricted, boolean addressRefused) {
            this(track, ageRestricted, addressRefused, false);
        }

        Direct(AudioTrack track, boolean ageRestricted) {
            this(track, ageRestricted, false);
        }
    }

    private record Blocked(String title, String author) {
    }
}

