/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media;

import dev.valkdz.cdisc.audio.media.MediaInput;
import java.io.EOFException;
import java.io.IOException;

public final class MediaReader {
    public static final int MAX_BLOCK = 0x4000000;
    private final MediaInput input;
    private final byte[] buffer;
    private long bufferStart;
    private int fill;
    private int at;

    public MediaReader(MediaInput input) {
        this(input, 32768);
    }

    public MediaReader(MediaInput input, int bufferSize) {
        this.input = input;
        this.buffer = new byte[bufferSize];
        this.bufferStart = input.position();
    }

    public MediaInput input() {
        return this.input;
    }

    public long position() {
        return this.bufferStart + (long)this.at;
    }

    public long length() {
        return this.input.length();
    }

    public boolean canSeek() {
        return this.input.canSeek();
    }

    public long remaining() {
        long length = this.length();
        return length < 0L ? Long.MAX_VALUE : length - this.position();
    }

    public void seek(long target) throws IOException {
        if (target >= this.bufferStart && target <= this.bufferStart + (long)this.fill) {
            this.at = (int)(target - this.bufferStart);
            return;
        }
        long here = this.position();
        if (target > here && !this.input.canSeek()) {
            this.skip(target - here);
            return;
        }
        this.input.seek(target);
        this.bufferStart = target;
        this.fill = 0;
        this.at = 0;
    }

    private boolean refill() throws IOException {
        if (this.at < this.fill) {
            return true;
        }
        this.bufferStart += (long)this.fill;
        this.fill = 0;
        this.at = 0;
        int taken = this.input.read(this.buffer, 0, this.buffer.length);
        if (taken <= 0) {
            return false;
        }
        this.fill = taken;
        return true;
    }

    public boolean eof() throws IOException {
        return !this.refill();
    }

    public int read(byte[] out, int offset, int length) throws IOException {
        if (length == 0) {
            return 0;
        }
        if (this.at >= this.fill) {
            if (length >= this.buffer.length) {
                this.bufferStart += (long)this.fill;
                this.fill = 0;
                this.at = 0;
                int taken = this.input.read(out, offset, length);
                if (taken > 0) {
                    this.bufferStart += (long)taken;
                }
                return taken;
            }
            if (!this.refill()) {
                return -1;
            }
        }
        int taken = Math.min(length, this.fill - this.at);
        System.arraycopy(this.buffer, this.at, out, offset, taken);
        this.at += taken;
        return taken;
    }

    public void readFully(byte[] out, int offset, int length) throws IOException {
        while (length > 0) {
            int taken = this.read(out, offset, length);
            if (taken < 0) {
                throw new EOFException("The stream ended " + length + " bytes early");
            }
            offset += taken;
            length -= taken;
        }
    }

    public byte[] bytes(int count) throws IOException {
        this.checkSize(count);
        byte[] out = new byte[count];
        this.readFully(out, 0, count);
        return out;
    }

    private void checkSize(long count) throws IOException {
        if (count < 0L || count > 0x4000000L) {
            throw new IOException("Implausible block size " + count);
        }
        if (count > this.remaining()) {
            throw new EOFException("A block of " + count + " bytes runs past the end");
        }
    }

    public int readAtMost(byte[] out, int offset, int length) throws IOException {
        int total;
        int taken;
        for (total = 0; total < length && (taken = this.read(out, offset + total, length - total)) >= 0; total += taken) {
        }
        return total;
    }

    public void skip(long count) throws IOException {
        while (count > 0L) {
            if (this.at < this.fill) {
                int taken = (int)Math.min(count, (long)(this.fill - this.at));
                this.at += taken;
                count -= (long)taken;
                continue;
            }
            if (this.input.canSeek()) {
                this.seek(this.position() + count);
                return;
            }
            if (this.refill()) continue;
            throw new EOFException("The stream ended while skipping");
        }
    }

    public int u8() throws IOException {
        if (this.at >= this.fill && !this.refill()) {
            throw new EOFException();
        }
        return this.buffer[this.at++] & 0xFF;
    }

    public int u16() throws IOException {
        return this.u8() << 8 | this.u8();
    }

    public int u24() throws IOException {
        return this.u16() << 8 | this.u8();
    }

    public long u32() throws IOException {
        return (long)this.u16() << 16 | (long)this.u16();
    }

    public int s32() throws IOException {
        return (int)this.u32();
    }

    public long u64() throws IOException {
        return this.u32() << 32 | this.u32();
    }

    public int u16le() throws IOException {
        return this.u8() | this.u8() << 8;
    }

    public int u24le() throws IOException {
        return this.u16le() | this.u8() << 16;
    }

    public long u32le() throws IOException {
        return (long)this.u16le() & 0xFFFFL | (long)this.u16le() << 16;
    }

    public long u64le() throws IOException {
        return this.u32le() | this.u32le() << 32;
    }

    public int peek(byte[] out, int length) throws IOException {
        if (this.fill - this.at < length) {
            int taken;
            if (this.at > 0) {
                System.arraycopy(this.buffer, this.at, this.buffer, 0, this.fill - this.at);
                this.bufferStart += (long)this.at;
                this.fill -= this.at;
                this.at = 0;
            }
            while (this.fill < length && this.fill < this.buffer.length && (taken = this.input.read(this.buffer, this.fill, this.buffer.length - this.fill)) > 0) {
                this.fill += taken;
            }
        }
        int available = Math.min(length, this.fill - this.at);
        System.arraycopy(this.buffer, this.at, out, 0, available);
        return available;
    }
}

