/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.youtube;

import dev.valkdz.cdisc.audio.media.MediaInput;
import dev.valkdz.cdisc.audio.player.HttpStream;
import java.io.IOException;

final class PrerollStream
extends MediaInput {
    private final HttpStream preview;
    private final HttpStream full;
    private final long usableAt;
    private HttpStream current;

    PrerollStream(HttpStream preview, HttpStream full, long usableAt) {
        this.preview = preview;
        this.full = full;
        this.usableAt = usableAt;
        this.current = preview;
    }

    @Override
    public int read(byte[] buffer, int offset, int count) throws IOException {
        if (this.current == this.preview && System.currentTimeMillis() >= this.usableAt) {
            this.moveOver();
        }
        if (this.current == this.preview) {
            try {
                return this.preview.read(buffer, offset, count);
            }
            catch (IOException cut) {
                this.waitForFull();
                this.moveOver();
            }
        }
        return this.full.read(buffer, offset, count);
    }

    private void moveOver() throws IOException {
        long at = this.preview.position();
        this.preview.close();
        this.full.seek(at);
        this.current = this.full;
    }

    private void waitForFull() throws IOException {
        long left = this.usableAt - System.currentTimeMillis();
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

    @Override
    public long position() {
        return this.current.position();
    }

    @Override
    public long length() {
        return this.full.length();
    }

    @Override
    public boolean canSeek() {
        return this.full.canSeek();
    }

    @Override
    public void seek(long target) throws IOException {
        this.current.seek(target);
    }

    @Override
    public void close() {
        this.preview.close();
        this.full.close();
    }
}

