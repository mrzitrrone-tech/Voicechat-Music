/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.player;

import dev.valkdz.cdisc.audio.media.MediaInput;
import java.io.IOException;

public final class PreloadingInput
extends MediaInput {
    private static final int STEP = 65536;
    private static final long WAIT_AHEAD = 524288L;
    private static final long WAIT_SLICE_MS = 50L;
    private static volatile long limitBytes;
    private final MediaInput source;
    private final long length;
    private final Object sourceLock = new Object();
    private final Object progress = new Object();
    private volatile byte[] cache;
    private volatile int filled;
    private volatile boolean loading = true;
    private volatile boolean closed;
    private long position;

    private PreloadingInput(MediaInput source, int capacity, long length) {
        this.source = source;
        this.length = length;
        this.cache = new byte[capacity];
        Thread.ofVirtual().name("cdisc-preload").start(this::load);
    }

    public static void setLimitBytes(long bytes) {
        limitBytes = Math.max(0L, bytes);
    }

    public static MediaInput wrap(MediaInput input) {
        long limit = limitBytes;
        if (limit <= 0L || input instanceof PreloadingInput || !input.canSeek()) {
            return input;
        }
        long length = input.length();
        if (length <= 0L || input.position() != 0L) {
            return input;
        }
        return new PreloadingInput(input, (int)Math.min(Math.min(limit, length), 0x7FFFFFF7L), length);
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     * Enabled aggressive block sorting
     * Enabled unnecessary exception pruning
     * Enabled aggressive exception aggregation
     * Converted monitor instructions to comments
     * Lifted jumps to return sites
     */
    private void load() {
        try {
            byte[] target;
            while (!this.closed && (target = this.cache) != null && this.filled < target.length) {
                Object object = this.sourceLock;
                // MONITORENTER : object
                if (this.closed) {
                    // MONITOREXIT : object
                    break;
                }
                if (this.source.position() != (long)this.filled) {
                    this.source.seek(this.filled);
                }
                int taken = this.source.read(target, this.filled, Math.min(65536, target.length - this.filled));
                // MONITOREXIT : object
                if (taken < 0) break;
                this.filled += taken;
                object = this.progress;
                // MONITORENTER : object
                this.progress.notifyAll();
                // MONITOREXIT : object
            }
            this.loading = false;
            Object object = this.progress;
        }
        catch (IOException | RuntimeException exception) {
            this.loading = false;
            Object object = this.progress;
            // MONITORENTER : object
            this.progress.notifyAll();
            // MONITOREXIT : object
            return;
        }
        catch (Throwable throwable) {
            this.loading = false;
            Object object = this.progress;
            // MONITORENTER : object
            this.progress.notifyAll();
            // MONITOREXIT : object
            throw throwable;
        }
        // MONITORENTER : object
        this.progress.notifyAll();
        // MONITOREXIT : object
        return;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    @Override
    public int read(byte[] buffer, int offset, int count) throws IOException {
        if (count == 0) {
            return 0;
        }
        if (this.closed) {
            throw new IOException("The stream was closed");
        }
        if (this.position >= this.length) {
            return -1;
        }
        byte[] held = this.cache;
        if (held != null && this.position < (long)held.length && this.awaitCached(held.length)) {
            int taken = (int)Math.min((long)count, (long)this.filled - this.position);
            System.arraycopy(held, (int)this.position, buffer, offset, taken);
            this.position += (long)taken;
            return taken;
        }
        Object object = this.sourceLock;
        synchronized (object) {
            int taken;
            if (this.source.position() != this.position) {
                this.source.seek(this.position);
            }
            if ((taken = this.source.read(buffer, offset, count)) > 0) {
                this.position += (long)taken;
            }
            return taken;
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private boolean awaitCached(int capacity) throws IOException {
        Object object = this.progress;
        synchronized (object) {
            while ((long)this.filled <= this.position) {
                if (!this.loading || this.position - (long)this.filled > 524288L || this.position >= (long)capacity) {
                    return false;
                }
                try {
                    this.progress.wait(50L);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Interrupted while waiting for the preload", e);
                }
                if (!this.closed) continue;
                throw new IOException("The stream was closed");
            }
        }
        return true;
    }

    @Override
    public long skip(long count) {
        long taken = Math.max(0L, Math.min(count, this.length - this.position));
        this.position += taken;
        return taken;
    }

    @Override
    public long position() {
        return this.position;
    }

    @Override
    public long length() {
        return this.length;
    }

    @Override
    public boolean canSeek() {
        return true;
    }

    @Override
    public void seek(long target) {
        this.position = Math.max(0L, Math.min(target, this.length));
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    @Override
    public void close() throws IOException {
        this.closed = true;
        this.cache = null;
        this.source.close();
        Object object = this.progress;
        synchronized (object) {
            this.progress.notifyAll();
        }
    }
}

