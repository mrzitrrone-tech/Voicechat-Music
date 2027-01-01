/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.youtube;

import dev.valkdz.cdisc.audio.media.MediaInput;
import dev.valkdz.cdisc.audio.source.youtube.SabrInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.function.Supplier;

public final class SabrSeekableInputStream
extends MediaInput {
    private static final int REWIND_WINDOW = 262144;
    private final long contentLength;
    private final Supplier<? extends InputStream> opener;
    private InputStream delegate;
    private long position;
    private byte[] rewind;
    private int rewindHeld;
    private int rewindCursor = -1;

    public SabrSeekableInputStream(long contentLength, Supplier<? extends InputStream> opener) {
        this.contentLength = contentLength;
        this.opener = opener;
    }

    private InputStream delegate() {
        if (this.delegate == null) {
            this.delegate = this.opener.get();
        }
        return this.delegate;
    }

    @Override
    public long position() {
        return this.position;
    }

    @Override
    public long length() {
        return this.contentLength;
    }

    @Override
    public boolean canSeek() {
        return true;
    }

    @Override
    public void seek(long target) throws IOException {
        if (target < this.position) {
            if (this.canRewindTo(target)) {
                this.rewindCursor = (int)target;
                this.position = target;
                return;
            }
            this.restart();
        }
        this.skipFully(target - this.position);
    }

    private boolean canRewindTo(long target) {
        return this.rewind != null && target <= (long)this.rewindHeld && this.position <= (long)this.rewindHeld;
    }

    private void restart() throws IOException {
        if (this.delegate != null) {
            this.delegate.close();
        }
        this.delegate = null;
        this.position = 0L;
        this.rewindHeld = 0;
        this.rewindCursor = -1;
    }

    private boolean replaying() {
        return this.rewindCursor >= 0 && this.rewindCursor < this.rewindHeld;
    }

    @Override
    public int read(byte[] destination, int offset, int length) throws IOException {
        if (length == 0) {
            return 0;
        }
        if (this.replaying()) {
            int taken = Math.min(length, this.rewindHeld - this.rewindCursor);
            System.arraycopy(this.rewind, this.rewindCursor, destination, offset, taken);
            this.rewindCursor += taken;
            this.position += (long)taken;
            if (this.rewindCursor >= this.rewindHeld) {
                this.rewindCursor = -1;
            }
            return taken;
        }
        this.rewindCursor = -1;
        int taken = this.delegate().read(destination, offset, length);
        if (taken > 0) {
            this.capture(destination, offset, taken);
            this.position += (long)taken;
        }
        return taken;
    }

    private void capture(byte[] source, int offset, int length) {
        if (this.position != (long)this.rewindHeld || this.rewindHeld >= 262144) {
            return;
        }
        if (this.rewind == null) {
            this.rewind = new byte[262144];
        }
        int room = Math.min(length, 262144 - this.rewindHeld);
        System.arraycopy(source, offset, this.rewind, this.rewindHeld, room);
        this.rewindHeld += room;
    }

    public String truncation() {
        String string;
        InputStream inputStream = this.delegate;
        if (inputStream instanceof SabrInputStream) {
            SabrInputStream sabr = (SabrInputStream)inputStream;
            string = sabr.truncation();
        } else {
            string = null;
        }
        return string;
    }

    public boolean notAttested() {
        SabrInputStream sabr;
        InputStream inputStream = this.delegate;
        return inputStream instanceof SabrInputStream && (sabr = (SabrInputStream)inputStream).notAttested();
    }

    @Override
    public void close() throws IOException {
        this.rewind = null;
        this.rewindHeld = 0;
        this.rewindCursor = -1;
        if (this.delegate != null) {
            this.delegate.close();
            this.delegate = null;
        }
    }
}

