/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.youtube;

import dev.valkdz.cdisc.audio.player.AudioSourceManager;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.AudioTrackInfo;
import dev.valkdz.cdisc.audio.player.Http;
import dev.valkdz.cdisc.audio.source.youtube.DirectAudioTrack;
import dev.valkdz.cdisc.audio.source.youtube.EmbeddedPlayer;
import dev.valkdz.cdisc.audio.source.youtube.InnerTubePlayer;
import dev.valkdz.cdisc.audio.source.youtube.LiveAudioTrack;
import dev.valkdz.cdisc.audio.source.youtube.PlaybackRefused;
import dev.valkdz.cdisc.audio.source.youtube.RemoteCipher;
import dev.valkdz.cdisc.audio.source.youtube.SabrAudioTrack;
import dev.valkdz.cdisc.audio.source.youtube.SabrInputStream;
import dev.valkdz.cdisc.audio.source.youtube.SabrMessages;
import dev.valkdz.cdisc.audio.source.youtube.SabrSeekableInputStream;
import dev.valkdz.cdisc.audio.source.youtube.SabrSourceManager;
import dev.valkdz.cdisc.audio.source.youtube.VisitorRenewal;
import dev.valkdz.cdisc.audio.source.youtube.YoutubeAccount;
import dev.valkdz.cdisc.audio.source.youtube.YoutubeCipher;
import dev.valkdz.cdisc.util.Json;
import dev.valkdz.cdisc.util.NetProxy;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SabrResolver {
    private static final Pattern VIDEO_ID = Pattern.compile("(?:youtube\\.com/(?:watch\\?(?:.*&)?v=|shorts/|embed/|live/)|youtu\\.be/)([A-Za-z0-9_-]{11})");
    private static final Pattern BARE_ID = Pattern.compile("^[A-Za-z0-9_-]{11}$");
    private final HttpClient http;
    private final boolean sabr;
    public static final String VISION_SOURCE = "youtube-visionos";
    public static final String EMBEDDED_SOURCE = "youtube-embedded";
    public static final String ACCOUNT_SOURCE = "youtube-account";
    private static final int SESSION_ATTEMPTS = 3;
    private final Map<String, Plan> plans = new ConcurrentHashMap<String, Plan>();
    private final SabrSourceManager sourceManager = new SabrSourceManager();
    private final SabrSourceManager visionSource = new SabrSourceManager("youtube-visionos");
    private final SabrSourceManager embeddedSource = new SabrSourceManager("youtube-embedded");
    private final SabrSourceManager accountSource = new SabrSourceManager("youtube-account");
    private final YoutubeCipher ownCipher;
    private final EmbeddedPlayer embedded;
    private final Supplier<InnerTubePlayer.ClientIdentity> identity;
    private final YoutubeAccount account;
    private final RemoteCipher remoteCipher;
    private static final long VISITOR_DATA_TTL_MS = 3600000L;
    private static final long VISITOR_RENEW_AHEAD_MS = 300000L;
    private final AtomicBoolean renewing = new AtomicBoolean();
    private String mintedVisitorData;
    private long mintedVisitorDataUntil;
    private volatile String verifiedVisitor;
    private static final long ACCOUNT_FIRST_MS = 600000L;
    private static final long AD_WAIT_CAP_MS = 30000L;
    private static final long AD_WAIT_MARGIN_MS = 1000L;
    private volatile long accountFirstUntil;
    private volatile String accountProblem;
    private volatile String region;

    public SabrResolver(Supplier<InnerTubePlayer.ClientIdentity> identity, String remoteCipherUrl, String remoteCipherPassword, boolean sabr, YoutubeAccount account) {
        this.identity = identity;
        this.sabr = sabr;
        this.account = account;
        this.remoteCipher = SabrResolver.isBlank(remoteCipherUrl) ? null : new RemoteCipher(remoteCipherUrl, remoteCipherPassword);
        this.http = NetProxy.apply(HttpClient.newBuilder()).connectTimeout(Duration.ofSeconds(10L)).followRedirects(HttpClient.Redirect.NEVER).build();
        HttpClient pages = NetProxy.apply(HttpClient.newBuilder()).connectTimeout(Duration.ofSeconds(10L)).followRedirects(HttpClient.Redirect.NORMAL).build();
        this.ownCipher = new YoutubeCipher(pages);
        this.embedded = new EmbeddedPlayer(pages, this.ownCipher);
    }

    public static String videoIdOf(String identifier) {
        if (identifier == null) {
            return null;
        }
        if (BARE_ID.matcher(identifier).matches()) {
            return identifier;
        }
        Matcher matcher = VIDEO_ID.matcher(identifier);
        return matcher.find() ? matcher.group(1) : null;
    }

    public AudioTrack resolve(String identifier, String discTitle, String discAuthor) throws IOException {
        return this.resolve(identifier, discTitle, discAuthor, false);
    }

    public AudioTrack resolve(String identifier, String discTitle, String discAuthor, boolean namesWin) throws IOException {
        return this.resolve(identifier, discTitle, discAuthor, namesWin, null);
    }

    public String planOf(String videoId) {
        Plan plan = videoId == null ? null : this.plans.get(videoId);
        return plan == null ? null : plan.key();
    }

    public AudioTrack resolve(String identifier, String discTitle, String discAuthor, boolean namesWin, String planKey) throws IOException {
        AudioTrack direct;
        CompletableFuture<InnerTubePlayer.PlayerResponse> names;
        AudioTrack viaAccount;
        boolean accountTried;
        String videoId = SabrResolver.videoIdOf(identifier);
        if (videoId == null) {
            return null;
        }
        Plan plan = Plan.of(planKey);
        boolean bl = accountTried = (plan == Plan.ACCOUNT || System.currentTimeMillis() < this.accountFirstUntil) && this.accountUsable();
        if (accountTried && (viaAccount = this.resolveAccount(videoId, discTitle, discAuthor, namesWin, plan != Plan.ACCOUNT, names = SabrResolver.isBlank(discTitle) || SabrResolver.isBlank(discAuthor) ? CompletableFuture.supplyAsync(() -> this.visionAnswer(videoId)) : null)) != null) {
            return viaAccount;
        }
        if (plan == Plan.EMBED_ONLY) {
            AudioTrack fromEmbed = this.resolveEmbedded(videoId, discTitle, discAuthor, namesWin);
            if (fromEmbed != null) {
                this.plans.put(videoId, Plan.EMBED_ONLY);
            }
            return fromEmbed;
        }
        PlaybackRefused refused = null;
        try {
            direct = this.resolveDirect(videoId, discTitle, discAuthor, namesWin);
        }
        catch (PlaybackRefused e) {
            refused = e;
            direct = null;
        }
        if (direct != null) {
            return direct;
        }
        if (!accountTried && refused != null && (refused.needsAccount() || refused.botCheck()) && this.accountUsable()) {
            AudioTrack viaAccount2 = this.resolveAccount(videoId, SabrResolver.pick(discTitle, refused.title(), null), SabrResolver.pick(discAuthor, refused.author(), null), namesWin, true, null);
            if (viaAccount2 != null && refused.botCheck()) {
                this.accountFirstUntil = System.currentTimeMillis() + 600000L;
            }
            if (viaAccount2 != null) {
                return viaAccount2;
            }
        }
        if (!(plan == Plan.VISION_ONLY || refused != null && refused.regional())) {
            try {
                AudioTrack fromEmbed = this.resolveEmbedded(videoId, discTitle, discAuthor, namesWin);
                if (fromEmbed != null) {
                    this.plans.put(videoId, refused != null ? Plan.EMBED_ONLY : Plan.VISION_THEN_EMBED);
                    return fromEmbed;
                }
            }
            catch (PlaybackRefused e) {
                if (refused == null) {
                    refused = e;
                }
            }
            catch (Exception e) {
                // empty catch block
            }
        }
        if (!this.sabr) {
            if (refused != null) {
                throw refused;
            }
            return null;
        }
        InnerTubePlayer.PlayerResponse response = new InnerTubePlayer(this.http, this.identity.get()).fetch(videoId);
        if (!response.isPlayable()) {
            throw refused != null && refused.regional() ? refused : new PlaybackRefused(videoId, response);
        }
        if (response.live()) {
            return this.liveTrack(videoId, response, this.identity, this.sourceManager, discTitle, discAuthor, namesWin);
        }
        if (SabrResolver.isBlank(response.serverAbrStreamingUrl()) || response.ustreamerConfig() == null) {
            return null;
        }
        Optional<InnerTubePlayer.AudioFormat> best = response.bestAudio();
        if (best.isEmpty()) {
            return null;
        }
        InnerTubePlayer.AudioFormat format = best.get();
        long durationMs = response.durationMs() > 0L ? response.durationMs() : format.durationMs();
        AudioTrackInfo info = this.trackInfo(videoId, response, discTitle, discAuthor, durationMs, namesWin);
        return new SabrAudioTrack(info, this.sourceManager, format.mimeType(), this.opener(response, format, durationMs));
    }

    private AudioTrack resolveDirect(String videoId, String discTitle, String discAuthor, boolean namesWin) throws PlaybackRefused {
        for (int attempt = 0; attempt < 3; ++attempt) {
            InnerTubePlayer.PlayerResponse response;
            String visitor;
            try {
                visitor = this.visitorData();
                response = new InnerTubePlayer(this.http, InnerTubePlayer.ClientIdentity.visionOs(visitor)).fetch(videoId);
            }
            catch (Exception e) {
                return null;
            }
            if (!response.isPlayable()) {
                throw new PlaybackRefused(videoId, response);
            }
            try {
                boolean verified;
                if (response.live()) {
                    this.plans.put(videoId, Plan.VISION_ONLY);
                    return this.liveTrack(videoId, response, this::visionIdentity, this.visionSource, discTitle, discAuthor, namesWin);
                }
                Optional<InnerTubePlayer.AudioFormat> best = response.bestAudio();
                if (best.isEmpty() || !best.get().hasDirectUrl()) {
                    return null;
                }
                InnerTubePlayer.AudioFormat format = best.get();
                String url = this.descramble(format.directUrl(), format);
                boolean bl = verified = visitor != null && visitor.equals(this.verifiedVisitor);
                if (verified || this.servesMiddle(url, format.contentLength())) {
                    if (visitor != null) {
                        this.verifiedVisitor = visitor;
                    }
                    this.plans.put(videoId, response.playableInEmbed() ? Plan.VISION_THEN_EMBED : Plan.VISION_ONLY);
                    long durationMs = response.durationMs() > 0L ? response.durationMs() : format.durationMs();
                    return new DirectAudioTrack(this.trackInfo(videoId, response, discTitle, discAuthor, durationMs, namesWin), this.visionSource, url, format.mimeType(), format.contentLength(), () -> this.freshVisionUrl(videoId, format.itag()));
                }
                this.forgetVisitor();
                continue;
            }
            catch (Exception e) {
                return null;
            }
        }
        return null;
    }

    private String freshVisionUrl(String videoId, int itag) throws IOException {
        this.forgetVisitor();
        InnerTubePlayer.PlayerResponse response = new InnerTubePlayer(this.http, InnerTubePlayer.ClientIdentity.visionOs(this.visitorDataOrNull())).fetch(videoId);
        for (InnerTubePlayer.AudioFormat format : response.audioFormats()) {
            if (format.itag() != itag || !format.hasDirectUrl()) continue;
            return this.descramble(format.directUrl(), format);
        }
        throw new IOException("YouTube no longer offers format " + itag + " of " + videoId);
    }

    private AudioTrack resolveEmbedded(String videoId, String discTitle, String discAuthor, boolean namesWin) throws IOException {
        EmbeddedPlayer.Answer answer = this.embedded.fetch(videoId);
        InnerTubePlayer.PlayerResponse response = answer.response();
        if (!response.isPlayable()) {
            throw new PlaybackRefused(videoId, response);
        }
        if (response.live()) {
            return null;
        }
        Optional<InnerTubePlayer.AudioFormat> best = SabrResolver.bestLinked(answer);
        if (best.isEmpty()) {
            return null;
        }
        InnerTubePlayer.AudioFormat format = best.get();
        String url = answer.urlOf(format, this.ownCipher);
        if (url == null || !this.servesMiddle(url, format.contentLength())) {
            return null;
        }
        long durationMs = response.durationMs() > 0L ? response.durationMs() : format.durationMs();
        return new DirectAudioTrack(this.trackInfo(videoId, response, discTitle, discAuthor, durationMs, namesWin), this.embeddedSource, url, format.mimeType(), format.contentLength(), () -> this.freshEmbeddedUrl(videoId, format.itag()));
    }

    private String freshEmbeddedUrl(String videoId, int itag) throws IOException {
        EmbeddedPlayer.Answer answer = this.embedded.fetch(videoId);
        for (InnerTubePlayer.AudioFormat format : answer.response().audioFormats()) {
            String url;
            if (format.itag() != itag || (url = answer.urlOf(format, this.ownCipher)) == null) continue;
            return url;
        }
        throw new IOException("the embedded player no longer offers format " + itag + " of " + videoId);
    }

    private static Optional<InnerTubePlayer.AudioFormat> bestLinked(EmbeddedPlayer.Answer answer) {
        return answer.response().audioFormats().stream().filter(format -> format.hasDirectUrl() || answer.ciphers().containsKey(format.itag())).max(Comparator.comparing(InnerTubePlayer.AudioFormat::mainTrack).thenComparing(InnerTubePlayer.AudioFormat::isOpus).thenComparingInt(InnerTubePlayer.AudioFormat::bitrate));
    }

    private boolean accountUsable() {
        return this.account != null && this.account.usable();
    }

    private AccountAnswer askAccount(String videoId, int variant, boolean withPreview) throws IOException {
        String playerId = this.ownCipher.currentPlayerId();
        InnerTubePlayer player = new InnerTubePlayer(this.http, this.account.identity(this.accountStamp(playerId), variant));
        CompletableFuture<Object> previewed = withPreview ? CompletableFuture.supplyAsync(() -> {
            try {
                return player.fetchJson(videoId, true);
            }
            catch (IOException e) {
                return null;
            }
        }) : CompletableFuture.completedFuture(null);
        Json root = player.fetchJson(videoId, false);
        long usableAt = System.currentTimeMillis() + SabrResolver.adWaitMs(root);
        Json preview = previewed.join();
        return new AccountAnswer(EmbeddedPlayer.answerOf(root, playerId), usableAt, preview == null ? null : EmbeddedPlayer.answerOf(preview, playerId));
    }

    private static void sitUntil(long usableAt) throws IOException {
        long left = usableAt - System.currentTimeMillis();
        if (left <= 0L) {
            return;
        }
        try {
            Thread.sleep(left);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while waiting out a pre-roll", e);
        }
    }

    private String previewUrl(EmbeddedPlayer.Answer preview, InnerTubePlayer.AudioFormat format) {
        if (preview == null) {
            return null;
        }
        for (InnerTubePlayer.AudioFormat twin : preview.response().audioFormats()) {
            if (twin.itag() != format.itag() || twin.contentLength() != format.contentLength() || twin.lastModified() != format.lastModified()) continue;
            try {
                return this.accountUrl(preview, twin);
            }
            catch (IOException e) {
                return null;
            }
        }
        return null;
    }

    private static long adWaitMs(Json root) {
        long waitMs = 0L;
        for (Json placement : root.path("adPlacements")) {
            Json renderer = placement.path("adPlacementRenderer");
            String kind = renderer.path("config").path("adPlacementConfig").path("kind").asText(null);
            Json ad = renderer.path("renderer").path("instreamVideoAdRenderer");
            if (!"AD_PLACEMENT_KIND_START".equals(kind) || ad.isMissingNode()) continue;
            long skip = ad.path("skipOffsetMilliseconds").asLong(-1L);
            waitMs += skip >= 0L ? skip : SabrResolver.adLengthSeconds(ad.path("playerVars").asText("")) * 1000L;
        }
        return waitMs <= 0L ? 0L : Math.min(waitMs, 30000L) + 1000L;
    }

    private static long adLengthSeconds(String playerVars) {
        for (String pair : playerVars.split("&")) {
            if (!pair.startsWith("length_seconds=")) continue;
            try {
                return Long.parseLong(pair.substring("length_seconds=".length()));
            }
            catch (NumberFormatException e) {
                return 0L;
            }
        }
        return 0L;
    }

    private InnerTubePlayer.PlayerResponse visionAnswer(String videoId) {
        try {
            return new InnerTubePlayer(this.http, this.visionIdentity()).fetch(videoId);
        }
        catch (IOException e) {
            return null;
        }
    }

    private AudioTrack resolveAccount(String videoId, String discTitle, String discAuthor, boolean namesWin, boolean verify, CompletableFuture<InnerTubePlayer.PlayerResponse> names) {
        StringBuilder why = new StringBuilder();
        for (int variant = 0; variant < 2; ++variant) {
            AccountTry tried = this.tryAccount(videoId, variant, verify);
            if (tried.format() != null) {
                return this.accountTrack(videoId, discTitle, discAuthor, namesWin, names, tried, variant);
            }
            if (why.length() > 0) {
                why.append("; ");
            }
            why.append(YoutubeAccount.variantName(variant)).append(": ").append(tried.why());
            if (tried.refused()) break;
        }
        return this.accountFailed(videoId, why.toString());
    }

    private AccountTry tryAccount(String videoId, int variant, boolean verify) {
        try {
            String preview;
            AccountAnswer asked = this.askAccount(videoId, variant, true);
            EmbeddedPlayer.Answer answer = asked.answer();
            InnerTubePlayer.PlayerResponse response = answer.response();
            if (response.live()) {
                return AccountTry.refused("it is live");
            }
            if (!response.isPlayable()) {
                return AccountTry.next("YouTube said " + response.playabilityStatus() + " \u2014 " + response.playabilityReason() + " (as " + this.account.versionClaimed() + ", sts " + this.accountStamp(answer.playerId()) + ")");
            }
            Optional<InnerTubePlayer.AudioFormat> best = SabrResolver.bestLinked(answer);
            if (best.isEmpty()) {
                return AccountTry.next("YouTube gave it no audio link");
            }
            InnerTubePlayer.AudioFormat format = best.get();
            String url = this.accountUrl(answer, format);
            if (url == null) {
                return AccountTry.next("its audio link couldn't be unscrambled");
            }
            String string = preview = asked.usableAt() > System.currentTimeMillis() ? this.previewUrl(asked.preview(), format) : null;
            if (preview == null) {
                SabrResolver.sitUntil(asked.usableAt());
                if (verify && !this.servesMiddle(url, format.contentLength())) {
                    return AccountTry.next("googlevideo refused its link from this address; proxy.ip-version in sources.yml can try the other IP version");
                }
            }
            return new AccountTry(answer, format, url, preview, asked.usableAt(), false, null);
        }
        catch (IOException e) {
            return AccountTry.next(String.valueOf(e.getMessage()));
        }
    }

    private AudioTrack accountTrack(String videoId, String discTitle, String discAuthor, boolean namesWin, CompletableFuture<InnerTubePlayer.PlayerResponse> names, AccountTry tried, int variant) {
        InnerTubePlayer.PlayerResponse named;
        InnerTubePlayer.PlayerResponse response = tried.answer().response();
        InnerTubePlayer.AudioFormat format = tried.format();
        this.plans.put(videoId, Plan.ACCOUNT);
        InnerTubePlayer.PlayerResponse playerResponse = named = names == null ? null : (InnerTubePlayer.PlayerResponse)names.completeOnTimeout(null, 3L, TimeUnit.SECONDS).join();
        if (named != null) {
            discTitle = SabrResolver.pick(discTitle, named.title(), null);
            discAuthor = SabrResolver.pick(discAuthor, named.author(), null);
        }
        long durationMs = response.durationMs() > 0L ? response.durationMs() : format.durationMs();
        return new DirectAudioTrack(this.trackInfo(videoId, response, discTitle, discAuthor, durationMs, namesWin), (AudioSourceManager)this.accountSource, tried.url(), format.mimeType(), format.contentLength(), () -> this.freshAccountUrl(videoId, format.itag(), variant), tried.previewUrl(), tried.usableAt());
    }

    private AudioTrack accountFailed(String videoId, String why) {
        this.accountProblem = videoId + ": " + why;
        return null;
    }

    public String takeAccountProblem() {
        String said = this.accountProblem;
        this.accountProblem = null;
        return said;
    }

    private String freshAccountUrl(String videoId, int itag, int variant) throws IOException {
        AccountAnswer asked = this.askAccount(videoId, variant, false);
        SabrResolver.sitUntil(asked.usableAt());
        EmbeddedPlayer.Answer answer = asked.answer();
        for (InnerTubePlayer.AudioFormat format : answer.response().audioFormats()) {
            String url;
            if (format.itag() != itag || (url = this.accountUrl(answer, format)) == null) continue;
            return url;
        }
        throw new IOException("the YouTube account no longer gets format " + itag + " of " + videoId);
    }

    private int accountStamp(String playerId) throws IOException {
        return this.remoteCipher == null ? this.ownCipher.signatureTimestamp(playerId) : this.ownCipher.tvSignatureTimestamp(playerId);
    }

    private String accountUrl(EmbeddedPlayer.Answer answer, InnerTubePlayer.AudioFormat format) throws IOException {
        if (this.remoteCipher == null) {
            return answer.urlOf(format, this.ownCipher);
        }
        return answer.urlOf(format, this.remoteCipher, YoutubeCipher.tvPlayerUrl(answer.playerId()));
    }

    private boolean servesMiddle(String url, long contentLength) {
        if (contentLength <= 0L) {
            return true;
        }
        long from = contentLength / 2L;
        try {
            HttpResponse<InputStream> response = Http.open(url, from, Math.min(contentLength - 1L, from + 1023L), new String[0]);
            response.body().close();
            return response.statusCode() == 206 || response.statusCode() == 200;
        }
        catch (IOException e) {
            return true;
        }
    }

    private synchronized void forgetVisitor() {
        this.mintedVisitorData = null;
    }

    private InnerTubePlayer.ClientIdentity visionIdentity() {
        return InnerTubePlayer.ClientIdentity.visionOs(this.visitorDataOrNull());
    }

    private AudioTrack liveTrack(String videoId, InnerTubePlayer.PlayerResponse response, Supplier<InnerTubePlayer.ClientIdentity> who, AudioSourceManager source, String discTitle, String discAuthor, boolean namesWin) {
        Optional<InnerTubePlayer.AudioFormat> best = response.bestLiveAudio();
        if (best.isEmpty()) {
            return null;
        }
        AtomicReference<String> known = new AtomicReference<String>(this.descramble(best.get().directUrl(), best.get()));
        return new LiveAudioTrack(this.trackInfo(videoId, response, discTitle, discAuthor, 0L, namesWin), source, () -> {
            String first = known.getAndSet(null);
            return first != null ? first : this.freshLiveUrl(videoId, (InnerTubePlayer.ClientIdentity)who.get());
        });
    }

    private String freshLiveUrl(String videoId, InnerTubePlayer.ClientIdentity who) {
        try {
            InnerTubePlayer.PlayerResponse response = new InnerTubePlayer(this.http, who).fetch(videoId);
            InnerTubePlayer.AudioFormat format = response.bestLiveAudio().orElseThrow(() -> new IOException("YouTube no longer offers an MP4 audio stream for " + videoId));
            return this.descramble(format.directUrl(), format);
        }
        catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private synchronized String visitorData() throws IOException, InterruptedException {
        long now = System.currentTimeMillis();
        if (this.mintedVisitorData == null || now > this.mintedVisitorDataUntil) {
            this.accept(new VisitorRenewal().mintPage(15), now);
        } else if (now > this.mintedVisitorDataUntil - 300000L) {
            this.renewLater();
        }
        return this.mintedVisitorData;
    }

    private void renewLater() {
        if (!this.renewing.compareAndSet(false, true)) {
            return;
        }
        ((CompletableFuture)new VisitorRenewal().mintPageAsync(15).thenAccept(page -> this.accept((VisitorRenewal.Page)page, System.currentTimeMillis()))).whenComplete((ignored, error) -> this.renewing.set(false));
    }

    private synchronized void accept(VisitorRenewal.Page page, long now) {
        this.mintedVisitorData = page.visitorData();
        this.mintedVisitorDataUntil = now + 3600000L;
        if (page.region() != null) {
            this.region = page.region();
        }
    }

    public String region() {
        return this.region;
    }

    public void warmUp() {
        this.ownCipher.warmUp();
        if (this.account != null) {
            this.account.warmUp();
        }
        ((CompletableFuture)new VisitorRenewal().mintPageAsync(15).thenAccept(page -> this.accept((VisitorRenewal.Page)page, System.currentTimeMillis()))).exceptionally(ignored -> null);
    }

    public String visitorDataOrNull() {
        try {
            return this.visitorData();
        }
        catch (Exception e) {
            return null;
        }
    }

    private AudioTrackInfo trackInfo(String videoId, InnerTubePlayer.PlayerResponse response, String discTitle, String discAuthor, long durationMs, boolean namesWin) {
        return new AudioTrackInfo(namesWin ? SabrResolver.pick(discTitle, response.title(), "Unknown title") : SabrResolver.pick(response.title(), discTitle, "Unknown title"), namesWin ? SabrResolver.pick(discAuthor, response.author(), "Unknown artist") : SabrResolver.pick(response.author(), discAuthor, "Unknown artist"), response.live() ? Long.MAX_VALUE : durationMs, videoId, response.live(), "https://www.youtube.com/watch?v=" + videoId);
    }

    private Supplier<SabrSeekableInputStream> opener(InnerTubePlayer.PlayerResponse response, InnerTubePlayer.AudioFormat format, long durationMs) {
        return () -> new SabrSeekableInputStream(format.contentLength(), () -> {
            InnerTubePlayer.ClientIdentity current = this.identity.get();
            SabrMessages.RequestState state = new SabrMessages.RequestState();
            state.format = format.formatId();
            state.videoFormat = response.cheapestVideo().map(InnerTubePlayer.AudioFormat::formatId).orElse(null);
            state.ustreamerConfig = response.ustreamerConfig();
            state.poToken = SabrResolver.decodeToken(current.poToken());
            state.clientName = current.nameId();
            state.clientVersion = current.version();
            state.osName = current.osName();
            state.osVersion = current.osVersion();
            return new SabrInputStream(this.http, response.serverAbrStreamingUrl(), durationMs, state, current.userAgent(), target -> this.descramble((String)target, format));
        });
    }

    private String descramble(String url, InnerTubePlayer.AudioFormat format) {
        String n = SabrResolver.queryParam(url, "n");
        if (n == null) {
            return url;
        }
        String playerId = null;
        try {
            playerId = this.ownCipher.currentPlayerId();
            return this.ownCipher.resolve(playerId, url, null, null);
        }
        catch (Exception exception) {
            if (this.remoteCipher == null || playerId == null) {
                return url;
            }
            try {
                return this.remoteCipher.resolve(url, "https://www.youtube.com/s/player/" + playerId + "/player_ias.vflset/en_US/base.js", n);
            }
            catch (Exception e) {
                return url;
            }
        }
    }

    private static String queryParam(String url, String key) {
        int start = url.indexOf(63);
        if (start < 0) {
            return null;
        }
        for (String pair : url.substring(start + 1).split("&")) {
            if (!pair.startsWith(key + "=")) continue;
            return pair.substring(key.length() + 1);
        }
        return null;
    }

    private static byte[] decodeToken(String poToken) {
        if (SabrResolver.isBlank(poToken)) {
            return null;
        }
        try {
            String padded = poToken.length() % 4 == 0 ? poToken : poToken + "=".repeat(4 - poToken.length() % 4);
            return Base64.getUrlDecoder().decode(padded);
        }
        catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String pick(String first, String second, String fallback) {
        if (!SabrResolver.isBlank(first)) {
            return first;
        }
        if (!SabrResolver.isBlank(second)) {
            return second;
        }
        return fallback;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    public static enum Plan {
        VISION_THEN_EMBED("visionos"),
        VISION_ONLY("visionos-only"),
        EMBED_ONLY("embedded"),
        ACCOUNT("oauth");

        private final String key;

        private Plan(String key) {
            this.key = key;
        }

        public String key() {
            return this.key;
        }

        public static Plan of(String key) {
            for (Plan plan : Plan.values()) {
                if (!plan.key.equals(key)) continue;
                return plan;
            }
            return null;
        }
    }

    private record AccountAnswer(EmbeddedPlayer.Answer answer, long usableAt, EmbeddedPlayer.Answer preview) {
    }

    private record AccountTry(EmbeddedPlayer.Answer answer, InnerTubePlayer.AudioFormat format, String url, String previewUrl, long usableAt, boolean refused, String why) {
        static AccountTry refused(String why) {
            return new AccountTry(null, null, null, null, 0L, true, why);
        }

        static AccountTry next(String why) {
            return new AccountTry(null, null, null, null, 0L, false, why);
        }
    }
}

