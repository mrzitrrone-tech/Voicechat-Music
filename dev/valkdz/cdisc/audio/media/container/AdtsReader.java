/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media.container;

import dev.valkdz.cdisc.audio.media.Codec;
import dev.valkdz.cdisc.audio.media.Demuxer;
import dev.valkdz.cdisc.audio.media.MediaInput;
import dev.valkdz.cdisc.audio.media.MediaReader;
import dev.valkdz.cdisc.audio.media.Packet;
import dev.valkdz.cdisc.audio.media.Tags;
import dev.valkdz.cdisc.audio.media.TrackFormat;
import dev.valkdz.cdisc.audio.media.codec.AacDecoder;
import dev.valkdz.cdisc.audio.media.container.Id3;
import java.io.IOException;

public final class AdtsReader
implements Demuxer {
    private static final int SYNC_SEARCH = 262144;
    private final MediaReader in;
    private final byte[] head = new byte[9];
    private Tags tags = Tags.NONE;
    private TrackFormat format;
    private int sampleRate;
    private long audioStart;
    private long frames;
    private long firstFrameBytes;

    public AdtsReader(MediaInput input) throws IOException {
        this.in = new MediaReader(input);
        byte[] probe = new byte[10];
        while (this.in.peek(probe, 10) == 10 && Id3.startsTag(probe)) {
            this.tags = this.tags.orElse(Id3.readV2(this.in));
        }
        if (!this.sync()) {
            throw new IOException("No ADTS frames found");
        }
        this.audioStart = this.in.position();
        this.in.peek(this.head, 7);
        int profile = (this.head[2] & 0xC0) >> 6;
        int index = (this.head[2] & 0x3C) >> 2;
        int channelConfig = (this.head[2] & 1) << 2 | (this.head[3] & 0xC0) >> 6;
        if (index >= AacDecoder.SAMPLE_RATES.length) {
            throw new IOException("Bad ADTS sample rate index " + index);
        }
        this.sampleRate = AacDecoder.SAMPLE_RATES[index];
        this.firstFrameBytes = AdtsReader.frameLength(this.head);
        this.format = TrackFormat.of(Codec.AAC, this.sampleRate, channelConfig == 1 ? 1 : 2, AacDecoder.configFor(profile + 1, index, channelConfig));
    }

    static boolean isHeader(byte[] h) {
        return (h[0] & 0xFF) == 255 && (h[1] & 0xF6) == 240 && (h[2] & 0x3C) >> 2 < 13;
    }

    private static int frameLength(byte[] h) {
        return (h[3] & 3) << 11 | (h[4] & 0xFF) << 3 | (h[5] & 0xE0) >> 5;
    }

    private boolean sync() throws IOException {
        byte[] look = new byte[8199];
        for (int scanned = 0; scanned < 262144; ++scanned) {
            if (this.in.peek(look, 7) < 7) {
                return false;
            }
            if (AdtsReader.isHeader(look)) {
                int length = AdtsReader.frameLength(look);
                int got = this.in.peek(look, look.length);
                if (length >= 7) {
                    if (got < length + 7) {
                        return true;
                    }
                    byte[] next = new byte[3];
                    System.arraycopy(look, length, next, 0, 3);
                    if (AdtsReader.isHeader(next)) {
                        return true;
                    }
                }
            }
            this.in.skip(1L);
        }
        return false;
    }

    @Override
    public TrackFormat format() {
        return this.format;
    }

    @Override
    public long durationMs() {
        long length = this.in.length();
        if (length <= 0L || this.firstFrameBytes <= 0L) {
            return -1L;
        }
        return (length - this.audioStart) / this.firstFrameBytes * 1024L * 1000L / (long)this.sampleRate;
    }

    @Override
    public Tags tags() {
        return this.tags;
    }

    @Override
    public Packet next() throws IOException {
        int headerLength;
        int length;
        while (true) {
            if (this.in.peek(this.head, 7) < 7) {
                return null;
            }
            if (!AdtsReader.isHeader(this.head)) {
                if (this.sync()) continue;
                return null;
            }
            length = AdtsReader.frameLength(this.head);
            boolean crc = (this.head[1] & 1) == 0;
            int n = headerLength = crc ? 9 : 7;
            if (length >= headerLength) break;
            this.in.skip(1L);
        }
        this.in.skip(headerLength);
        byte[] payload = new byte[length - headerLength];
        if (this.in.readAtMost(payload, 0, payload.length) < payload.length) {
            return null;
        }
        long timeUs = this.frames * 1024L * 1000000L / (long)this.sampleRate;
        this.frames += (long)((this.head[6] & 3) + 1);
        return new Packet(payload, timeUs);
    }

    @Override
    public boolean canSeek() {
        return this.in.canSeek() && this.durationMs() > 0L;
    }

    @Override
    public long seek(long targetMs) throws IOException {
        long duration = this.durationMs();
        long span = this.in.length() - this.audioStart;
        long offset = duration > 0L ? (long)((double)Math.max(0L, targetMs) / (double)duration * (double)span) : 0L;
        this.in.seek(this.audioStart + Math.min(span, offset));
        this.sync();
        this.frames = targetMs * (long)this.sampleRate / 1024L / 1000L;
        return this.frames * 1024L * 1000L / (long)this.sampleRate;
    }
}

