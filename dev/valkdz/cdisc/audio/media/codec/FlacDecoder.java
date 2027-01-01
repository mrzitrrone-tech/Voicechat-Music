/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media.codec;

import dev.valkdz.cdisc.audio.media.AudioDecoder;
import dev.valkdz.cdisc.audio.media.Packet;
import dev.valkdz.cdisc.audio.media.codec.BitReader;
import java.io.IOException;

public final class FlacDecoder
implements AudioDecoder {
    private static final int[] BLOCK_SIZES = new int[]{0, 192, 576, 1152, 2304, 4608, 0, 0, 256, 512, 1024, 2048, 4096, 8192, 16384, 32768};
    private static final int[] SAMPLE_SIZES = new int[]{0, 8, 12, 0, 16, 20, 24, 32};
    private final int sampleRate;
    private final int channels;
    private final int bitsPerSample;
    private final int maxBlock;
    private final int outChannels;
    private final BitReader in = new BitReader();
    private int[][] samples;

    public FlacDecoder(byte[] streamInfo) throws IOException {
        if (streamInfo == null || streamInfo.length < 34) {
            throw new IOException("The FLAC stream has no STREAMINFO");
        }
        BitReader info = new BitReader(streamInfo);
        info.read(16);
        int max = info.read(16);
        info.read(24);
        info.read(24);
        this.sampleRate = info.read(20);
        this.channels = info.read(3) + 1;
        this.bitsPerSample = info.read(5) + 1;
        this.maxBlock = max > 0 ? max : 65535;
        this.outChannels = Math.min(this.channels, 2);
        this.samples = new int[this.channels][this.maxBlock];
    }

    @Override
    public int sampleRate() {
        return this.sampleRate;
    }

    @Override
    public int channels() {
        return this.outChannels;
    }

    @Override
    public int maxSamples() {
        return this.maxBlock;
    }

    @Override
    public void reset() {
    }

    @Override
    public int decode(Packet packet, float[][] out) throws IOException {
        int[] b;
        int bps;
        this.in.reset(packet.data(), packet.offset(), packet.length());
        int sync = this.in.read(15);
        if (sync != 32764) {
            throw new IOException("Lost FLAC frame sync");
        }
        this.in.read(1);
        int blockCode = this.in.read(4);
        int rateCode = this.in.read(4);
        int assignment = this.in.read(4);
        int sizeCode = this.in.read(3);
        this.in.read(1);
        this.readUtf8();
        int blockSize = BLOCK_SIZES[blockCode];
        if (blockCode == 6) {
            blockSize = this.in.read(8) + 1;
        } else if (blockCode == 7) {
            blockSize = this.in.read(16) + 1;
        }
        if (rateCode == 12) {
            this.in.read(8);
        } else if (rateCode == 13 || rateCode == 14) {
            this.in.read(16);
        }
        this.in.read(8);
        int n = bps = sizeCode == 0 ? this.bitsPerSample : SAMPLE_SIZES[sizeCode];
        if (blockSize <= 0 || bps <= 0) {
            throw new IOException("Bad FLAC frame header");
        }
        if (blockSize > this.samples[0].length) {
            this.samples = new int[this.channels][blockSize];
        }
        int frameChannels = assignment < 8 ? assignment + 1 : 2;
        for (int c = 0; c < frameChannels && c < this.channels; ++c) {
            int extra = assignment == 8 && c == 1 || assignment == 9 && c == 0 || assignment == 10 && c == 1 ? 1 : 0;
            this.subframe(this.samples[c], blockSize, bps + extra);
        }
        int[] a = this.samples[0];
        int[] nArray = b = this.channels > 1 ? this.samples[1] : this.samples[0];
        if (assignment == 8) {
            for (i = 0; i < blockSize; ++i) {
                b[i] = a[i] - b[i];
            }
        } else if (assignment == 9) {
            for (i = 0; i < blockSize; ++i) {
                int n2 = i;
                a[n2] = a[n2] + b[i];
            }
        } else if (assignment == 10) {
            for (i = 0; i < blockSize; ++i) {
                int mid = a[i];
                int side = b[i];
                mid = mid << 1 | side & 1;
                a[i] = mid + side >> 1;
                b[i] = mid - side >> 1;
            }
        }
        float scale = 1.0f / (float)(1L << bps - 1);
        int count = Math.min(blockSize, out[0].length);
        if (this.outChannels == 1 || frameChannels == 1) {
            for (i = 0; i < count; ++i) {
                float v = (float)this.samples[0][i] * scale;
                for (float[] row : out) {
                    row[i] = v;
                }
            }
        } else if (frameChannels == 2) {
            for (i = 0; i < count; ++i) {
                out[0][i] = (float)this.samples[0][i] * scale;
                out[1][i] = (float)this.samples[1][i] * scale;
            }
        } else {
            this.mixDown(frameChannels, count, scale, out);
        }
        return count;
    }

    private void mixDown(int n, int count, float scale, float[][] out) {
        float norm = scale / (1.0f + 0.7071f * (float)(n - 2) / 2.0f);
        for (int i = 0; i < count; ++i) {
            float left = this.samples[0][i];
            float right = this.samples[1][i];
            for (int c = 2; c < n; ++c) {
                if (n >= 6 && c == 3) continue;
                float v = (float)this.samples[c][i] * 0.7071f;
                if (c == 2) {
                    left += v;
                    right += v;
                    continue;
                }
                if ((c & 1) == 0) {
                    left += v;
                    continue;
                }
                right += v;
            }
            out[0][i] = left * norm;
            out[1][i] = right * norm;
        }
    }

    private void readUtf8() throws IOException {
        int first = this.in.read(8);
        int extra = 0;
        if ((first & 0x80) == 0) {
            return;
        }
        if ((first & 0xE0) == 192) {
            extra = 1;
        } else if ((first & 0xF0) == 224) {
            extra = 2;
        } else if ((first & 0xF8) == 240) {
            extra = 3;
        } else if ((first & 0xFC) == 248) {
            extra = 4;
        } else if ((first & 0xFE) == 252) {
            extra = 5;
        } else if (first == 254) {
            extra = 6;
        } else {
            throw new IOException("Bad FLAC frame number");
        }
        this.in.read(8 * extra);
    }

    private void subframe(int[] out, int n, int bps) throws IOException {
        int i;
        this.in.read(1);
        int type = this.in.read(6);
        int wasted = 0;
        if (this.in.flag()) {
            wasted = 1;
            while (!this.in.flag()) {
                ++wasted;
            }
            bps -= wasted;
        }
        if (type == 0) {
            int value = this.signed(bps);
            for (int i2 = 0; i2 < n; ++i2) {
                out[i2] = value;
            }
        } else if (type == 1) {
            for (i = 0; i < n; ++i) {
                out[i] = this.signed(bps);
            }
        } else if (type >= 8 && type <= 12) {
            this.fixed(out, n, bps, type - 8);
        } else if (type >= 32) {
            this.lpc(out, n, bps, type - 31);
        } else {
            throw new IOException("Reserved FLAC subframe type " + type);
        }
        if (wasted > 0) {
            i = 0;
            while (i < n) {
                int n2 = i++;
                out[n2] = out[n2] << wasted;
            }
        }
    }

    private int signed(int bits) {
        if (bits <= 0) {
            return 0;
        }
        long value = this.in.readLong(bits);
        return (int)(value << 64 - bits >> 64 - bits);
    }

    private void fixed(int[] out, int n, int bps, int order) throws IOException {
        int i;
        for (i = 0; i < order; ++i) {
            out[i] = this.signed(bps);
        }
        this.residual(out, n, order);
        block7: for (i = order; i < n; ++i) {
            switch (order) {
                case 1: {
                    int n2 = i;
                    out[n2] = out[n2] + out[i - 1];
                    continue block7;
                }
                case 2: {
                    int n3 = i;
                    out[n3] = out[n3] + (2 * out[i - 1] - out[i - 2]);
                    continue block7;
                }
                case 3: {
                    int n4 = i;
                    out[n4] = out[n4] + (3 * out[i - 1] - 3 * out[i - 2] + out[i - 3]);
                    continue block7;
                }
                case 4: {
                    int n5 = i;
                    out[n5] = out[n5] + (4 * out[i - 1] - 6 * out[i - 2] + 4 * out[i - 3] - out[i - 4]);
                    continue block7;
                }
            }
        }
    }

    private void lpc(int[] out, int n, int bps, int order) throws IOException {
        int i;
        for (int i2 = 0; i2 < order; ++i2) {
            out[i2] = this.signed(bps);
        }
        int precision = this.in.read(4) + 1;
        if (precision == 16) {
            throw new IOException("Bad FLAC LPC precision");
        }
        int shift = this.signed(5);
        int[] coefs = new int[order];
        for (i = 0; i < order; ++i) {
            coefs[i] = this.signed(precision);
        }
        this.residual(out, n, order);
        for (i = order; i < n; ++i) {
            long sum = 0L;
            for (int j = 0; j < order; ++j) {
                sum += (long)coefs[j] * (long)out[i - 1 - j];
            }
            int n2 = i;
            out[n2] = out[n2] + (int)(shift >= 0 ? sum >> shift : sum << -shift);
        }
    }

    private void residual(int[] out, int n, int order) throws IOException {
        int method = this.in.read(2);
        if (method > 1) {
            throw new IOException("Reserved FLAC residual coding");
        }
        int paramBits = method == 0 ? 4 : 5;
        int escape = method == 0 ? 15 : 31;
        int partitionOrder = this.in.read(4);
        int partitions = 1 << partitionOrder;
        int at = order;
        for (int p = 0; p < partitions; ++p) {
            int count;
            int n2 = partitionOrder == 0 ? n - order : (count = (n >> partitionOrder) - (p == 0 ? order : 0));
            if (count < 0 || at + count > n) {
                throw new IOException("Bad FLAC partition");
            }
            int param = this.in.read(paramBits);
            if (param == escape) {
                int bits = this.in.read(5);
                for (int i = 0; i < count; ++i) {
                    out[at++] = this.signed(bits);
                }
                continue;
            }
            for (int i = 0; i < count; ++i) {
                int q = 0;
                while (this.in.bit() == 0) {
                    if (++q <= 0x1000000 && !this.in.overrun()) continue;
                    throw new IOException("Runaway FLAC residual");
                }
                int value = q << param | this.in.read(param);
                out[at++] = value >>> 1 ^ -(value & 1);
            }
        }
    }
}

