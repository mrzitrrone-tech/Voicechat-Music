/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media.codec;

import dev.valkdz.cdisc.audio.media.AudioDecoder;
import dev.valkdz.cdisc.audio.media.Packet;
import dev.valkdz.cdisc.audio.media.TrackFormat;
import java.io.IOException;

public final class PcmDecoder
implements AudioDecoder {
    public static final int MAX_FRAMES = 4096;
    private final int sampleRate;
    private final int channels;
    private final int outChannels;
    private final int bytes;
    private final boolean bigEndian;
    private final boolean floating;

    public PcmDecoder(TrackFormat format) throws IOException {
        this.sampleRate = format.sampleRate();
        this.channels = format.channels();
        this.outChannels = Math.min(2, this.channels);
        this.bytes = format.bitsPerSample() / 8;
        this.bigEndian = format.bigEndian();
        this.floating = format.floating();
        if (this.bytes < 1 || this.bytes > 8 || this.floating && this.bytes != 4 && this.bytes != 8 || this.channels < 1) {
            throw new IOException("Unsupported PCM: " + format.bitsPerSample() + " bits, " + this.channels + " channels");
        }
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
        return 4096;
    }

    @Override
    public void reset() {
    }

    @Override
    public int decode(Packet packet, float[][] out) {
        byte[] data = packet.data();
        int frameBytes = this.bytes * this.channels;
        int frames = Math.min(packet.length() / frameBytes, out[0].length);
        int at = packet.offset();
        for (int i = 0; i < frames; ++i) {
            float left = 0.0f;
            float right = 0.0f;
            for (int c = 0; c < this.channels; ++c) {
                float v = this.sample(data, at);
                at += this.bytes;
                if (c == 0) {
                    left = v;
                    continue;
                }
                if (c == 1) {
                    right = v;
                    continue;
                }
                if (c != 2 && c < 4) continue;
                left += v * 0.7071f;
                right += v * 0.7071f;
            }
            if (this.channels == 1) {
                right = left;
            }
            if (this.channels > 2) {
                left *= 0.5f;
                right *= 0.5f;
            }
            out[0][i] = left;
            if (this.outChannels <= 1) continue;
            out[1][i] = right;
        }
        return frames;
    }

    private float sample(byte[] d, int at) {
        if (this.bytes == 1) {
            return this.bigEndian ? (float)d[at] / 128.0f : (float)((d[at] & 0xFF) - 128) / 128.0f;
        }
        long raw = 0L;
        for (int i = 0; i < this.bytes; ++i) {
            int b = d[at + (this.bigEndian ? i : this.bytes - 1 - i)] & 0xFF;
            raw = raw << 8 | (long)b;
        }
        if (this.floating) {
            return this.bytes == 4 ? Float.intBitsToFloat((int)raw) : (float)Double.longBitsToDouble(raw);
        }
        int shift = 64 - this.bytes * 8;
        long signed = raw << shift >> shift;
        return (float)((double)signed / Math.pow(2.0, this.bytes * 8 - 1));
    }
}

