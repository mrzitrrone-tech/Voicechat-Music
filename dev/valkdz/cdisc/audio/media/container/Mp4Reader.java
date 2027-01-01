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
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class Mp4Reader
implements Demuxer {
    private static final int MAX_ENTRIES = 0x400000;
    private static final int MAX_BARE_RUN = 65536;
    private final MediaReader in;
    private final long length;
    private int trackId = -1;
    private long timescale;
    private long mediaDuration;
    private TrackFormat format;
    private Tags tags = Tags.NONE;
    private long editSkip;
    private long[] sampleOffsets;
    private int[] sampleSizes;
    private long[] sampleTimes;
    private int sampleCount;
    private int nextSample;
    private boolean fragmented;
    private int trexDuration;
    private int trexSize;
    private long[] segmentOffsets;
    private long[] segmentTimes;
    private long firstFragment = -1L;
    private long segmentsEndMs = -1L;
    private final List<long[]> pending = new ArrayList<long[]>();
    private int pendingAt;
    private long fragmentTime;

    public Mp4Reader(MediaInput input) throws IOException {
        this.in = new MediaReader(input);
        this.length = input.length();
        this.open();
    }

    private void open() throws IOException {
        boolean haveMoov = false;
        while (!haveMoov || this.fragmented && this.firstFragment < 0L) {
            long end;
            long[] box;
            long start = this.in.position();
            if (this.length > 0L && start + 8L > this.length || (box = this.header()) == null) break;
            long size = box[0];
            int type = (int)box[1];
            long l = size == 0L ? (this.length > 0L ? this.length : Long.MAX_VALUE) : (end = start + size);
            if (type == Mp4Reader.fourcc("moov")) {
                this.parseContainer(end, "moov");
                haveMoov = true;
                if (!this.fragmented) {
                    break;
                }
            } else if (type == Mp4Reader.fourcc("sidx")) {
                this.parseSidx(start, end);
            } else {
                if (type == Mp4Reader.fourcc("moof")) {
                    this.firstFragment = start;
                    this.in.seek(start);
                    break;
                }
                if (type == Mp4Reader.fourcc("mdat") && !haveMoov && !this.in.canSeek()) {
                    throw new IOException("The MP4 keeps its index after the audio and cannot be read as a stream");
                }
            }
            if (end == Long.MAX_VALUE) break;
            if (this.in.position() == end) continue;
            this.in.seek(end);
        }
        if (!haveMoov || this.format == null) {
            throw new IOException("The MP4 holds no audio track we can play");
        }
        if (!this.fragmented && this.sampleCount == 0) {
            throw new IOException("The MP4 audio track is empty");
        }
        if (!this.fragmented && this.sampleCount > 0) {
            this.in.seek(this.sampleOffsets[0]);
        }
    }

    private static int fourcc(String s) {
        return s.charAt(0) << 24 | s.charAt(1) << 16 | s.charAt(2) << 8 | s.charAt(3);
    }

    private long[] header() throws IOException {
        if (this.in.eof()) {
            return null;
        }
        long start = this.in.position();
        long size = this.in.u32();
        int type = this.in.s32();
        if (size == 1L) {
            size = this.in.u64();
        }
        if (size != 0L && (size < 8L || start + size < start)) {
            return null;
        }
        return new long[]{size, type};
    }

    private static int entries(long count, long boxEnd, long position, long bitsEach) throws IOException {
        if (count < 0L || count > 0x400000L || (count * bitsEach + 7L) / 8L > boxEnd - position) {
            throw new IOException("Broken MP4 table of " + count + " entries");
        }
        return (int)count;
    }

    private void parseContainer(long end, String parent) throws IOException {
        while (this.in.position() + 8L <= end) {
            long start = this.in.position();
            long[] box = this.header();
            if (box == null) {
                return;
            }
            long boxEnd = box[0] == 0L ? end : start + box[0];
            int type = (int)box[1];
            if (type == Mp4Reader.fourcc("trak")) {
                TrackState found = this.parseTrak(boxEnd);
                if (found != null && this.trackId < 0) {
                    this.adopt(found);
                }
            } else if (type == Mp4Reader.fourcc("mvex")) {
                this.fragmented = true;
                this.parseMvex(boxEnd);
            } else if (type == Mp4Reader.fourcc("udta")) {
                this.parseUdta(boxEnd);
            } else if (type == Mp4Reader.fourcc("meta")) {
                this.in.skip(4L);
                this.parseUdta(boxEnd);
            }
            this.in.seek(boxEnd);
        }
    }

    private void adopt(TrackState track) throws IOException {
        this.trackId = track.id;
        this.timescale = track.timescale;
        this.mediaDuration = track.duration;
        this.editSkip = track.editSkip;
        TrackFormat f = track.format;
        if (this.editSkip > 0L && this.timescale > 0L) {
            int skip = (int)Math.min(Integer.MAX_VALUE, this.editSkip * (long)f.sampleRate() / this.timescale);
            f = f.withSkip(skip, f.seekPrerollMs());
        }
        this.format = f;
        if (track.sizes != null || track.defaultSize > 0) {
            this.buildSamples(track);
        }
    }

    private TrackState parseTrak(long end) throws IOException {
        TrackState track = new TrackState();
        this.walk(track, end);
        return track.audio && track.format != null ? track : null;
    }

    private void walk(TrackState track, long end) throws IOException {
        while (this.in.position() + 8L <= end) {
            long start = this.in.position();
            long[] box = this.header();
            if (box == null) {
                return;
            }
            long boxEnd = box[0] == 0L ? end : start + box[0];
            int type = (int)box[1];
            if (type == Mp4Reader.fourcc("mdia") || type == Mp4Reader.fourcc("minf") || type == Mp4Reader.fourcc("stbl") || type == Mp4Reader.fourcc("edts")) {
                this.walk(track, boxEnd);
            } else if (type == Mp4Reader.fourcc("tkhd")) {
                version = this.in.u8();
                this.in.skip(3L);
                this.in.skip(version == 1 ? 16L : 8L);
                track.id = this.in.s32();
            } else if (type == Mp4Reader.fourcc("mdhd")) {
                version = this.in.u8();
                this.in.skip(3L);
                this.in.skip(version == 1 ? 16L : 8L);
                track.timescale = this.in.u32();
                track.duration = version == 1 ? this.in.u64() : this.in.u32();
            } else if (type == Mp4Reader.fourcc("hdlr")) {
                this.in.skip(8L);
                track.audio = this.in.s32() == Mp4Reader.fourcc("soun");
            } else if (type == Mp4Reader.fourcc("elst")) {
                version = this.in.u8();
                this.in.skip(3L);
                long entries = this.in.u32();
                int each = version == 1 ? 20 : 12;
                for (long i = 0L; i < entries && this.in.position() + (long)each <= boxEnd; ++i) {
                    long segmentDuration = version == 1 ? this.in.u64() : this.in.u32();
                    long mediaTime = version == 1 ? this.in.u64() : (long)this.in.s32();
                    this.in.skip(4L);
                    if (mediaTime < 0L) continue;
                    track.editSkip = mediaTime;
                    break;
                }
            } else if (type == Mp4Reader.fourcc("stsd")) {
                this.in.skip(8L);
                track.format = this.parseSampleEntry(boxEnd);
            } else if (type == Mp4Reader.fourcc("stts")) {
                this.in.skip(4L);
                entries = Mp4Reader.entries(this.in.u32(), boxEnd, this.in.position(), 64L);
                track.sttsCounts = new long[entries];
                track.sttsDeltas = new long[entries];
                for (int i = 0; i < entries; ++i) {
                    track.sttsCounts[i] = this.in.u32();
                    track.sttsDeltas[i] = this.in.u32();
                }
            } else if (type == Mp4Reader.fourcc("stsc")) {
                this.in.skip(4L);
                entries = Mp4Reader.entries(this.in.u32(), boxEnd, this.in.position(), 96L);
                track.stscFirst = new long[entries];
                track.stscPerChunk = new long[entries];
                for (int i = 0; i < entries; ++i) {
                    track.stscFirst[i] = this.in.u32();
                    track.stscPerChunk[i] = this.in.u32();
                    this.in.skip(4L);
                }
            } else if (type == Mp4Reader.fourcc("stsz")) {
                this.in.skip(4L);
                track.defaultSize = this.in.s32();
                track.sizeCount = Mp4Reader.entries(this.in.u32(), boxEnd, this.in.position(), track.defaultSize == 0 ? 32L : 0L);
                if (track.defaultSize < 0 || this.length > 0L && (long)track.sizeCount * (long)track.defaultSize > this.length) {
                    throw new IOException("Broken MP4 sample sizes");
                }
                if (track.defaultSize == 0) {
                    track.sizes = new int[track.sizeCount];
                    for (int i = 0; i < track.sizeCount; ++i) {
                        track.sizes[i] = this.in.s32();
                    }
                }
            } else if (type == Mp4Reader.fourcc("stz2")) {
                this.in.skip(7L);
                int fieldSize = this.in.u8();
                track.sizeCount = Mp4Reader.entries(this.in.u32(), boxEnd, this.in.position(), fieldSize == 4 ? 4L : (fieldSize == 8 ? 8L : 16L));
                track.sizes = new int[track.sizeCount];
                for (int i = 0; i < track.sizeCount; ++i) {
                    if (fieldSize == 4) {
                        int both = this.in.u8();
                        track.sizes[i] = both >> 4;
                        if (++i >= track.sizeCount) continue;
                        track.sizes[i] = both & 0xF;
                        continue;
                    }
                    track.sizes[i] = fieldSize == 8 ? this.in.u8() : this.in.u16();
                }
            } else if (type == Mp4Reader.fourcc("stco") || type == Mp4Reader.fourcc("co64")) {
                this.in.skip(4L);
                entries = Mp4Reader.entries(this.in.u32(), boxEnd, this.in.position(), type == Mp4Reader.fourcc("co64") ? 64L : 32L);
                track.chunks = new long[entries];
                for (int i = 0; i < entries; ++i) {
                    track.chunks[i] = type == Mp4Reader.fourcc("co64") ? this.in.u64() : this.in.u32();
                }
            }
            this.in.seek(boxEnd);
        }
    }

    private TrackFormat parseSampleEntry(long end) throws IOException {
        long start = this.in.position();
        long[] box = this.header();
        if (box == null) {
            return null;
        }
        long boxEnd = box[0] == 0L ? end : start + box[0];
        int type = (int)box[1];
        this.in.skip(8L);
        int version = this.in.u16();
        this.in.skip(6L);
        int channels = this.in.u16();
        this.in.skip(6L);
        int sampleRate = (int)(this.in.u32() >>> 16);
        if (version == 1) {
            this.in.skip(16L);
        }
        if (version == 2) {
            this.in.skip(4L);
            sampleRate = (int)Double.longBitsToDouble(this.in.u64());
            channels = (int)this.in.u32();
            this.in.skip(20L);
        }
        TrackFormat found = null;
        while (this.in.position() + 8L <= boxEnd) {
            long childStart = this.in.position();
            long[] child = this.header();
            if (child == null) break;
            long childEnd = child[0] == 0L ? boxEnd : childStart + child[0];
            int childType = (int)child[1];
            if (childType == Mp4Reader.fourcc("esds")) {
                found = this.parseEsds(childEnd, sampleRate, channels);
            } else if (childType == Mp4Reader.fourcc("dOps")) {
                byte[] body = this.in.bytes((int)(childEnd - this.in.position()));
                found = Mp4Reader.opusFromDops(body, channels);
            } else if (childType == Mp4Reader.fourcc("dfLa")) {
                this.in.skip(4L);
                byte[] blocks = this.in.bytes((int)(childEnd - this.in.position()));
                found = Mp4Reader.flacFromBlocks(blocks, sampleRate, channels);
            }
            this.in.seek(childEnd);
        }
        if (found == null && type == Mp4Reader.fourcc(".mp3")) {
            found = TrackFormat.of(Codec.MP3, sampleRate, channels, null);
        }
        if (found == null && (type == Mp4Reader.fourcc("ulaw") || type == Mp4Reader.fourcc("alaw"))) {
            return null;
        }
        if (found == null && type == Mp4Reader.fourcc("Opus")) {
            return null;
        }
        return found;
    }

    private TrackFormat parseEsds(long end, int sampleRate, int channels) throws IOException {
        this.in.skip(4L);
        int objectType = -1;
        byte[] asc = null;
        while (this.in.position() + 2L <= end) {
            int tag = this.in.u8();
            int size = 0;
            for (int i = 0; i < 4; ++i) {
                int b = this.in.u8();
                size = size << 7 | b & 0x7F;
                if ((b & 0x80) == 0) break;
            }
            if (tag == 3) {
                this.in.skip(2L);
                int flags = this.in.u8();
                if ((flags & 0x80) != 0) {
                    this.in.skip(2L);
                }
                if ((flags & 0x40) != 0) {
                    this.in.skip(this.in.u8());
                }
                if ((flags & 0x20) == 0) continue;
                this.in.skip(2L);
                continue;
            }
            if (tag == 4) {
                objectType = this.in.u8();
                this.in.skip(12L);
                continue;
            }
            if (tag == 5) {
                asc = this.in.bytes(size);
                continue;
            }
            this.in.skip(size);
        }
        if (objectType == 107 || objectType == 105) {
            return TrackFormat.of(Codec.MP3, sampleRate, channels, null);
        }
        if (objectType == 221) {
            return null;
        }
        if (asc == null) {
            asc = AacDecoder.configFor(2, Mp4Reader.nearestIndex(sampleRate), Math.min(channels, 7));
        }
        AacDecoder.Config config = AacDecoder.parseConfig(asc);
        return TrackFormat.of(Codec.AAC, config.sampleRate(), config.outputChannels(), asc);
    }

    private static int nearestIndex(int rate) {
        int best = 0;
        for (int i = 1; i < AacDecoder.SAMPLE_RATES.length; ++i) {
            if (Math.abs(AacDecoder.SAMPLE_RATES[i] - rate) >= Math.abs(AacDecoder.SAMPLE_RATES[best] - rate)) continue;
            best = i;
        }
        return best;
    }

    static TrackFormat opusFromDops(byte[] dops, int channels) {
        if (dops.length < 11) {
            return null;
        }
        byte[] head = new byte[19 + Math.max(0, dops.length - 11)];
        System.arraycopy("OpusHead".getBytes(StandardCharsets.US_ASCII), 0, head, 0, 8);
        head[8] = 1;
        head[9] = dops[1];
        int preSkip = (dops[2] & 0xFF) << 8 | dops[3] & 0xFF;
        head[10] = (byte)preSkip;
        head[11] = (byte)(preSkip >> 8);
        long rate = (long)(dops[4] & 0xFF) << 24 | (long)((dops[5] & 0xFF) << 16) | (long)((dops[6] & 0xFF) << 8) | (long)(dops[7] & 0xFF);
        head[12] = (byte)rate;
        head[13] = (byte)(rate >> 8);
        head[14] = (byte)(rate >> 16);
        head[15] = (byte)(rate >> 24);
        head[16] = dops[9];
        head[17] = dops[8];
        head[18] = dops[10];
        System.arraycopy(dops, 11, head, 19, dops.length - 11);
        return TrackFormat.of(Codec.OPUS, 48000, dops[1] & 0xFF, head).withSkip(preSkip, 80L);
    }

    static TrackFormat flacFromBlocks(byte[] blocks, int sampleRate, int channels) {
        if (blocks.length < 38) {
            return null;
        }
        byte[] streamInfo = Arrays.copyOfRange(blocks, 4, 38);
        int rate = (streamInfo[10] & 0xFF) << 12 | (streamInfo[11] & 0xFF) << 4 | (streamInfo[12] & 0xF0) >> 4;
        int ch = ((streamInfo[12] & 0xE) >> 1) + 1;
        return TrackFormat.of(Codec.FLAC, rate > 0 ? rate : sampleRate, ch, streamInfo);
    }

    private void parseMvex(long end) throws IOException {
        while (this.in.position() + 8L <= end) {
            long boxEnd;
            long start = this.in.position();
            long[] box = this.header();
            if (box == null) {
                return;
            }
            long l = boxEnd = box[0] == 0L ? end : start + box[0];
            if ((int)box[1] == Mp4Reader.fourcc("trex")) {
                this.in.skip(4L);
                int id = this.in.s32();
                this.in.skip(4L);
                int duration = this.in.s32();
                int size = this.in.s32();
                if (this.trackId < 0 || id == this.trackId) {
                    this.trexDuration = duration;
                    this.trexSize = size;
                }
            }
            this.in.seek(boxEnd);
        }
    }

    private void parseUdta(long end) throws IOException {
        while (this.in.position() + 8L <= end) {
            long start = this.in.position();
            long[] box = this.header();
            if (box == null) {
                return;
            }
            long boxEnd = box[0] == 0L ? end : start + box[0];
            int type = (int)box[1];
            if (type == Mp4Reader.fourcc("meta")) {
                this.in.skip(4L);
                this.parseUdta(boxEnd);
            } else if (type == Mp4Reader.fourcc("ilst")) {
                this.parseIlst(boxEnd);
            }
            this.in.seek(boxEnd);
        }
    }

    private void parseIlst(long end) throws IOException {
        String title = null;
        String artist = null;
        while (this.in.position() + 8L <= end) {
            boolean wantArtist;
            long start = this.in.position();
            long[] box = this.header();
            if (box == null) break;
            long boxEnd = box[0] == 0L ? end : start + box[0];
            int type = (int)box[1];
            boolean wantTitle = type == (0xA9000000 | Mp4Reader.fourcc("\u0000nam"));
            boolean bl = wantArtist = type == (0xA9000000 | Mp4Reader.fourcc("\u0000ART"));
            if ((wantTitle || wantArtist) && this.in.position() + 16L <= boxEnd) {
                long dataStart = this.in.position();
                long[] data = this.header();
                if (data != null && (int)data[1] == Mp4Reader.fourcc("data")) {
                    this.in.skip(8L);
                    int textLength = (int)(dataStart + data[0] - this.in.position());
                    if (textLength > 0 && textLength < 4096) {
                        String text = new String(this.in.bytes(textLength), StandardCharsets.UTF_8);
                        if (wantTitle) {
                            title = text;
                        } else {
                            artist = text;
                        }
                    }
                }
            }
            this.in.seek(boxEnd);
        }
        this.tags = this.tags.orElse(new Tags(Tags.clean(title), Tags.clean(artist)));
    }

    private void parseSidx(long start, long end) throws IOException {
        int version = this.in.u8();
        this.in.skip(3L);
        this.in.skip(4L);
        long scale = this.in.u32();
        long earliest = version == 0 ? this.in.u32() : this.in.u64();
        long firstOffset = version == 0 ? this.in.u32() : this.in.u64();
        this.in.skip(2L);
        int count = this.in.u16();
        this.segmentOffsets = new long[count];
        this.segmentTimes = new long[count];
        long offset = end + firstOffset;
        long time = earliest;
        for (int i = 0; i < count; ++i) {
            long reference = this.in.u32();
            long duration = this.in.u32();
            this.in.skip(4L);
            this.segmentOffsets[i] = offset;
            this.segmentTimes[i] = scale > 0L ? time * 1000L / scale : 0L;
            offset += reference & Integer.MAX_VALUE;
            time += duration;
        }
        if (scale > 0L) {
            this.segmentsEndMs = time * 1000L / scale;
        }
    }

    private void buildSamples(TrackState t) {
        int count;
        int n = count = t.sizes != null ? t.sizes.length : t.sizeCount;
        if (t.chunks == null || t.stscFirst == null || count == 0) {
            return;
        }
        this.sampleOffsets = new long[count];
        this.sampleSizes = new int[count];
        this.sampleTimes = new long[count];
        int sample = 0;
        for (int entry = 0; entry < t.stscFirst.length && sample < count; ++entry) {
            long firstChunk = t.stscFirst[entry] - 1L;
            long lastChunk = entry + 1 < t.stscFirst.length ? t.stscFirst[entry + 1] - 1L : (long)t.chunks.length;
            for (long chunk = firstChunk; chunk < lastChunk && chunk < (long)t.chunks.length && sample < count; ++chunk) {
                long offset = t.chunks[(int)chunk];
                for (long i = 0L; i < t.stscPerChunk[entry] && sample < count; ++sample, ++i) {
                    int size = t.sizes != null ? t.sizes[sample] : t.defaultSize;
                    this.sampleOffsets[sample] = offset;
                    this.sampleSizes[sample] = size;
                    offset += (long)size;
                }
            }
        }
        this.sampleCount = sample;
        long time = 0L;
        int at = 0;
        if (t.sttsCounts != null) {
            for (int e = 0; e < t.sttsCounts.length && at < this.sampleCount; ++e) {
                for (long i = 0L; i < t.sttsCounts[e] && at < this.sampleCount; ++i) {
                    this.sampleTimes[at++] = time;
                    time += t.sttsDeltas[e];
                }
            }
        }
        while (at < this.sampleCount) {
            this.sampleTimes[at++] = time;
        }
    }

    @Override
    public TrackFormat format() {
        return this.format;
    }

    @Override
    public long durationMs() {
        if (this.timescale <= 0L) {
            return -1L;
        }
        if (this.mediaDuration > 0L && this.mediaDuration != 0xFFFFFFFFL) {
            return Math.max(0L, this.mediaDuration - this.editSkip) * 1000L / this.timescale;
        }
        if (this.sampleCount > 0) {
            return Math.max(0L, this.sampleTimes[this.sampleCount - 1] - this.editSkip) * 1000L / this.timescale;
        }
        return this.segmentsEndMs;
    }

    @Override
    public Tags tags() {
        return this.tags;
    }

    @Override
    public Packet next() throws IOException {
        long[] sample;
        if (!this.fragmented) {
            if (this.nextSample >= this.sampleCount) {
                return null;
            }
            int i = this.nextSample++;
            this.in.seek(this.sampleOffsets[i]);
            byte[] data = this.sample(this.sampleSizes[i]);
            return data == null ? null : new Packet(data, this.usOf(this.sampleTimes[i]));
        }
        while (this.pendingAt >= this.pending.size()) {
            this.pending.clear();
            this.pendingAt = 0;
            if (this.nextFragment()) continue;
            return null;
        }
        if ((sample = this.pending.get(this.pendingAt++))[0] > this.in.position()) {
            this.in.seek(sample[0]);
        } else if (sample[0] < this.in.position()) {
            if (!this.in.canSeek()) {
                throw new IOException("MP4 fragment samples run backwards");
            }
            this.in.seek(sample[0]);
        }
        byte[] data = this.sample(sample[1]);
        return data == null ? null : new Packet(data, this.usOf(sample[2]));
    }

    private byte[] sample(long size) throws IOException {
        if (size < 0L || size > 0x4000000L) {
            throw new IOException("Broken MP4 sample of " + size + " bytes");
        }
        if (size > this.in.remaining()) {
            return null;
        }
        byte[] data = new byte[(int)size];
        return this.in.readAtMost(data, 0, data.length) < data.length ? null : data;
    }

    private long usOf(long time) {
        return this.timescale > 0L ? (time - this.editSkip) * 1000000L / this.timescale : Long.MIN_VALUE;
    }

    private boolean nextFragment() throws IOException {
        while (true) {
            long start = this.in.position();
            if (this.length > 0L && start + 8L > this.length) {
                return false;
            }
            long[] box = this.header();
            if (box == null) {
                return false;
            }
            long size = box[0];
            int type = (int)box[1];
            if (size == 0L) {
                if (type == Mp4Reader.fourcc("mdat")) continue;
                return false;
            }
            long end = start + size;
            if (type == Mp4Reader.fourcc("moof")) {
                this.parseMoof(start, end);
                this.in.seek(end);
                if (this.pending.isEmpty()) continue;
                return true;
            }
            if (type == Mp4Reader.fourcc("mdat") && !this.pending.isEmpty()) {
                return true;
            }
            this.in.seek(end);
        }
    }

    private void parseMoof(long moofStart, long end) throws IOException {
        while (this.in.position() + 8L <= end) {
            long boxEnd;
            long start = this.in.position();
            long[] box = this.header();
            if (box == null) {
                return;
            }
            long l = boxEnd = box[0] == 0L ? end : start + box[0];
            if ((int)box[1] == Mp4Reader.fourcc("traf")) {
                this.parseTraf(moofStart, boxEnd);
            }
            this.in.seek(boxEnd);
        }
    }

    private void parseTraf(long moofStart, long end) throws IOException {
        int id = -1;
        long base = moofStart;
        int defaultDuration = this.trexDuration;
        int defaultSize = this.trexSize;
        long dataEnd = moofStart;
        while (this.in.position() + 8L <= end) {
            long start = this.in.position();
            long[] box = this.header();
            if (box == null) {
                return;
            }
            long boxEnd = box[0] == 0L ? end : start + box[0];
            int type = (int)box[1];
            if (type == Mp4Reader.fourcc("tfhd")) {
                this.in.u8();
                flags = this.in.u24();
                id = this.in.s32();
                if ((flags & 1) != 0) {
                    base = this.in.u64();
                }
                if ((flags & 2) != 0) {
                    this.in.skip(4L);
                }
                if ((flags & 8) != 0) {
                    defaultDuration = this.in.s32();
                }
                if ((flags & 0x10) != 0) {
                    defaultSize = this.in.s32();
                }
            } else if (type == Mp4Reader.fourcc("tfdt")) {
                int version = this.in.u8();
                this.in.skip(3L);
                this.fragmentTime = version == 1 ? this.in.u64() : this.in.u32();
            } else if (type == Mp4Reader.fourcc("trun") && (this.trackId < 0 || id == this.trackId)) {
                long offset;
                this.in.u8();
                flags = this.in.u24();
                long declared = this.in.u32();
                long l = offset = (flags & 1) != 0 ? base + (long)this.in.s32() : dataEnd;
                if ((flags & 4) != 0) {
                    this.in.skip(4L);
                }
                int bits = 32 * Integer.bitCount(flags & 0xF00);
                int count = Mp4Reader.entries(declared, boxEnd, this.in.position(), bits);
                if (bits == 0 && count > 65536) {
                    throw new IOException("Broken MP4 run of " + count + " samples");
                }
                long time = this.fragmentTime;
                for (int i = 0; i < count; ++i) {
                    long size;
                    long duration = (flags & 0x100) != 0 ? this.in.u32() : (long)defaultDuration;
                    long l2 = size = (flags & 0x200) != 0 ? this.in.u32() : (long)defaultSize;
                    if ((flags & 0x400) != 0) {
                        this.in.skip(4L);
                    }
                    if ((flags & 0x800) != 0) {
                        this.in.skip(4L);
                    }
                    this.pending.add(new long[]{offset, size, time});
                    offset += size;
                    time += duration;
                }
                dataEnd = offset;
                this.fragmentTime = time;
            }
            this.in.seek(boxEnd);
        }
    }

    @Override
    public boolean canSeek() {
        return this.in.canSeek();
    }

    @Override
    public long seek(long targetMs) throws IOException {
        long target = Math.max(0L, targetMs) * this.timescale / 1000L + this.editSkip;
        if (!this.fragmented) {
            int lo = 0;
            int hi = this.sampleCount - 1;
            while (lo < hi) {
                int mid = lo + hi + 1 >>> 1;
                if (this.sampleTimes[mid] <= target) {
                    lo = mid;
                    continue;
                }
                hi = mid - 1;
            }
            this.nextSample = Math.max(0, lo);
            return this.sampleCount == 0 ? 0L : Math.max(0L, this.usOf(this.sampleTimes[this.nextSample]) / 1000L);
        }
        this.pending.clear();
        this.pendingAt = 0;
        if (this.segmentOffsets != null && this.segmentOffsets.length > 0) {
            int i = 0;
            while (i + 1 < this.segmentTimes.length && this.segmentTimes[i + 1] <= targetMs) {
                ++i;
            }
            this.in.seek(this.segmentOffsets[i]);
        } else {
            this.in.seek(this.firstFragment >= 0L ? this.firstFragment : 0L);
            while (true) {
                long start = this.in.position();
                if (!this.nextFragment()) {
                    this.in.seek(start);
                    break;
                }
                long[] last = this.pending.get(this.pending.size() - 1);
                if (last[2] >= target) {
                    this.pending.clear();
                    this.in.seek(start);
                    break;
                }
                this.pending.clear();
                this.pendingAt = 0;
            }
        }
        return targetMs;
    }

    private static final class TrackState {
        int id;
        boolean audio;
        long timescale;
        long duration;
        TrackFormat format;
        long[] sttsCounts;
        long[] sttsDeltas;
        long[] stscFirst;
        long[] stscPerChunk;
        int[] sizes;
        int defaultSize;
        int sizeCount;
        long[] chunks;
        long editSkip;

        private TrackState() {
        }
    }
}

