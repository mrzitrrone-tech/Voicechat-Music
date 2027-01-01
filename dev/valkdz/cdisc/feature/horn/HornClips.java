/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.feature.horn;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.audio.player.AudioFrame;
import dev.valkdz.cdisc.audio.player.AudioLoadResultHandler;
import dev.valkdz.cdisc.audio.player.AudioPlayer;
import dev.valkdz.cdisc.audio.player.AudioPlaylist;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.LoadException;
import dev.valkdz.cdisc.audio.source.TrackLoader;
import dev.valkdz.cdisc.disc.ItemUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

final class HornClips {
    static final long FRAME_MS = 20L;
    private static final long CACHE_BYTES = 0x4000000L;
    private static final long DECODE_TIMEOUT_MS = 30000L;
    private static final long RETRY_AFTER_MS = 30000L;
    private final Main plugin;
    private final Map<String, Clip> cache = new LinkedHashMap<String, Clip>(16, 0.75f, true);
    private final ExecutorService decoders = Executors.newFixedThreadPool(2, r -> {
        Thread thread = new Thread(r, "cdisc-horn-decode");
        thread.setDaemon(true);
        return thread;
    });

    HornClips(Main plugin) {
        this.plugin = plugin;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    Clip get(ItemUtils.DiscData data, long clipMs) {
        Clip clip;
        TrackLoader loader = this.plugin.getAudioPlayerManager().getTrackLoader();
        int volume = this.plugin.cdiscConfig().getVolume();
        String key = String.join((CharSequence)"\n", data.query(), String.valueOf(data.fallback()), String.valueOf(data.fetch()), String.valueOf(volume), String.valueOf(clipMs));
        Map<String, Clip> map = this.cache;
        synchronized (map) {
            clip = this.cache.get(key);
            if (!(clip == null || clip.failed && System.currentTimeMillis() - clip.finishedAt > 30000L)) {
                return clip;
            }
            clip = new Clip(clipMs);
            this.cache.put(key, clip);
        }
        String resolved = loader.resolveQuery(data.query());
        if (resolved == null) {
            this.finish(clip);
        } else {
            this.load(clip, resolved, data.fetch(), data.fallback(), data.title(), data.author(), volume);
        }
        return clip;
    }

    private void load(final Clip clip, String resolved, String fetch, final String fallback, final String title, final String author, final int volume) {
        final TrackLoader loader = this.plugin.getAudioPlayerManager().getTrackLoader();
        loader.load(resolved, fetch, title, author, new AudioLoadResultHandler(){
            final /* synthetic */ HornClips this$0;
            {
                this.this$0 = this$0;
            }

            @Override
            public void trackLoaded(AudioTrack track) {
                this.this$0.decoders.submit(() -> this.this$0.decode(clip, track, volume));
            }

            @Override
            public void playlistLoaded(AudioPlaylist playlist) {
                if (playlist.getTracks().isEmpty()) {
                    this.noMatches();
                } else {
                    this.trackLoaded(playlist.getTracks().get(0));
                }
            }

            @Override
            public void noMatches() {
                this.retryOrFail();
            }

            @Override
            public void loadFailed(LoadException e) {
                this.retryOrFail();
            }

            private void retryOrFail() {
                String next;
                String string = next = fallback == null ? null : loader.resolveQuery(fallback);
                if (next != null) {
                    this.this$0.load(clip, next, null, null, title, author, volume);
                } else {
                    this.this$0.finish(clip);
                }
            }
        });
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private void decode(Clip clip, AudioTrack track, int volume) {
        AudioPlayer player = this.plugin.getAudioPlayerManager().getTrackLoader().createPlayer();
        long deadline = System.currentTimeMillis() + 30000L;
        try {
            player.setVolume(volume);
            player.playTrack(track);
            while (clip.frames.size() < clip.wanted && System.currentTimeMillis() < deadline) {
                AudioFrame frame;
                try {
                    frame = player.provide(250L, TimeUnit.MILLISECONDS);
                }
                catch (TimeoutException e) {
                    frame = null;
                }
                if (frame == null) {
                    if (player.getPlayingTrack() != null) continue;
                    break;
                }
                if (frame.isTerminator()) {
                    break;
                }
                clip.frames.add(frame.getData());
                clip.bytes += (long)frame.getDataLength();
            }
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        catch (RuntimeException e) {
            this.plugin.getLogger().warning("[CDisc] Could not decode a goat horn sound: " + e.getMessage());
        }
        finally {
            player.destroy();
            this.finish(clip);
        }
    }

    private void finish(Clip clip) {
        clip.failed = clip.frames.isEmpty();
        clip.finishedAt = System.currentTimeMillis();
        clip.done = true;
        this.trim();
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private void trim() {
        Map<String, Clip> map = this.cache;
        synchronized (map) {
            long total = 0L;
            for (Clip clip : this.cache.values()) {
                total += clip.bytes;
            }
            Iterator<Clip> eldestFirst = this.cache.values().iterator();
            while (total > 0x4000000L && eldestFirst.hasNext()) {
                Clip clip;
                clip = eldestFirst.next();
                if (!clip.done) continue;
                total -= clip.bytes;
                eldestFirst.remove();
            }
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    void shutdown() {
        this.decoders.shutdownNow();
        Map<String, Clip> map = this.cache;
        synchronized (map) {
            this.cache.clear();
        }
    }

    static final class Clip {
        private final List<byte[]> frames = Collections.synchronizedList(new ArrayList());
        final int wanted;
        private volatile boolean done;
        private volatile boolean failed;
        private volatile long finishedAt;
        private volatile long bytes;

        Clip(long clipMs) {
            this.wanted = (int)Math.max(1L, (clipMs + 20L - 1L) / 20L);
        }

        int available() {
            return this.frames.size();
        }

        byte[] frame(int index) {
            return this.frames.get(index);
        }

        boolean done() {
            return this.done;
        }

        boolean failed() {
            return this.failed;
        }
    }
}

