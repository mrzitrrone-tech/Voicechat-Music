/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.block.Block
 *  org.bukkit.entity.Player
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.EventPriority
 *  org.bukkit.event.Listener
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.feature.karaoke;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.api.event.PlaybackStopEvent;
import dev.valkdz.cdisc.api.event.TrackStartEvent;
import dev.valkdz.cdisc.audio.player.AudioItem;
import dev.valkdz.cdisc.audio.player.AudioLoadResultHandler;
import dev.valkdz.cdisc.audio.player.AudioPlayer;
import dev.valkdz.cdisc.audio.player.AudioPlaylist;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.AudioTrackInfo;
import dev.valkdz.cdisc.audio.player.LoadException;
import dev.valkdz.cdisc.audio.source.TrackLoader;
import dev.valkdz.cdisc.audio.source.youtube.SabrResolver;
import dev.valkdz.cdisc.audio.source.youtube.YouTubeSearch;
import dev.valkdz.cdisc.feature.broadcast.BroadcastTrack;
import dev.valkdz.cdisc.feature.karaoke.BeatMatch;
import dev.valkdz.cdisc.feature.karaoke.PcmDigest;
import dev.valkdz.cdisc.feature.karaoke.VariantFinder;
import dev.valkdz.cdisc.feature.karaoke.VariantJudge;
import dev.valkdz.cdisc.feature.karaoke.VocalDiff;
import dev.valkdz.cdisc.jukebox.AudioSession;
import dev.valkdz.cdisc.util.Tasks;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.LongUnaryOperator;
import java.util.logging.Level;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

