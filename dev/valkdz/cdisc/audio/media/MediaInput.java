/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media;

import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;

public abstract class MediaInput
extends InputStream {
    public abstract long position();

    public long length() {
        return -1L;
    }

    public boolean canSeek() {
        return false;
    }

    public void seek(long target) throws IOException {
        long at = this.position();
        if (target < at) {
            throw new IOException("This stream cannot go back to byte " + target);
        }
        this.skipFully(target - at);
    }

    @Override
    public int read() throws IOException {
        byte[] one = new byte[1];
        return this.read(one, 0, 1) < 0 ? -1 : one[0] & 0xFF;
    }

    @Override
    public long skip(long count) throws IOException {
        long skipped;
        int taken;
        byte[] scratch = new byte[(int)Math.min(8192L, Math.max(1L, count))];
        for (skipped = 0L; skipped < count && (taken = this.read(scratch, 0, (int)Math.min((long)scratch.length, count - skipped))) >= 0; skipped += (long)taken) {
        }
        return skipped;
    }

    public void skipFully(long count) throws IOException {
        if (this.skip(count) < count) {
            throw new EOFException("The stream ended while skipping");
        }
    }

    public static MediaInput of(byte[] data) {
        return new Bytes(data);
    }

    public static MediaInput of(File file) throws IOException {
        return new FileInput(file);
    }

    public static MediaInput of(InputStream stream, long length) {
        MediaInput mediaInput;
        if (stream instanceof MediaInput) {
            MediaInput media = (MediaInput)stream;
            mediaInput = media;
        } else {
            mediaInput = new Sequential(stream, length);
        }
        return mediaInput;
    }

    private static final class Bytes
    extends MediaInput {
        private final byte[] data;
        private int at;

        Bytes(byte[] data) {
            this.data = data;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) {
            if (length == 0) {
                return 0;
            }
            if (this.at >= this.data.length) {
                return -1;
            }
            int taken = Math.min(length, this.data.length - this.at);
            System.arraycopy(this.data, this.at, buffer, offset, taken);
            this.at += taken;
            return taken;
        }

        @Override
        public long skip(long count) {
            long taken = Math.max(0L, Math.min(count, (long)(this.data.length - this.at)));
            this.at += (int)taken;
            return taken;
        }

        @Override
        public long position() {
            return this.at;
        }

        @Override
        public long length() {
            return this.data.length;
        }

        @Override
        public boolean canSeek() {
            return true;
        }

        @Override
        public void seek(long target) {
            this.at = (int)Math.max(0L, Math.min(target, (long)this.data.length));
        }
    }

    private static final class FileInput
    extends MediaInput {
        private final RandomAccessFile file;
        private final long length;
        private final byte[] buffer = new byte[65536];
        private long bufferStart;
        private int bufferFill;
        private long at;

        FileInput(File source) throws IOException {
            this.file = new RandomAccessFile(source, "r");
            this.length = this.file.length();
        }

        @Override
        public int read(byte[] out, int offset, int count) throws IOException {
            if (count == 0) {
                return 0;
            }
            if (this.at >= this.length) {
                return -1;
            }
            if (this.at < this.bufferStart || this.at >= this.bufferStart + (long)this.bufferFill) {
                this.file.seek(this.at);
                this.bufferStart = this.at;
                this.bufferFill = Math.max(0, this.file.read(this.buffer, 0, this.buffer.length));
                if (this.bufferFill == 0) {
                    return -1;
                }
            }
            int from = (int)(this.at - this.bufferStart);
            int taken = Math.min(count, this.bufferFill - from);
            System.arraycopy(this.buffer, from, out, offset, taken);
            this.at += (long)taken;
            return taken;
        }

        @Override
        public long skip(long count) {
            long taken = Math.max(0L, Math.min(count, this.length - this.at));
            this.at += taken;
            return taken;
        }

        @Override
        public long position() {
            return this.at;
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
            this.at = Math.max(0L, Math.min(target, this.length));
        }

        @Override
        public void close() throws IOException {
            this.file.close();
        }
    }

    private static final class Sequential
    extends MediaInput {
        private final InputStream stream;
        private final long length;
        private long at;

        Sequential(InputStream stream, long length) {
            this.stream = stream;
            this.length = length;
        }

        @Override
        public int read(byte[] buffer, int offset, int count) throws IOException {
            int taken = this.stream.read(buffer, offset, count);
            if (taken > 0) {
                this.at += (long)taken;
            }
            return taken;
        }

        @Override
        public long position() {
            return this.at;
        }

        @Override
        public long length() {
            return this.length;
        }

        @Override
        public void close() throws IOException {
            this.stream.close();
        }
    }
}

