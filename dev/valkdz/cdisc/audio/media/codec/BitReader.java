/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media.codec;

import dev.valkdz.cdisc.audio.media.codec.BitSource;

public final class BitReader
implements BitSource {
    private byte[] data;
    private int start;
    private int end;
    private long position;

    public BitReader() {
    }

    public BitReader(byte[] data) {
        this.reset(data, 0, data.length);
    }

    public BitReader reset(byte[] data, int offset, int length) {
        this.data = data;
        this.start = offset;
        this.end = offset + length;
        this.position = (long)offset * 8L;
        return this;
    }

    public int read(int bits) {
        int value = 0;
        for (int i = 0; i < bits; ++i) {
            value = value << 1 | this.bit();
        }
        return value;
    }

    public long readLong(int bits) {
        long value = 0L;
        for (int i = 0; i < bits; ++i) {
            value = value << 1 | (long)this.bit();
        }
        return value;
    }

    @Override
    public int bit() {
        int index = (int)(this.position >> 3);
        if (index >= this.end) {
            ++this.position;
            return 0;
        }
        int value = this.data[index] >> 7 - (int)(this.position & 7L) & 1;
        ++this.position;
        return value;
    }

    public boolean flag() {
        return this.bit() != 0;
    }

    public void skip(long bits) {
        this.position += bits;
    }

    public void byteAlign() {
        this.position = this.position + 7L & 0xFFFFFFFFFFFFFFF8L;
    }

    public long bitPosition() {
        return this.position - (long)this.start * 8L;
    }

    public long bitsLeft() {
        return (long)this.end * 8L - this.position;
    }

    public boolean overrun() {
        return this.position > (long)this.end * 8L;
    }
}

