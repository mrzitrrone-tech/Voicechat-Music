/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media.container;

import dev.valkdz.cdisc.audio.media.Demuxer;
import dev.valkdz.cdisc.audio.media.MediaInput;
import dev.valkdz.cdisc.audio.media.MediaReader;
import dev.valkdz.cdisc.audio.media.Packet;
import dev.valkdz.cdisc.audio.media.Tags;
import dev.valkdz.cdisc.audio.media.TrackFormat;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public final class WavReader
implements Demuxer {
    private final MediaReader in;
    private TrackFormat format;
    private Tags tags = Tags.NONE;
    private long dataStart = -1L;
    private long dataEnd;
    private int blockAlign;
    private int sampleRate;

    public WavReader(MediaInput input) throws IOException {
        this.in = new MediaReader(input);
        byte[] magic = this.in.bytes(12);
        String riff = new String(magic, 0, 4, StandardCharsets.US_ASCII);
        String kind = new String(magic, 8, 4, StandardCharsets.US_ASCII);
        if (riff.equals("FORM") && (kind.equals("AIFF") || kind.equals("AIFC"))) {
            this.readAiff(kind.equals("AIFC"));
        } else if ((riff.equals("RIFF") || riff.equals("RF64")) && kind.equals("WAVE")) {
            this.readWav();
        } else {
            throw new IOException("Not a WAV or AIFF file");
        }
        if (this.format == null || this.dataStart < 0L) {
            throw new IOException("The file has no audio data");
        }
        if (this.blockAlign <= 0 || this.sampleRate <= 0) {
            throw new IOException("The file declares no sample size or rate");
        }
        this.in.seek(this.dataStart);
    }

    private void readWav() throws IOException {
        long length = this.in.length();
        while (!this.in.eof()) {
            String id = new String(this.in.bytes(4), StandardCharsets.US_ASCII);
            long size = this.in.u32le();
            long body = this.in.position();
            if (id.equals("fmt ")) {
                int tag = this.in.u16le();
                int channels = this.in.u16le();
                this.sampleRate = (int)this.in.u32le();
                this.in.u32le();
                this.blockAlign = this.in.u16le();
                int bits = this.in.u16le();
                if (tag == 65534 && size >= 40L) {
                    this.in.skip(8L);
                    tag = this.in.u16le();
                }
                if (tag != 1 && tag != 3) {
                    throw new IOException("WAV format " + tag + " is not supported");
                }
                int container = this.blockAlign > 0 && channels > 0 ? this.blockAlign / channels * 8 : bits;
                this.format = TrackFormat.pcm(this.sampleRate, channels, container, false, tag == 3);
            } else if (id.equals("data")) {
                this.dataStart = body;
                long l = size == 0xFFFFFFFFL || size == 0L ? (length > 0L ? length : Long.MAX_VALUE) : (this.dataEnd = body + size);
                if (length > 0L) {
                    this.dataEnd = Math.min(this.dataEnd, length);
                }
                if (!this.in.canSeek()) {
                    return;
                }
            } else if (id.equals("LIST")) {
                this.readInfo(size);
            }
            long next = body + size + (size & 1L);
            if (length > 0L && next >= length) break;
            this.in.seek(next);
        }
    }

    private void readInfo(long size) throws IOException {
        if (size < 4L || size > 0x100000L) {
            return;
        }
        byte[] body = this.in.bytes((int)size);
        if (!new String(body, 0, 4, StandardCharsets.US_ASCII).equals("INFO")) {
            return;
        }
        String title = null;
        String artist = null;
        int at = 4;
        while (at + 8 <= body.length) {
            String id = new String(body, at, 4, StandardCharsets.US_ASCII);
            int length = body[at + 4] & 0xFF | (body[at + 5] & 0xFF) << 8 | (body[at + 6] & 0xFF) << 16 | (body[at + 7] & 0xFF) << 24;
            if (length < 0 || (at += 8) + length > body.length) break;
            String value = new String(body, at, length, StandardCharsets.UTF_8);
            if (id.equals("INAM")) {
                title = value;
            }
            if (id.equals("IART")) {
                artist = value;
            }
            at += length + (length & 1);
        }
        this.tags = this.tags.orElse(new Tags(Tags.clean(title), Tags.clean(artist)));
    }

    private void readAiff(boolean compressed) throws IOException {
        long length = this.in.length();
        while (!this.in.eof()) {
            String id = new String(this.in.bytes(4), StandardCharsets.US_ASCII);
            long size = this.in.u32();
            long body = this.in.position();
            if (id.equals("COMM")) {
                int channels = this.in.u16();
                this.in.u32();
                int bits = this.in.u16();
                this.sampleRate = (int)WavReader.extended(this.in.bytes(10));
                boolean floating = false;
                boolean little = false;
                if (compressed && size >= 22L) {
                    String kind = new String(this.in.bytes(4), StandardCharsets.US_ASCII);
                    if (kind.equals("fl32") || kind.equals("FL32")) {
                        floating = true;
                        bits = 32;
                    } else if (kind.equals("fl64") || kind.equals("FL64")) {
                        floating = true;
                        bits = 64;
                    } else if (kind.equals("sowt")) {
                        little = true;
                    } else if (!kind.equals("NONE") && !kind.equals("twos")) {
                        throw new IOException("AIFF-C compression " + kind + " is not supported");
                    }
                }
                int container = (bits + 7) / 8 * 8;
                this.blockAlign = container / 8 * channels;
                this.format = TrackFormat.pcm(this.sampleRate, channels, container, !little, floating);
            } else if (id.equals("SSND")) {
                long offset = this.in.u32();
                this.in.u32();
                this.dataStart = body + 8L + offset;
                this.dataEnd = body + size;
                if (!this.in.canSeek()) {
                    return;
                }
            } else if (id.equals("NAME")) {
                this.tags = this.tags.orElse(new Tags(Tags.clean(new String(this.in.bytes((int)Math.min(size, 4096L)), StandardCharsets.ISO_8859_1)), null));
            }
            long next = body + size + (size & 1L);
            if (length > 0L && next >= length) break;
            this.in.seek(next);
        }
    }

    private static double extended(byte[] b) {
        int exponent = (b[0] & 0x7F) << 8 | b[1] & 0xFF;
        long mantissa = 0L;
        for (int i = 2; i < 10; ++i) {
            mantissa = mantissa << 8 | (long)(b[i] & 0xFF);
        }
        if (exponent == 0 && mantissa == 0L) {
            return 0.0;
        }
        double value = (double)(mantissa >>> 1) * Math.pow(2.0, exponent - 16383 - 62);
        return (b[0] & 0x80) != 0 ? -value : value;
    }

    @Override
    public TrackFormat format() {
        return this.format;
    }

    @Override
    public long durationMs() {
        if (this.dataEnd == Long.MAX_VALUE || this.blockAlign <= 0 || this.sampleRate <= 0) {
            return -1L;
        }
        return (this.dataEnd - this.dataStart) / (long)this.blockAlign * 1000L / (long)this.sampleRate;
    }

    @Override
    public Tags tags() {
        return this.tags;
    }

    @Override
    public Packet next() throws IOException {
        long position = this.in.position();
        if (position >= this.dataEnd) {
            return null;
        }
        long frames = Math.min(4096L, (this.dataEnd - position) / (long)this.blockAlign);
        if (frames <= 0L) {
            return null;
        }
        byte[] data = new byte[(int)frames * this.blockAlign];
        int got = this.in.readAtMost(data, 0, data.length);
        if (got < this.blockAlign) {
            return null;
        }
        long frame = (position - this.dataStart) / (long)this.blockAlign;
        return new Packet(data, 0, got - got % this.blockAlign, frame * 1000000L / (long)this.sampleRate);
    }

    @Override
    public boolean canSeek() {
        return this.in.canSeek();
    }

    @Override
    public long seek(long targetMs) throws IOException {
        long frame = Math.max(0L, targetMs) * (long)this.sampleRate / 1000L;
        this.in.seek(Math.min(this.dataEnd, this.dataStart + frame * (long)this.blockAlign));
        return frame * 1000L / (long)this.sampleRate;
    }
}

