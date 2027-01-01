/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.player;

import dev.valkdz.cdisc.audio.player.AudioFrame;
import dev.valkdz.cdisc.audio.player.AudioPlayer;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.LoadException;
import dev.valkdz.cdisc.audio.player.Playback;
import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

final class TrackExecutor
implements Runnable {
    static final int BUFFER_FRAMES = 500;
    final AudioTrack track;
    private final AudioPlayer player;
    final ArrayBlockingQueue<AudioFrame> queue = new ArrayBlockingQueue(500);
    private final List<Closeable> resources = new ArrayList<Closeable>();
    private volatile boolean stopped;
    private volatile long pendingSeek = -1L;
    private volatile long shownPosition = -1L;
    private volatile long lastTimecode;
    volatile boolean finished;
    volatile LoadException failure;
    volatile long lastFrameAt = System.nanoTime();
    volatile boolean stuckReported;
    private Thread thread;

    TrackExecutor(AudioTrack track, AudioPlayer player) {
        this.track = track;
        this.player = player;
        this.lastTimecode = track.startPosition();
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    @Override
    public void run() {
        TrackExecutor trackExecutor = this;
        synchronized (trackExecutor) {
            this.thread = Thread.currentThread();
        }
        long start = this.track.startPosition();
        try {
            while (!this.stopped) {
                Playback playback2 = new Playback(this, start);
                try {
                    this.track.process(playback2);
                }
                catch (SeekRequested seek) {
                    start = this.takeSeek();
                    if (start >= 0L) continue;
                    start = playback2.positionMs();
                    continue;
                }
                finally {
                    this.closeResources();
                    continue;
                }
                if (!this.awaitSeek()) {
                    break;
                }
                start = this.takeSeek();
            }
        }
        catch (Stopped playback2) {
            this.closeResources();
            this.finished = true;
            TrackExecutor playback2 = this;
            synchronized (playback2) {
                this.thread = null;
            }
        }
        catch (InterruptedException e) {
            if (!this.stopped) {
                this.fail(new LoadException("The track was interrupted", e));
            }
        }
        catch (LoadException e) {
            if (!this.stopped) {
                this.fail(e);
            }
        }
        catch (Throwable t) {
            if (!this.stopped) {
                this.fail(new LoadException(t.getMessage() == null ? t.toString() : t.getMessage(), t));
            }
        }
        finally {
            this.closeResources();
            this.finished = true;
            TrackExecutor e = this;
            synchronized (e) {
                this.thread = null;
            }
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private boolean awaitSeek() throws InterruptedException {
        while (true) {
            TrackExecutor trackExecutor = this;
            synchronized (trackExecutor) {
                if (this.stopped) {
                    return false;
                }
                if (this.pendingSeek >= 0L) {
                    return true;
                }
                if (this.queue.isEmpty()) {
                    this.finished = true;
                    return false;
                }
            }
            Thread.sleep(20L);
        }
    }

    private void fail(LoadException e) {
        this.failure = e;
        this.player.trackException(this.track, e);
    }

    long position() {
        long seek = this.pendingSeek;
        if (seek >= 0L) {
            return seek;
        }
        long shown = this.shownPosition;
        return shown >= 0L ? shown : this.lastTimecode;
    }

    synchronized void seek(long ms) {
        this.shownPosition = ms;
        this.pendingSeek = ms;
        this.queue.clear();
        this.lastFrameAt = System.nanoTime();
    }

    synchronized long takeSeek() {
        long seek = this.pendingSeek;
        this.pendingSeek = -1L;
        this.queue.clear();
        return seek;
    }

    boolean stopped() {
        return this.stopped;
    }

    void checkpoint() {
        if (this.stopped) {
            throw new Stopped();
        }
        if (this.pendingSeek >= 0L) {
            throw new SeekRequested();
        }
    }

    void offer(byte[] data, long timecode) throws InterruptedException {
        AudioFrame frame = new AudioFrame(data, timecode);
        do {
            this.checkpoint();
        } while (!this.queue.offer(frame, 50L, TimeUnit.MILLISECONDS));
    }

    void provided(AudioFrame frame) {
        this.lastTimecode = frame.getTimecode();
        long shown = this.shownPosition;
        if (shown >= 0L && this.pendingSeek < 0L && Math.abs(frame.getTimecode() - shown) <= 3000L) {
            this.shownPosition = -1L;
        }
        this.lastFrameAt = System.nanoTime();
        this.stuckReported = false;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    void register(Closeable resource) {
        List<Closeable> list = this.resources;
        synchronized (list) {
            if (!this.stopped) {
                this.resources.add(resource);
                return;
            }
        }
        TrackExecutor.close(resource);
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private void closeResources() {
        ArrayList<Closeable> open;
        List<Closeable> list = this.resources;
        synchronized (list) {
            if (this.resources.isEmpty()) {
                return;
            }
            open = new ArrayList<Closeable>(this.resources);
            this.resources.clear();
        }
        for (Closeable resource : open) {
            TrackExecutor.close(resource);
        }
    }

    private static void close(Closeable resource) {
        try {
            resource.close();
        }
        catch (IOException | RuntimeException exception) {
            // empty catch block
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    void stop() {
        this.stopped = true;
        this.queue.clear();
        this.closeResources();
        TrackExecutor trackExecutor = this;
        synchronized (trackExecutor) {
            if (this.thread != null) {
                this.thread.interrupt();
            }
        }
    }

    static final class SeekRequested
    extends RuntimeException {
        SeekRequested() {
            super(null, null, false, false);
        }
    }

    static final class Stopped
    extends RuntimeException {
        Stopped() {
            super(null, null, false, false);
        }
    }
}

