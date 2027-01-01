/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.feature.lyrics;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.lyrics.LrcLibProvider;
import dev.valkdz.cdisc.feature.lyrics.LyricsProvider;
import dev.valkdz.cdisc.feature.lyrics.LyricsQuery;
import dev.valkdz.cdisc.feature.lyrics.NetEaseProvider;
import dev.valkdz.cdisc.feature.lyrics.SyncedLyrics;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntSupplier;

public final class LyricsService {
    private static final Duration HIT_TTL = Duration.ofHours(6L);
    private static final Duration MISS_TTL = Duration.ofMinutes(30L);
    private static final Duration ERROR_TTL = Duration.ofMinutes(2L);
    private static final int MAX_ENTRIES = 256;
    private final Main plugin;
    private final List<LyricsProvider> providers;
    private final ExecutorService workers;
    private final Map<String, Entry> cache = new ConcurrentHashMap<String, Entry>();

    public LyricsService(Main plugin) {
        this.plugin = plugin;
        this.providers = LyricsService.buildProviders(plugin);
        this.workers = Executors.newFixedThreadPool(2, LyricsService.daemonThreads());
    }

    private static List<LyricsProvider> buildProviders(Main plugin) {
        IntSupplier timeout = () -> plugin.cdiscConfig().getLyricsTimeoutSeconds();
        String userAgent = "CDisc/" + plugin.getDescription().getVersion() + " (Minecraft plugin; https://modrinth.com/plugin/cdisc-music)";
        ArrayList<LyricsProvider> built = new ArrayList<LyricsProvider>();
        block8: for (String name : plugin.cdiscConfig().getLyricsProviders()) {
            switch (name.toLowerCase(Locale.ROOT)) {
                case "lrclib": {
                    built.add(new LrcLibProvider(userAgent, timeout));
                    continue block8;
                }
                case "netease": {
                    built.add(new NetEaseProvider(timeout));
                    continue block8;
                }
            }
            plugin.getLogger().warning("Unknown lyrics provider '" + name + "' in config.yml \u2014 skipping it. Known providers: lrclib, netease.");
        }
        return List.copyOf(built);
    }

    private static ThreadFactory daemonThreads() {
        AtomicInteger counter = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, "CDisc-Lyrics-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }

    public Result lookup(PlaybackManager.PlaybackInfo info) {
        if (info.ownLyrics() != null) {
            return new Result(State.FOUND, info.ownLyrics());
        }
        return this.lookup(LyricsQuery.of(info.author(), info.title(), info.duration()));
    }

    public Result lookup(LyricsQuery query) {
        Entry fresh;
        if (query == null || !query.isUsable()) {
            return Result.MISSING;
        }
        String key = query.cacheKey();
        Entry entry = this.cache.get(key);
        long now = System.currentTimeMillis();
        if (entry != null) {
            entry.touchedAt = now;
            if (entry.expiresAt == 0L || entry.expiresAt > now) {
                return switch (entry.state.ordinal()) {
                    default -> throw new IncompatibleClassChangeError();
                    case 1 -> new Result(State.FOUND, entry.lyrics);
                    case 2 -> Result.MISSING;
                    case 0 -> Result.SEARCHING;
                };
            }
            this.cache.remove(key, entry);
        }
        if (this.cache.putIfAbsent(key, fresh = new Entry()) != null) {
            return Result.SEARCHING;
        }
        this.prune();
        this.submit(key, fresh, query);
        return Result.SEARCHING;
    }

    private void submit(String key, Entry entry, LyricsQuery query) {
        try {
            this.workers.execute(() -> {
                boolean anyBroke = false;
                for (LyricsProvider provider : this.providers) {
                    try {
                        SyncedLyrics lyrics = provider.fetch(query);
                        if (lyrics == null) continue;
                        entry.lyrics = lyrics;
                        entry.state = State.FOUND;
                        entry.expiresAt = System.currentTimeMillis() + HIT_TTL.toMillis();
                        return;
                    }
                    catch (Exception e) {
                        anyBroke = true;
                        if (!this.plugin.cdiscConfig().isLyricsDebug()) continue;
                        this.plugin.getLogger().warning("Lyrics lookup failed for \"" + query.artist() + " - " + query.track() + "\" via " + provider.id() + ": " + String.valueOf(e));
                    }
                }
                entry.state = State.MISSING;
                entry.expiresAt = System.currentTimeMillis() + (anyBroke ? ERROR_TTL : MISS_TTL).toMillis();
            });
        }
        catch (RejectedExecutionException e) {
            this.cache.remove(key, entry);
        }
    }

    private void prune() {
        if (this.cache.size() <= 256) {
            return;
        }
        List<Map.Entry> oldest = this.cache.entrySet().stream().sorted(Comparator.comparingLong(e -> ((Entry)e.getValue()).touchedAt)).limit(Math.max(1, this.cache.size() - 256)).toList();
        for (Map.Entry entry : oldest) {
            if (((Entry)entry.getValue()).expiresAt == 0L) continue;
            this.cache.remove(entry.getKey(), entry.getValue());
        }
    }

    public int cachedCount() {
        return this.cache.size();
    }

    public void clearCache() {
        this.cache.clear();
    }

    public void shutdown() {
        this.workers.shutdownNow();
        try {
            this.workers.awaitTermination(2L, TimeUnit.SECONDS);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        this.cache.clear();
    }

    public record Result(State state, SyncedLyrics lyrics) {
        private static final Result SEARCHING = new Result(State.SEARCHING, null);
        private static final Result MISSING = new Result(State.MISSING, null);

        public boolean isFound() {
            return this.state == State.FOUND && this.lyrics != null;
        }
    }

    public static enum State {
        SEARCHING,
        FOUND,
        MISSING;

    }

    private static final class Entry {
        volatile State state = State.SEARCHING;
        volatile SyncedLyrics lyrics;
        volatile long expiresAt;
        volatile long touchedAt = System.currentTimeMillis();

        private Entry() {
        }
    }
}

