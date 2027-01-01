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
import dev.valkdz.cdisc.audio.media.codec.Mp3Decoder;
import dev.valkdz.cdisc.audio.media.container.Id3;
import java.io.IOException;

public final class Mp3Reader
implements Demuxer {
    private static final int MAX_FRAME = 2881;
    private static final int SYNC_SEARCH = 262144;
    private static final int DECODER_DELAY = 529;
    private final MediaReader in;
    private final byte[] look = new byte[2885];
    private Tags tags = Tags.NONE;
    private long audioStart;
    private long audioEnd = -1L;
    private int[] first;
    private int freeFormatBytes;
    private int sampleRate;
    private int channels;
    private int frameSamples;
    private long xingFrames;
    private long xingBytes;
    private int[] toc;
    private boolean cbr;
    private int skip;
    private long sampleCursor;
    private TrackFormat format;

    public Mp3Reader(MediaInput input) throws IOException {
        this.in = new MediaReader(input);
        this.open();
    }

    private void open() throws IOException {
        byte[] head = new byte[10];
        while (this.in.peek(head, 10) == 10 && Id3.startsTag(head)) {
            this.tags = this.tags.orElse(Id3.readV2(this.in));
        }
        long length = this.in.length();
        if (this.in.canSeek() && length > 128L) {
            long here = this.in.position();
            this.in.seek(length - 128L);
            byte[] tail = this.in.bytes(128);
            Tags v1 = Id3.readV1(tail);
            if (v1 != Tags.NONE) {
                this.tags = this.tags.orElse(v1);
                this.audioEnd = length - 128L;
            } else {
                this.audioEnd = length;
            }
            this.in.seek(here);
        }
        if (!this.sync(true)) {
            throw new IOException("No MPEG audio frames found");
        }
        this.audioStart = this.in.position();
        int[] h = Mp3Reader.header(this.look);
        this.first = h;
        this.sampleRate = Mp3Decoder.sampleRateHz(h);
        this.channels = Mp3Decoder.channelsOf(h);
        this.frameSamples = Mp3Decoder.frameSamples(h);
        this.readInfoFrame(h);
        if (this.toc == null && this.xingFrames == 0L) {
            this.cbr = true;
        }
        this.format = TrackFormat.of(Codec.MP3, this.sampleRate, this.channels, null).withSkip(this.skip, 2L * (long)this.frameSamples * 1000L / (long)this.sampleRate + 1L);
    }

    private static int[] header(byte[] data) {
        return new int[]{data[0] & 0xFF, data[1] & 0xFF, data[2] & 0xFF, data[3] & 0xFF};
    }

    private int frameLength(int[] h) {
        return Mp3Decoder.frameBytes(h, this.freeFormatBytes) + Mp3Decoder.padding(h);
    }

    private boolean sync(boolean strict) throws IOException {
        for (int scanned = 0; scanned < 262144; ++scanned) {
            if (this.in.peek(this.look, 4) < 4) {
                return false;
            }
            int[] h = Mp3Reader.header(this.look);
            if (Mp3Decoder.hdrValid(h) && (this.first == null || Mp3Decoder.hdrCompare(this.first, h))) {
                int length;
                int got = this.in.peek(this.look, this.look.length);
                if (Mp3Decoder.frameBytes(h, 0) == 0 && this.freeFormatBytes == 0) {
                    this.detectFreeFormat(h, got);
                }
                if ((length = this.frameLength(h)) > 4) {
                    if (got < length + 4) {
                        return !strict || got >= length;
                    }
                    if (Mp3Decoder.hdrCompare(h, Mp3Reader.header(this.slice(length)))) {
                        return true;
                    }
                }
            }
            this.in.skip(1L);
        }
        return false;
    }

    private byte[] slice(int at) {
        return new byte[]{this.look[at], this.look[at + 1], this.look[at + 2], this.look[at + 3]};
    }

    private void detectFreeFormat(int[] h, int got) {
        int k = 4;
        while (k + 4 <= got) {
            if (Mp3Decoder.hdrCompare(h, Mp3Reader.header(this.slice(k)))) {
                this.freeFormatBytes = k - Mp3Decoder.padding(h);
                return;
            }
            ++k;
        }
    }

    private void readInfoFrame(int[] h) throws IOException {
        boolean mono;
        int length = this.frameLength(h);
        int got = this.in.peek(this.look, Math.min(this.look.length, length));
        boolean mpeg1 = (h[1] & 8) != 0;
        boolean bl = mono = (h[3] & 0xC0) == 192;
        int sideInfo = mpeg1 ? (mono ? 17 : 32) : (mono ? 9 : 17);
        int at = 4 + ((h[1] & 1) == 0 ? 2 : 0) + sideInfo;
        if (at + 8 <= got && (this.tagAt(at, "Xing") || this.tagAt(at, "Info"))) {
            this.cbr = this.tagAt(at, "Info");
            int flags = (int)this.be32(at + 4);
            int field = at + 8;
            if ((flags & 1) != 0 && field + 4 <= got) {
                this.xingFrames = this.be32(field);
                field += 4;
            }
            if ((flags & 2) != 0 && field + 4 <= got) {
                this.xingBytes = this.be32(field);
                field += 4;
            }
            if ((flags & 4) != 0 && field + 100 <= got) {
                this.toc = new int[100];
                for (int i = 0; i < 100; ++i) {
                    this.toc[i] = this.look[field + i] & 0xFF;
                }
                field += 100;
            }
            if ((flags & 8) != 0) {
                field += 4;
            }
            if (field + 24 <= got && (this.tagAt(field, "LAME") || this.tagAt(field, "Lavf") || this.tagAt(field, "Lavc"))) {
                int delay = (this.look[field + 21] & 0xFF) << 4 | (this.look[field + 22] & 0xFF) >> 4;
                this.skip = delay + 529;
            }
            this.skipInfoFrame(length);
            return;
        }
        int vbri = 36;
        if (vbri + 26 <= got && this.tagAt(vbri, "VBRI")) {
            this.xingBytes = this.be32(vbri + 10);
            this.xingFrames = this.be32(vbri + 14);
            this.skipInfoFrame(length);
        }
    }

    private void skipInfoFrame(int length) throws IOException {
        int[] h;
        this.in.skip(length);
        this.audioStart = this.in.position();
        if (this.in.peek(this.look, 4) == 4 && Mp3Decoder.hdrValid(h = Mp3Reader.header(this.look)) && Mp3Decoder.hdrCompare(this.first, h)) {
            this.first = h;
        }
    }

    private boolean tagAt(int at, String tag) {
        for (int i = 0; i < 4; ++i) {
            if (this.look[at + i] == tag.charAt(i)) continue;
            return false;
        }
        return true;
    }

    private long be32(int at) {
        return (long)(this.look[at] & 0xFF) << 24 | (long)((this.look[at + 1] & 0xFF) << 16) | (long)((this.look[at + 2] & 0xFF) << 8) | (long)(this.look[at + 3] & 0xFF);
    }

    @Override
    public TrackFormat format() {
        return this.format;
    }

    @Override
    public long durationMs() {
        long end;
        if (this.xingFrames > 0L) {
            return this.xingFrames * (long)this.frameSamples * 1000L / (long)this.sampleRate;
        }
        int kbps = Mp3Decoder.bitrateKbps(this.first);
        long l = end = this.audioEnd > 0L ? this.audioEnd : this.in.length();
        if (kbps <= 0 || end <= this.audioStart) {
            return -1L;
        }
        return (end - this.audioStart) * 8L / (long)kbps;
    }

    @Override
    public Tags tags() {
        return this.tags;
    }

    @Override
    public Packet next() throws IOException {
        int length;
        int[] h;
        while (true) {
            if (this.audioEnd > 0L && this.in.position() + 4L > this.audioEnd) {
                return null;
            }
            int got = this.in.peek(this.look, 4);
            if (got < 4) {
                return null;
            }
            h = Mp3Reader.header(this.look);
            if (!Mp3Decoder.hdrValid(h) || !Mp3Decoder.hdrCompare(this.first, h)) {
                if (this.sync(false)) continue;
                return null;
            }
            length = this.frameLength(h);
            if (length > 4) break;
            this.in.skip(1L);
        }
        byte[] frame = new byte[length];
        int read = this.in.readAtMost(frame, 0, length);
        if (read < length) {
            return null;
        }
        long timeUs = (this.sampleCursor - (long)this.skip) * 1000000L / (long)this.sampleRate;
        this.sampleCursor += (long)Mp3Decoder.frameSamples(h);
        return new Packet(frame, timeUs);
    }

    @Override
    public boolean canSeek() {
        return this.in.canSeek() && this.durationMs() > 0L;
    }

    @Override
    public long seek(long targetMs) throws IOException {
        long offset;
        long duration = this.durationMs();
        long end = this.audioEnd > 0L ? this.audioEnd : this.in.length();
        long span = this.xingBytes > 0L ? this.xingBytes : end - this.audioStart;
        targetMs = Math.max(0L, Math.min(targetMs, duration));
        double frameBytes = this.averageFrameBytes(span);
        if (this.toc != null && !this.cbr) {
            double percent = Math.min(99.999, (double)targetMs * 100.0 / (double)duration);
            int whole = (int)percent;
            double a = this.toc[whole];
            double b = whole < 99 ? (double)this.toc[whole + 1] : 256.0;
            offset = (long)((a + (b - a) * (percent - (double)whole)) / 256.0 * (double)span);
        } else {
            long frame = (targetMs * (long)this.sampleRate / 1000L + (long)this.skip) / (long)this.frameSamples;
            offset = Math.max(0L, (long)((double)frame * frameBytes) - 2L);
        }
        this.in.seek(Math.min(end, this.audioStart + offset));
        if (!this.sync(false)) {
            return targetMs;
        }
        long landed = this.in.position() - this.audioStart;
        long frame = this.toc != null && !this.cbr ? Math.round((double)this.landedMs(landed, span, duration) * (double)this.sampleRate / 1000.0 / (double)this.frameSamples) : Math.round((double)landed / frameBytes);
        this.sampleCursor = frame * (long)this.frameSamples;
        return Math.max(0L, (this.sampleCursor - (long)this.skip) * 1000L / (long)this.sampleRate);
    }

    private double averageFrameBytes(long span) {
        if (!this.cbr && this.xingFrames > 0L && span > 0L) {
            return (double)span / (double)this.xingFrames;
        }
        return (double)this.frameSamples / 8.0 * (double)Mp3Decoder.bitrateKbps(this.first) * 1000.0 / (double)this.sampleRate;
    }

    private long landedMs(long offset, long span, long duration) {
        double at = (double)offset / (double)span * 256.0;
        for (int i = 0; i < 99; ++i) {
            if (!(at < (double)this.toc[i + 1])) continue;
            double percent = (double)i + (this.toc[i + 1] > this.toc[i] ? (at - (double)this.toc[i]) / (double)(this.toc[i + 1] - this.toc[i]) : 0.0);
            return (long)(Math.max(0.0, percent) * (double)duration / 100.0);
        }
        double last = this.toc[99] < 256 ? 99.0 + (at - (double)this.toc[99]) / (double)(256 - this.toc[99]) : 99.0;
        return (long)(Math.min(100.0, last) * (double)duration / 100.0);
    }
}

