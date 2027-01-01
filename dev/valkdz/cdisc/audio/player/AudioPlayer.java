/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.player;

import dev.valkdz.cdisc.audio.player.AudioEventAdapter;
import dev.valkdz.cdisc.audio.player.AudioFrame;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.AudioTrackEndReason;
import dev.valkdz.cdisc.audio.player.LoadException;
import dev.valkdz.cdisc.audio.player.TrackExecutor;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class AudioPlayer {
    private static final long STUCK_THRESHOLD_MS = 10000L;
    private static final long STUCK_THRESHOLD_NS = TimeUnit.MILLISECONDS.toNanos(10000L);
    private static final Logger LOG = Logger.getLogger("CDisc");
    private static final ExecutorService THREADS = Executors.newCachedThreadPool(r -> {
        Thread thread = new Thread(r, "cdisc-track");
        thread.setDaemon(true);
        return thread;
    });
    private final List<AudioEventAdapter> listeners = new CopyOnWriteArrayList<AudioEventAdapter>();
    private final Object transition = new Object();
    private volatile TrackExecutor current;
    private volatile boolean paused;
    private volatile int volume = 100;

    public void addListener(AudioEventAdapter listener) {
        this.listeners.add(listener);
    }

    public void removeListener(AudioEventAdapter listener) {
        this.listeners.remove(listener);
    }

    public AudioTrack getPlayingTrack() {
        TrackExecutor executor = this.current;
        return executor == null ? null : executor.track;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public void playTrack(AudioTrack track) {
        Object object = this.transition;
        synchronized (object) {
            TrackExecutor previous;
            TrackExecutor next = null;
            AudioPlayer audioPlayer = this;
            synchronized (audioPlayer) {
                previous = this.current;
                if (track != null) {
                    next = new TrackExecutor(track, this);
                    track.bind(next);
                }
                this.current = next;
            }
            if (previous != null) {
                previous.stop();
                this.fireEnd(previous.track, AudioTrackEndReason.REPLACED);
            }
            if (next != null) {
                for (AudioEventAdapter listener : this.listeners) {
                    try {
                        listener.onTrackStart(this, track);
                    }
                    catch (RuntimeException e) {
                        LOG.log(Level.WARNING, "[CDisc] A track start listener failed", e);
                    }
                }
                THREADS.execute(next);
            }
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public void stopTrack() {
        Object object = this.transition;
        synchronized (object) {
            TrackExecutor previous;
            AudioPlayer audioPlayer = this;
            synchronized (audioPlayer) {
                previous = this.current;
                this.current = null;
            }
            if (previous != null) {
                previous.stop();
                this.fireEnd(previous.track, AudioTrackEndReason.STOPPED);
            }
        }
    }

    public void destroy() {
        this.stopTrack();
        this.listeners.clear();
    }

    public boolean isPaused() {
        return this.paused;
    }

    public void setPaused(boolean paused) {
        this.paused = paused;
        TrackExecutor executor = this.current;
        if (executor != null) {
            executor.lastFrameAt = System.nanoTime();
        }
    }

    public int getVolume() {
        return this.volume;
    }

    public void setVolume(int volume) {
        this.volume = Math.max(0, Math.min(1000, volume));
    }

    public AudioFrame provide() {
        if (this.paused) {
            return null;
        }
        TrackExecutor executor = this.current;
        if (executor == null) {
            return null;
        }
        AudioFrame frame = executor.queue.poll();
        if (frame != null) {
            return this.deliver(executor, frame);
        }
        return this.idle(executor);
    }

    public AudioFrame provide(long timeout, TimeUnit unit) throws TimeoutException, InterruptedException {
        long deadline = System.nanoTime() + unit.toNanos(timeout);
        do {
            TrackExecutor executor;
            if ((executor = this.current) == null) {
                return null;
            }
            if (!this.paused) {
                long left = deadline - System.nanoTime();
                AudioFrame frame = executor.queue.poll(Math.max(0L, Math.min(left, 20000000L)), TimeUnit.NANOSECONDS);
                if (frame != null) {
                    return this.deliver(executor, frame);
                }
                AudioFrame ended = this.idle(executor);
                if (ended != null) {
                    return ended;
                }
                if (this.current == executor) continue;
                return null;
            }
            Thread.sleep(5L);
        } while (System.nanoTime() < deadline);
        throw new TimeoutException();
    }

    private AudioFrame deliver(TrackExecutor executor, AudioFrame frame) {
        executor.provided(frame);
        int v = this.volume;
        if (v == 100) {
            return frame;
        }
        byte[] data = frame.getData();
        int i = 0;
        while (i + 1 < data.length) {
            short s = (short)(data[i] & 0xFF | data[i + 1] << 8);
            int scaled = Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, s * v / 100));
            data[i] = (byte)scaled;
            data[i + 1] = (byte)(scaled >> 8);
            i += 2;
        }
        return frame;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private AudioFrame idle(TrackExecutor executor) {
        if (executor.finished && executor.queue.isEmpty()) {
            boolean ended;
            AudioPlayer audioPlayer = this;
            synchronized (audioPlayer) {
                boolean bl = ended = this.current == executor;
                if (ended) {
                    this.current = null;
                }
            }
            if (ended) {
                this.fireEnd(executor.track, executor.failure != null ? AudioTrackEndReason.LOAD_FAILED : AudioTrackEndReason.FINISHED);
            }
            return null;
        }
        if (!executor.stuckReported && System.nanoTime() - executor.lastFrameAt > STUCK_THRESHOLD_NS) {
            executor.stuckReported = true;
            for (AudioEventAdapter listener : this.listeners) {
                try {
                    listener.onTrackStuck(this, executor.track, 10000L);
                }
                catch (RuntimeException e) {
                    LOG.log(Level.WARNING, "[CDisc] A track stuck listener failed", e);
                }
            }
        }
        return null;
    }

    void trackException(AudioTrack track, LoadException exception) {
        for (AudioEventAdapter listener : this.listeners) {
            try {
                listener.onTrackException(this, track, exception);
            }
            catch (RuntimeException e) {
                LOG.log(Level.WARNING, "[CDisc] A track exception listener failed", e);
            }
        }
    }

    private void fireEnd(AudioTrack track, AudioTrackEndReason reason) {
        for (AudioEventAdapter listener : this.listeners) {
            try {
                listener.onTrackEnd(this, track, reason);
            }
            catch (RuntimeException e) {
                LOG.log(Level.WARNING, "[CDisc] A track end listener failed", e);
            }
        }
    }
}