public final class TrackVersions
implements Listener {
    private static final int UNCENSORED_CANDIDATES = 8;
    private static final int MINUS_CANDIDATES = 5;
    private static final long MAX_TRACK_MS = 720000L;
    private static final long DECODE_TIMEOUT_MS = 90000L;
    private static final long LOAD_TIMEOUT_S = 30L;
    private static final long SEARCH_TIMEOUT_S = 60L;
    private static final long HEARD_FIRST_MS = 1000L;
    private static final int READ_AT_ONCE = 2;
    private static final long HEARD_PATIENCE_MS = 20000L;
    private static final long STALE_MS = 1800000L;
    private static final int CACHE_SIZE = 64;
    private static final long WARM_LEAD_MS = 500L;
    private static final long WARM_SPAN_MS = 6000L;
    private final Main plugin;
    private final Map<Block, State> states = new ConcurrentHashMap<Block, State>();
    private final Map<String, Found> found = Collections.synchronizedMap(new LinkedHashMap<String, Found>(16, 0.75f, true){

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Found> eldest) {
            return this.size() > 64;
        }
    });
    private final ExecutorService searcher = Executors.newCachedThreadPool(r -> TrackVersions.thread(r, "cdisc-version-search"));
    private final ExecutorService reader = Executors.newCachedThreadPool(r -> TrackVersions.thread(r, "cdisc-version-read"));
    private final ExecutorService checker = Executors.newFixedThreadPool(2, r -> TrackVersions.thread(r, "cdisc-version-check"));

    public TrackVersions(Main plugin) {
        this.plugin = plugin;
    }

    private static Thread thread(Runnable r, String name) {
        Thread thread = new Thread(r, name);
        thread.setDaemon(true);
        thread.setPriority(1);
        return thread;
    }

    public boolean isEnabled() {
        return this.plugin.cdiscConfig().isTrackVersionsEnabled();
    }

    public void shutdown() {
        this.searcher.shutdownNow();
        this.reader.shutdownNow();
        this.checker.shutdownNow();
        this.states.values().forEach(State::cool);
        this.states.clear();
    }

    public void prepare(Block block, String resolved, String title, String author, String wanted) {
        if (!this.isEnabled() || resolved == null || BroadcastTrack.isAddress(resolved)) {
            return;
        }
        if (title == null || title.isBlank()) {
            this.replace(block, null);
            return;
        }
        Kind asked = Kind.fromKey(wanted) == Kind.ORIGINAL ? null : Kind.fromKey(wanted);
        String key = TrackVersions.key(title, author);
        State known = this.states.get(block);
        if (known != null && known.original == null && known.key.equals(key)) {
            if (asked != null) {
                known.wanted = asked;
            }
            return;
        }
        State state = new State(key);
        state.wanted = asked;
        this.replace(block, state);
        VariantFinder.Song song = VariantFinder.Song.of(title, author, 0L, TrackVersions.canonical(resolved));
        this.searcher.execute(() -> this.search(block, state, song));
    }

    @EventHandler(priority=EventPriority.MONITOR)
    public void onTrackStart(TrackStartEvent event) {
        Block block = event.getJukebox();
        AudioTrack playing = this.playing(block);
        if (playing == null) {
            return;
        }
        State state = this.states.get(block);
        if (state != null && state.original != null) {
            Kind replayed = state.kindOf(playing.getInfo().identifier);
            if (replayed != null) {
                if (state.switching == null) {
                    state.active = replayed;
                }
                return;
            }
            state = null;
        }
        if (!this.isEnabled() || !TrackVersions.eligible(playing)) {
            this.replace(block, null);
            return;
        }
        if (state == null) {
            AudioTrackInfo info = playing.getInfo();
            State fresh = new State(TrackVersions.key(info.title, info.author));
            this.replace(block, fresh);
            VariantFinder.Song song = VariantFinder.Song.of(info.title, info.author, info.length, TrackVersions.canonical(info.uri));
            this.searcher.execute(() -> this.search(block, fresh, song));
            state = fresh;
        }
        state.original = playing;
        State started = state;
        this.checker.execute(() -> this.check(block, started));
    }

    @EventHandler(priority=EventPriority.MONITOR)
    public void onPlaybackStop(PlaybackStopEvent event) {
        this.states.computeIfPresent(event.getJukebox(), (block, state) -> {
            if (state.original == null) {
                return state;
            }
            state.cool();
            return null;
        });
    }

    public void relocate(Block from, Block to) {
        State state = this.states.remove(from);
        if (state != null) {
            this.states.put(to, state);
        }
    }

    private static String key(String title, String author) {
        return VariantFinder.normalize(title) + "|" + VariantFinder.normalize(author);
    }

    private static String canonical(String uri) {
        String videoId = uri != null && uri.contains("youtu") ? SabrResolver.videoIdOf(uri) : null;
        return videoId == null ? uri : "https://www.youtube.com/watch?v=" + videoId;
    }

    private static boolean eligible(AudioTrack track) {
        AudioTrackInfo info = track.getInfo();
        return !info.isStream && !(track instanceof BroadcastTrack) && info.length > 0L && info.length <= 720000L && !TrackLoader.isPreviewOnly(track);
    }

    private AudioTrack playing(Block block) {
        List<AudioSession> sessions = this.plugin.getAudioPlayerManager().getSessions(block);
        return sessions.isEmpty() ? null : sessions.get(0).getPlayer().getPlayingTrack();
    }

    public View view(Block block) {
        State state = this.states.get(block);
        if (state == null || state.original == null) {
            return null;
        }
        return new View(state.status, state.active, state.switching, state.available(), state.words, state.differsAtMs);
    }

    public void keepWarm(Set<Block> watched) {
        for (Map.Entry<Block, State> entry : this.states.entrySet()) {
            if (this.isEnabled() && watched.contains(entry.getKey())) {
                this.warm(entry.getKey(), entry.getValue());
                continue;
            }
            entry.getValue().cool();
        }
    }

    private void warm(Block block, State state) {
        AudioTrack playing = this.playing(block);
        if (state.original == null || state.switching != null || playing == null) {
            return;
        }
        List<AudioSession> sessions = this.plugin.getAudioPlayerManager().getSessions(block);
        if (sessions.isEmpty()) {
            return;
        }
        long position = sessions.get(0).positionOf(playing);
        BeatMatch.Result clock = this.clockOf(block, playing);
        long here = clock == null ? position : clock.toOriginal(position);
        for (Kind kind : state.available()) {
            AudioTrack running;
            if (kind == state.active) {
                state.cool(kind);
                continue;
            }
            Version version = state.version(kind);
            if (version != null && System.currentTimeMillis() - version.loadedAt() > 1800000L) {
                this.refreshStale(block, state, version);
                continue;
            }
            Standby held = state.standby(kind);
            if (held != null && here >= held.fromMs() && here - held.fromMs() < 6000L) continue;
            long from = Math.max(0L, here - 500L);
            long at = version == null ? from : Math.max(0L, version.match().toCandidate(from));
            AudioTrack audioTrack = running = held == null ? null : held.player().getPlayingTrack();
            if (running != null) {
                running.setPosition(at);
                state.standBy(kind, new Standby(held.player(), from));
                continue;
            }
            AudioTrack track = version == null ? state.original.makeClone() : version.track().makeClone();
            track.setPosition(at);
            AudioPlayer player = this.plugin.getAudioPlayerManager().getTrackLoader().createPlayer();
            player.playTrack(track);
            state.standBy(kind, new Standby(player, from));
        }
    }

    private void refreshStale(Block block, State state, Version stale) {
        if (!state.startReload(stale.kind())) {
            return;
        }
        this.searcher.execute(() -> {
            Version fresh = this.reload(stale);
            state.endReload(stale.kind());
            if (this.states.get(block) != state || state.version(stale.kind()) != stale) {
                return;
            }
            if (fresh != null) {
                state.put(fresh);
                return;
            }
            state.remove(stale.kind());
            this.forget(state);
            this.refresh(block);
        });
    }

    private void forget(State state) {
        AudioTrack original = state.original;
        if (original != null) {
            this.found.remove(original.getInfo().identifier);
        }
    }

    private void replace(Block block, State next) {
        State old;
        State state = old = next == null ? this.states.remove(block) : this.states.put(block, next);
        if (old != null && old != next) {
            old.cool();
        }
    }

    private void deliver(Block block, State state) {
        Kind wanted = state.wanted;
        if (wanted == null || this.states.get(block) != state) {
            return;
        }
        Version version = state.version(wanted);
        if (version == null && state.status != Status.READY) {
            return;
        }
        if (!state.claimDelivery()) {
            return;
        }
        Tasks.region((Plugin)this.plugin, block, () -> {
            if (this.states.get(block) != state) {
                return;
            }
            if (version == null) {
                if (state.checked) {
                    this.missing(block, wanted);
                }
                return;
            }
            this.switchTo(block, state, wanted, switched -> {
                if (!switched.booleanValue()) {
                    this.tell(block, "gui.versions.failed", null);
                }
            });
        });
    }

    private void missing(Block block, Kind kind) {
        this.plugin.getAudioPlayerManager().forgetWantedVersion(block);
        this.tell(block, "gui.versions.missing", kind);
    }

    private void tell(Block block, String key, Kind kind) {
        this.plugin.getAudioPlayerManager().tellListeners(block, player -> "\u00a7e" + this.plugin.getMessageManager().get((Player)player, key, kind == null ? "" : this.plugin.getPlayerActions().versionName((Player)player, kind)));
    }

    public BeatMatch.Result clockOf(Block block, AudioTrack playing) {
        State state = this.states.get(block);
        if (state == null || playing == null || state.active == Kind.ORIGINAL) {
            return null;
        }
        Version version = state.version(state.active);
        if (version == null || !Objects.equals(version.track().getInfo().identifier, playing.getInfo().identifier)) {
            return null;
        }
        return version.match();
    }

    public AudioTrackInfo originalInfo(Block block) {
        AudioTrack original = this.originalTrack(block);
        return original == null ? null : original.getInfo();
    }

    public AudioTrack originalTrack(Block block) {
        State state = this.states.get(block);
        return state == null ? null : state.original;
    }

    public long lyricsTime(Block block, long originalMs) {
        State state = this.states.get(block);
        BeatMatch.Result release = state == null || state.original == null ? null : state.release;
        return release == null ? originalMs : Math.max(0L, release.toCandidate(originalMs));
    }

    public Switch cycle(Block block, boolean forward, Consumer<Boolean> finished) {
        State state = this.states.get(block);
        if (state == null || state.original == null) {
            return Switch.NOT_READY;
        }
        if (state.switching != null) {
            return Switch.BUSY;
        }
        List<Kind> kinds = state.available();
        if (kinds.size() < 2) {
            return state.status == Status.SEARCHING ? Switch.NOT_READY : Switch.NOTHING_ELSE;
        }
        int at = kinds.indexOf((Object)state.active);
        Kind target = kinds.get(Math.floorMod(at + (forward ? 1 : -1), kinds.size()));
        return this.switchTo(block, state, target, finished) ? Switch.STARTED : Switch.NOTHING_ELSE;
    }

    private boolean switchTo(Block block, State state, Kind target, Consumer<Boolean> finished) {
        boolean started;
        double gainDb;
        Kind from = state.active;
        Version version = state.version(target);
        if (target != Kind.ORIGINAL && version == null) {
            return false;
        }
        if (version != null && System.currentTimeMillis() - version.loadedAt() > 1800000L) {
            state.switching = target;
            this.searcher.execute(() -> {
                Version fresh = this.reload(version);
                state.switching = null;
                if (this.states.get(block) != state) {
                    return;
                }
                if (fresh == null) {
                    state.remove(target);
                    this.forget(state);
                    Tasks.region((Plugin)this.plugin, block, () -> finished.accept(false));
                    return;
                }
                state.put(fresh);
                Tasks.region((Plugin)this.plugin, block, () -> this.switchTo(block, state, target, finished));
            });
            return true;
        }
        Version leaving = state.version(from);
        LongUnaryOperator map = t -> {
            long original = from == Kind.ORIGINAL || leaving == null ? t : leaving.match().toOriginal(t);
            return Math.max(0L, target == Kind.ORIGINAL ? original : version.match().toCandidate(original));
        };
        Runnable done = () -> {
            state.switching = null;
            state.active = target;
            Tasks.region((Plugin)this.plugin, block, () -> finished.accept(true));
        };
        Runnable failed = () -> {
            state.switching = null;
            if (target != Kind.ORIGINAL) {
                state.remove(target);
            }
            Tasks.region((Plugin)this.plugin, block, () -> finished.accept(false));
        };
        state.switching = target;
        Standby ready = state.take(target);
        double d = gainDb = version == null ? 0.0 : version.gainDb();
        boolean bl = ready != null ? this.plugin.getAudioPlayerManager().swapVersion(block, ready.player(), map, gainDb, done, failed) : (started = this.plugin.getAudioPlayerManager().swapVersion(block, target == Kind.ORIGINAL ? state.original.makeClone() : version.track().makeClone(), map, gainDb, done, failed));
        if (!started) {
            state.switching = null;
            if (ready != null) {
                ready.player().destroy();
            }
        }
        return started;
    }

    public void versionFailed(Block block, AudioTrack failed) {
        State state = this.states.get(block);
        if (state == null || state.original == null || state.active == Kind.ORIGINAL) {
            return;
        }
        Kind broken = state.active;
        Version version = state.version(broken);
        long at = version == null ? 0L : version.match().toOriginal(failed.getPosition());
        state.remove(broken);
        state.active = Kind.ORIGINAL;
        AudioTrack track = state.original.makeClone();
        track.setPosition(Math.max(0L, at));
        this.plugin.getAudioPlayerManager().swapVersion(block, track, t -> Math.max(0L, at), 0.0, () -> {}, () -> {});
    }

    private void search(Block block, State state, VariantFinder.Song song) {
        ConcurrentHashMap<String, AudioTrack> loaded = new ConcurrentHashMap<String, AudioTrack>();
        VariantFinder finder = new VariantFinder(this.sources(loaded), this.searcher);
        List uncensored = List.of();
        List<VariantFinder.Hit> minus = List.of();
        try {
            if (this.states.get(block) == state) {
                CompletableFuture<List> clean = CompletableFuture.supplyAsync(() -> TrackVersions.gather(finder, song, VariantFinder.Kind.UNCENSORED), this.searcher);
                minus = finder.gather(song, VariantFinder.Kind.MINUS);
                uncensored = clean.get();
            }
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        catch (RuntimeException | ExecutionException e) {
            this.plugin.getLogger().log(Level.FINE, "Searching for other versions of \"" + song.name() + "\" failed", e);
        }
        state.links.complete(new Links(song, uncensored, minus, loaded));
    }

    private static List<VariantFinder.Hit> gather(VariantFinder finder, VariantFinder.Song song, VariantFinder.Kind kind) {
        try {
            return finder.gather(song, kind);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return List.of();
        }
    }

    private void check(Block block, State state) {
        AudioTrack playing = state.original;
        AudioTrackInfo info = playing.getInfo();
        Found cached = this.found.get(info.identifier);
        if (cached != null) {
            this.apply(block, state, cached);
            return;
        }
        try {
            Version version;
            Links links;
            try {
                links = state.links.get(60L, TimeUnit.SECONDS);
            }
            catch (ExecutionException | TimeoutException e) {
                links = Links.NONE;
            }
            if (state.wanted != null ? this.states.get(block) != state : !this.heardFirstSeconds(block, state)) {
                return;
            }
            CompletableFuture<PcmDigest.Digest> original = CompletableFuture.supplyAsync(() -> TrackVersions.digest(playing), this.reader);
            CompletionStage reference = original.thenApplyAsync(d -> VocalDiff.reference(d.pcm()), (Executor)this.reader);
            Links searched = links;
            CompletableFuture<Version> minusLane = CompletableFuture.supplyAsync(() -> this.findMinus(block, state, original, searched), this.reader);
            ArrayList<VariantJudge.Heard> heard = new ArrayList<VariantJudge.Heard>();
            LinkedHashMap<VariantJudge.Heard, Heard> samples = new LinkedHashMap<VariantJudge.Heard, Heard>();
            List<VariantFinder.Candidate> candidates = searched.ranked(VariantFinder.Kind.UNCENSORED, info.length, 8);
            for (int from = 0; from < candidates.size() && this.states.get(block) == state; from += 2) {
                ArrayList<CompletableFuture<Heard>> batch = new ArrayList<CompletableFuture<Heard>>();
                for (VariantFinder.Candidate candidate : candidates.subList(from, Math.min(candidates.size(), from + 2))) {
                    batch.add(CompletableFuture.supplyAsync(() -> this.lambda$check$3(original, (CompletableFuture)reference, playing, candidate, searched), this.reader));
                }
                for (CompletableFuture completableFuture : batch) {
                    Heard sample = (Heard)completableFuture.join();
                    if (sample == null) continue;
                    heard.add(sample.heard());
                    samples.put(sample.heard(), sample);
                }
                if (VariantJudge.judge(heard, info.length, info.author).censored()) break;
            }
            VariantJudge.Verdict verdict = VariantJudge.judge(heard, info.length, info.author);
            BeatMatch.Result release = VariantJudge.release(heard);
            if (release == null) {
                release = this.releaseFromTopic(block, state, original, searched, heard);
            }
            if (this.states.get(block) == state) {
                state.release = release;
            }
            Version uncensored = verdict.uncensored() == null ? null : this.version(Kind.UNCENSORED, (Heard)samples.get(verdict.uncensored()));
            Version version2 = version = verdict.other() == null ? null : this.version(Kind.OTHER, (Heard)samples.get(verdict.other()));
            if (this.states.get(block) == state) {
                state.words = verdict.words();
                state.differsAtMs = verdict.differsAtMs();
                if (uncensored != null) {
                    state.put(uncensored);
                }
                if (version != null) {
                    state.put(version);
                }
                if (uncensored != null || version != null) {
                    this.refresh(block);
                    this.deliver(block, state);
                }
            }
            Version minus = minusLane.join();
            if (this.states.get(block) != state) {
                return;
            }
            this.found.put(info.identifier, new Found(uncensored, version, minus, verdict.words(), verdict.differsAtMs(), release));
            state.checked = true;
            if (this.plugin.cdiscConfig().isDebug()) {
                this.plugin.getLogger().info("Versions of \"" + info.title + "\": " + (String)(verdict.censored() ? verdict.words() + " censored words" : "not censored") + (String)(uncensored == null ? ", no uncensored cut" : ", uncensored at " + uncensored.uri()) + (String)(version == null ? "" : ", another cut differing at " + String.valueOf(verdict.differsAtMs()) + " ms: " + version.uri()) + (String)(release == null ? "" : ", the release starts " + release.offsetMs() + " ms in") + (String)(minus == null ? ", no instrumental" : ", instrumental at " + minus.uri()));
            }
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        catch (RuntimeException e) {
            this.plugin.getLogger().log(Level.FINE, "Checking other versions of \"" + info.title + "\" failed", e);
        }
        state.status = Status.READY;
        this.refresh(block);
        this.deliver(block, state);
    }

    private BeatMatch.Result releaseFromTopic(Block block, State state, CompletableFuture<PcmDigest.Digest> original, Links links, List<VariantJudge.Heard> heard) {
        AudioTrack playing = state.original;
        for (VariantFinder.Hit hit : links.uncensored()) {
            if (this.states.get(block) != state) {
                return null;
            }
            if (!VariantJudge.isTopic(hit.author()) || heard.stream().anyMatch(h -> h.hit().uri().equals(hit.uri()))) continue;
            Heard sample = this.listen(original, null, playing, hit, links.loaded());
            return sample == null ? null : VariantJudge.release(List.of(sample.heard()));
        }
        return null;
    }

    private Version findMinus(Block block, State state, CompletableFuture<PcmDigest.Digest> original, Links links) {
        long length = state.original.getInfo().length;
        List<VariantFinder.Candidate> candidates = links.ranked(VariantFinder.Kind.MINUS, length, 5);
        for (int from = 0; from < candidates.size() && this.states.get(block) == state; from += 2) {
            ArrayList<CompletableFuture<Heard>> batch = new ArrayList<CompletableFuture<Heard>>();
            for (VariantFinder.Candidate candidate : candidates.subList(from, Math.min(candidates.size(), from + 2))) {
                batch.add(CompletableFuture.supplyAsync(() -> this.listen(original, null, state.original, candidate.hit(), links.loaded()), this.reader));
            }
            for (CompletableFuture completableFuture : batch) {
                Heard sample = (Heard)completableFuture.join();
                if (sample == null || !sample.heard().match().aligned() || !sample.vocalsOut() || this.states.get(block) != state) continue;
                Version minus = this.version(Kind.MINUS, sample);
                state.put(minus);
                this.refresh(block);
                this.deliver(block, state);
                return minus;
            }
        }
        return null;
    }

    private boolean heardFirstSeconds(Block block, State state) throws InterruptedException {
        AudioTrack playing = state.original;
        long from = playing.getPosition();
        long deadline = System.currentTimeMillis() + 20000L;
        while (System.currentTimeMillis() < deadline) {
            if (this.states.get(block) != state) {
                return false;
            }
            if (playing.getPosition() - from >= 1000L) {
                return true;
            }
            Thread.sleep(250L);
        }
        return this.states.get(block) == state;
    }

    private static PcmDigest.Digest digest(AudioTrack track) {
        try {
            return PcmDigest.read(track.makeClone(), 720000L, 90000L);
        }
        catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CancellationException();
        }
    }

    private void apply(Block block, State state, Found cached) {
        if (cached.uncensored() != null) {
            state.put(cached.uncensored());
        }
        if (cached.other() != null) {
            state.put(cached.other());
        }
        if (cached.minus() != null) {
            state.put(cached.minus());
        }
        state.words = cached.words();
        state.differsAtMs = cached.differsAtMs();
        state.release = cached.release();
        state.status = Status.READY;
        state.checked = true;
        this.refresh(block);
        this.deliver(block, state);
    }

    private Heard listen(CompletableFuture<PcmDigest.Digest> original, CompletableFuture<VocalDiff.Reference> reference, AudioTrack playing, VariantFinder.Hit hit, Map<String, AudioTrack> loaded) {
        if (TrackVersions.canonical(hit.uri()).equals(TrackVersions.canonical(playing.getInfo().uri))) {
            return null;
        }
        long length = playing.getInfo().length;
        if (hit.durationMs() > 0L && !VariantFinder.lengthFits(length, hit.durationMs())) {
            return null;
        }
        try {
            AudioTrack track = loaded.get(hit.uri());
            if (track == null) {
                track = this.load(hit.uri());
            }
            if (track == null || TrackLoader.isPreviewOnly(track)) {
                return null;
            }
            PcmDigest.Digest heard = PcmDigest.read(track.makeClone(), 720000L, 90000L);
            PcmDigest.Digest source = original.join();
            float[] pcm = heard.pcm();
            BeatMatch.Result match = BeatMatch.compare(source.pcm(), pcm);
            if (!match.sameSong()) {
                return null;
            }
            List<VocalDiff.Spot> spots = reference == null ? List.of() : VocalDiff.spots(reference.join(), pcm, match.offsetMs(), match.speed());
            return new Heard(new VariantJudge.Heard(hit, match, spots), track, PcmDigest.vocalsTakenOut(source, heard), PcmDigest.gainDb(source, heard));
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
        catch (IOException | RuntimeException e) {
            this.plugin.getLogger().log(Level.FINE, "Could not compare " + hit.uri(), e);
            return null;
        }
    }

    private Version version(Kind kind, Heard sample) {
        VariantFinder.Hit hit = sample.heard().hit();
        return new Version(kind, hit.uri(), hit.title(), hit.source(), sample.heard().match(), sample.track(), System.currentTimeMillis(), sample.gainDb());
    }

    private Version reload(Version stale) {
        try {
            AudioTrack track = this.load(stale.uri());
            return track == null ? null : new Version(stale.kind(), stale.uri(), stale.title(), stale.source(), stale.match(), track, System.currentTimeMillis(), stale.gainDb());
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
        catch (RuntimeException e) {
            return null;
        }
    }

    private AudioTrack load(String uri) throws InterruptedException {
        TrackLoader loader = this.plugin.getAudioPlayerManager().getTrackLoader();
        String resolved = loader.resolveQuery(uri);
        if (resolved == null) {
            return null;
        }
        final CompletableFuture result = new CompletableFuture();
        loader.load(resolved, null, null, null, new AudioLoadResultHandler(){
            final /* synthetic */ TrackVersions this$0;
            {
                this.this$0 = this$0;
            }

            @Override
            public void trackLoaded(AudioTrack track) {
                result.complete(track);
            }

            @Override
            public void playlistLoaded(AudioPlaylist playlist) {
                result.complete(playlist.getTracks().isEmpty() ? null : playlist.getTracks().get(0));
            }

            @Override
            public void noMatches() {
                result.complete(null);
            }

            @Override
            public void loadFailed(LoadException exception) {
                result.complete(null);
            }
        });
        try {
            return (AudioTrack)result.get(30L, TimeUnit.SECONDS);
        }
        catch (ExecutionException | TimeoutException e) {
            return null;
        }
    }

    private List<VariantFinder.Source> sources(final Map<String, AudioTrack> loaded) {
        final TrackLoader loader = this.plugin.getAudioPlayerManager().getTrackLoader();
        ArrayList<VariantFinder.Source> sources = new ArrayList<VariantFinder.Source>();
        sources.add(new VariantFinder.Source(){
            final /* synthetic */ TrackVersions this$0;
            {
                this.this$0 = this$0;
            }

            @Override
            public String name() {
                return "youtube";
            }

            @Override
            public List<VariantFinder.Hit> search(String query) throws IOException, InterruptedException {
                ArrayList<VariantFinder.Hit> hits = new ArrayList<VariantFinder.Hit>();
                for (YouTubeSearch.Result result : loader.searchYoutube(query, 10)) {
                    hits.add(new VariantFinder.Hit(this.name(), "https://www.youtube.com/watch?v=" + result.videoId(), result.title(), result.channel(), result.durationSeconds() * 1000L));
                }
                return hits;
            }
        });
        sources.add(new VariantFinder.Source(){
            final /* synthetic */ TrackVersions this$0;
            {
                this.this$0 = this$0;
            }

            @Override
            public String name() {
                return "soundcloud";
            }

            @Override
            public List<VariantFinder.Hit> search(String query) {
                ArrayList<VariantFinder.Hit> hits = new ArrayList<VariantFinder.Hit>();
                AudioItem item = loader.searchSoundCloud(query);
                if (!(item instanceof AudioPlaylist)) {
                    return hits;
                }
                AudioPlaylist playlist = (AudioPlaylist)item;
                for (AudioTrack track : playlist.getTracks()) {
                    if (TrackLoader.isPreviewOnly(track)) continue;
                    AudioTrackInfo info = track.getInfo();
                    loaded.put(info.uri, track);
                    hits.add(new VariantFinder.Hit(this.name(), info.uri, info.title, info.author, info.length));
                }
                return hits;
            }
        });
        return sources;
    }

    private void refresh(Block block) {
        Tasks.region((Plugin)this.plugin, block, () -> this.plugin.getPlayerGuiManager().refreshViewers(block));
    }

    private /* synthetic */ Heard lambda$check$3(CompletableFuture original, CompletableFuture reference, AudioTrack playing, VariantFinder.Candidate candidate, Links searched) {
        return this.listen(original, reference, playing, candidate.hit(), searched.loaded());
    }

    private static final class State {
        final String key;
        final CompletableFuture<Links> links = new CompletableFuture();
        volatile AudioTrack original;
        volatile Status status = Status.SEARCHING;
        final Map<Kind, Version> versions = new EnumMap<Kind, Version>(Kind.class);
        volatile int words;
        volatile List<Long> differsAtMs = List.of();
        volatile Kind active = Kind.ORIGINAL;
        volatile Kind switching;
        volatile Kind wanted;
        volatile boolean checked;
        private boolean delivered;
        private final Map<Kind, Standby> standby = new EnumMap<Kind, Standby>(Kind.class);
        private final Set<Kind> reloading = EnumSet.noneOf(Kind.class);
        volatile BeatMatch.Result release;

        State(String key) {
            this.key = key;
        }

        synchronized boolean claimDelivery() {
            if (this.delivered) {
                return false;
            }
            this.delivered = true;
            return true;
        }

        synchronized Version version(Kind kind) {
            return this.versions.get((Object)kind);
        }

        synchronized void put(Version version) {
            this.versions.put(version.kind(), version);
        }

        synchronized void remove(Kind kind) {
            this.versions.remove((Object)kind);
        }

        synchronized Kind kindOf(String identifier) {
            AudioTrack playing = this.original;
            if (playing != null && Objects.equals(identifier, playing.getInfo().identifier)) {
                return Kind.ORIGINAL;
            }
            for (Version version : this.versions.values()) {
                if (!Objects.equals(identifier, version.track().getInfo().identifier)) continue;
                return version.kind();
            }
            return null;
        }

        synchronized List<Kind> available() {
            ArrayList<Kind> kinds = new ArrayList<Kind>();
            kinds.add(Kind.ORIGINAL);
            for (Kind kind : List.of(Kind.UNCENSORED, Kind.OTHER, Kind.MINUS)) {
                if (!this.versions.containsKey((Object)kind)) continue;
                kinds.add(kind);
            }
            return kinds;
        }

        synchronized Standby standby(Kind kind) {
            return this.standby.get((Object)kind);
        }

        synchronized void standBy(Kind kind, Standby next) {
            Standby old = this.standby.put(kind, next);
            if (old != null && old.player() != next.player()) {
                old.player().destroy();
            }
        }

        synchronized Standby take(Kind kind) {
            return this.standby.remove((Object)kind);
        }

        synchronized void cool(Kind kind) {
            Standby old = this.standby.remove((Object)kind);
            if (old != null) {
                old.player().destroy();
            }
        }

        synchronized void cool() {
            for (Standby held : this.standby.values()) {
                held.player().destroy();
            }
            this.standby.clear();
        }

        synchronized boolean startReload(Kind kind) {
            return this.reloading.add(kind);
        }

        synchronized void endReload(Kind kind) {
            this.reloading.remove((Object)kind);
        }
    }

    public static enum Kind {
        ORIGINAL,
        UNCENSORED,
        OTHER,
        MINUS;


        public String key() {
            return this.name().toLowerCase(Locale.ROOT);
        }

        public static Kind fromKey(String key) {
            for (Kind kind : Kind.values()) {
                if (!kind.key().equals(key)) continue;
                return kind;
            }
            return null;
        }
    }

    public record View(Status status, Kind active, Kind switching, List<Kind> available, int words, List<Long> differsAtMs) {
    }

    public static enum Status {
        SEARCHING,
        READY;

    }

    public record Version(Kind kind, String uri, String title, String source, BeatMatch.Result match, AudioTrack track, long loadedAt, double gainDb) {
    }

    private record Standby(AudioPlayer player, long fromMs) {
    }

    public static enum Switch {
        STARTED,
        NOT_READY,
        NOTHING_ELSE,
        BUSY;

    }

    private record Links(VariantFinder.Song song, List<VariantFinder.Hit> uncensored, List<VariantFinder.Hit> minus, Map<String, AudioTrack> loaded) {
        static final Links NONE = new Links(null, List.of(), List.of(), Map.of());

        List<VariantFinder.Candidate> ranked(VariantFinder.Kind kind, long lengthMs, int limit) {
            if (this.song == null) {
                return List.of();
            }
            VariantFinder.Song known = new VariantFinder.Song(this.song.artist(), this.song.name(), lengthMs, this.song.uri());
            return VariantFinder.rank(known, kind, kind == VariantFinder.Kind.MINUS ? this.minus : this.uncensored, limit);
        }
    }

    private record Found(Version uncensored, Version other, Version minus, int words, List<Long> differsAtMs, BeatMatch.Result release) {
    }

    private record Heard(VariantJudge.Heard heard, AudioTrack track, boolean vocalsOut, double gainDb) {
    }
}

