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
import dev.valkdz.cdisc.audio.media.container.Id3;
import dev.valkdz.cdisc.audio.media.container.VorbisComments;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

public final class FlacReader
implements Demuxer {
    private static final int[] BLOCK_SIZES = new int[]{0, 192, 576, 1152, 2304, 4608, 0, 0, 256, 512, 1024, 2048, 4096, 8192, 16384, 32768};
    private final MediaReader in;
    private final TrackFormat format;
    private Tags tags = Tags.NONE;
    private final int sampleRate;
    private final long totalSamples;
    private final int fixedBlock;
    private final long audioStart;
    private long[] seekSamples;
    private long[] seekOffsets;
    private final byte[] chunk = new byte[65536];

    public FlacReader(MediaInput input) throws IOException {
        this.in = new MediaReader(input, 131072);
        byte[] probe = new byte[10];
        while (this.in.peek(probe, 10) == 10 && Id3.startsTag(probe)) {
            this.in.skip(Id3.tagLength(probe));
        }
        byte[] magic = this.in.bytes(4);
        if (magic[0] != 102 || magic[1] != 76 || magic[2] != 97 || magic[3] != 67) {
            throw new IOException("Not a FLAC stream");
        }
        byte[] streamInfo = null;
        boolean last = false;
        while (!last) {
            int header = this.in.u8();
            last = (header & 0x80) != 0;
            int type = header & 0x7F;
            int length = this.in.u24();
            if (type == 0) {
                streamInfo = this.in.bytes(length);
                continue;
            }
            if (type == 3) {
                int points = length / 18;
                this.seekSamples = new long[points];
                this.seekOffsets = new long[points];
                for (int i = 0; i < points; ++i) {
                    this.seekSamples[i] = this.in.u64();
                    this.seekOffsets[i] = this.in.u64();
                    this.in.u16();
                }
                this.in.skip((long)length - (long)points * 18L);
                continue;
            }
            if (type == 4) {
                this.tags = this.tags.orElse(VorbisComments.parse(this.in.bytes(length), 0));
                continue;
            }
            this.in.skip(length);
        }
        if (streamInfo == null || streamInfo.length < 34) {
            throw new IOException("The FLAC stream has no STREAMINFO");
        }
        int minBlock = (streamInfo[0] & 0xFF) << 8 | streamInfo[1] & 0xFF;
        int maxBlock = (streamInfo[2] & 0xFF) << 8 | streamInfo[3] & 0xFF;
        this.fixedBlock = minBlock == maxBlock ? minBlock : 0;
        this.sampleRate = (streamInfo[10] & 0xFF) << 12 | (streamInfo[11] & 0xFF) << 4 | (streamInfo[12] & 0xF0) >> 4;
        int channels = ((streamInfo[12] & 0xE) >> 1) + 1;
        this.totalSamples = ((long)streamInfo[13] & 0xFL) << 32 | ((long)streamInfo[14] & 0xFFL) << 24 | ((long)streamInfo[15] & 0xFFL) << 16 | ((long)streamInfo[16] & 0xFFL) << 8 | (long)streamInfo[17] & 0xFFL;
        this.format = TrackFormat.of(Codec.FLAC, this.sampleRate, channels, streamInfo);
        this.audioStart = this.in.position();
    }

    @Override
    public TrackFormat format() {
        return this.format;
    }

    @Override
    public long durationMs() {
        return this.totalSamples > 0L && this.sampleRate > 0 ? this.totalSamples * 1000L / (long)this.sampleRate : -1L;
    }

    @Override
    public Tags tags() {
        return this.tags;
    }

    static boolean frameHeaderAt(byte[] data, int at, int end) {
        if (at + 6 > end) {
            return false;
        }
        if ((data[at] & 0xFF) != 255 || (data[at + 1] & 0xFE) != 248) {
            return false;
        }
        int b2 = data[at + 2] & 0xFF;
        int b3 = data[at + 3] & 0xFF;
        if (b2 >> 4 == 0 || (b2 & 0xF) == 15 || b3 >> 4 >= 11 || (b3 >> 1 & 7) == 3 || (b3 >> 1 & 7) == 7 || (b3 & 1) != 0) {
            return false;
        }
        int length = FlacReader.headerLength(data, at, end);
        if (length < 0 || at + length + 1 > end) {
            return false;
        }
        return FlacReader.crc8(data, at, length) == (data[at + length] & 0xFF);
    }

    private static int headerLength(byte[] data, int at, int end) {
        int extra;
        int p = at + 4;
        int first = data[p] & 0xFF;
        if ((first & 0x80) == 0) {
            extra = 0;
        } else if ((first & 0xE0) == 192) {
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
            return -1;
        }
        p += 1 + extra;
        int blockCode = (data[at + 2] & 0xFF) >> 4;
        int rateCode = data[at + 2] & 0xF;
        if (blockCode == 6) {
            ++p;
        } else if (blockCode == 7) {
            p += 2;
        }
        if (rateCode == 12) {
            ++p;
        } else if (rateCode == 13 || rateCode == 14) {
            p += 2;
        }
        return p - at;
    }

    private static int crc8(byte[] data, int at, int length) {
        int crc = 0;
        for (int i = 0; i < length; ++i) {
            crc ^= data[at + i] & 0xFF;
            for (int b = 0; b < 8; ++b) {
                crc = (crc & 0x80) != 0 ? (crc << 1 ^ 7) & 0xFF : crc << 1 & 0xFF;
            }
        }
        return crc;
    }

    private long frameSample(byte[] data, int at) {
        boolean variable;
        int p = at + 4;
        int first = data[p] & 0xFF;
        int extra = (first & 0x80) == 0 ? 0 : ((first & 0xE0) == 192 ? 1 : ((first & 0xF0) == 224 ? 2 : ((first & 0xF8) == 240 ? 3 : ((first & 0xFC) == 248 ? 4 : ((first & 0xFE) == 252 ? 5 : 6)))));
        long value = extra == 0 ? (long)first : (long)(first & 63 >> extra);
        for (int i = 1; i <= extra; ++i) {
            value = value << 6 | (long)(data[p + i] & 0x3F);
        }
        boolean bl = variable = (data[at + 1] & 1) != 0;
        if (variable) {
            return value;
        }
        int block = this.fixedBlock > 0 ? this.fixedBlock : BLOCK_SIZES[(data[at + 2] & 0xFF) >> 4];
        return value * (long)block;
    }

    @Override
    public Packet next() throws IOException {
        int got = this.in.peek(this.chunk, 16);
        if (got < 6) {
            return null;
        }
        if (!FlacReader.frameHeaderAt(this.chunk, 0, got) && !this.resync()) {
            return null;
        }
        ByteArrayOutputStream frame = new ByteArrayOutputStream(8192);
        got = this.in.peek(this.chunk, this.chunk.length);
        long sample = this.frameSample(this.chunk, 0);
        int scanFrom = 2;
        while (true) {
            int end = -1;
            int i = scanFrom;
            while (i + 1 < got) {
                if ((this.chunk[i] & 0xFF) == 255 && (this.chunk[i + 1] & 0xFE) == 248 && FlacReader.frameHeaderAt(this.chunk, i, got) && this.frameSample(this.chunk, i) > sample) {
                    end = i;
                    break;
                }
                ++i;
            }
            if (end > 0) {
                frame.write(this.chunk, 0, end);
                this.in.skip(end);
                break;
            }
            if (got < this.chunk.length) {
                frame.write(this.chunk, 0, got);
                this.in.skip(got);
                break;
            }
            int keep = 32;
            frame.write(this.chunk, 0, got - keep);
            this.in.skip(got - keep);
            got = this.in.peek(this.chunk, this.chunk.length);
            scanFrom = 0;
        }
        return new Packet(frame.toByteArray(), this.sampleRate > 0 ? sample * 1000000L / (long)this.sampleRate : Long.MIN_VALUE);
    }

    private boolean resync() throws IOException {
        int got;
        while ((got = this.in.peek(this.chunk, this.chunk.length)) >= 6) {
            int i = 0;
            while (i + 6 <= got) {
                if (FlacReader.frameHeaderAt(this.chunk, i, got)) {
                    this.in.skip(i);
                    return true;
                }
                ++i;
            }
            this.in.skip(Math.max(1, got - 32));
        }
        return false;
    }

    @Override
    public boolean canSeek() {
        return this.in.canSeek() && this.totalSamples > 0L;
    }

    @Override
    public long seek(long targetMs) throws IOException {
        long target = Math.max(0L, targetMs) * (long)this.sampleRate / 1000L;
        long offset = this.audioStart;
        if (this.seekSamples != null) {
            for (int i = 0; i < this.seekSamples.length && this.seekSamples[i] != -1L && this.seekSamples[i] <= target; ++i) {
                offset = this.audioStart + this.seekOffsets[i];
            }
        } else if (this.in.length() > this.audioStart && this.totalSamples > 0L) {
            offset = this.audioStart + (long)((double)target / (double)this.totalSamples * (double)(this.in.length() - this.audioStart) * 0.98);
        }
        this.in.seek(offset);
        if (!this.resync()) {
            return targetMs;
        }
        int got = this.in.peek(this.chunk, 32);
        return got >= 6 ? this.frameSample(this.chunk, 0) * 1000L / (long)this.sampleRate : targetMs;
    }
}

