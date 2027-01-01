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
import dev.valkdz.cdisc.audio.media.container.Mp4Reader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class MatroskaReader
implements Demuxer {
    private static final long UNKNOWN = -1L;
    private static final int EBML = 440786851;
    private static final int SEGMENT = 408125543;
    private static final int SEEK_HEAD = 290298740;
    private static final int SEEK = 19899;
    private static final int SEEK_ID = 21419;
    private static final int SEEK_POSITION = 21420;
    private static final int INFO = 357149030;
    private static final int TIMECODE_SCALE = 2807729;
    private static final int DURATION = 17545;
    private static final int TITLE = 31657;
    private static final int TRACKS = 374648427;
    private static final int TRACK_ENTRY = 174;
    private static final int TRACK_NUMBER = 215;
    private static final int TRACK_TYPE = 131;
    private static final int CODEC_ID = 134;
    private static final int CODEC_PRIVATE = 25506;
    private static final int CODEC_DELAY = 22186;
    private static final int AUDIO = 225;
    private static final int SAMPLING_FREQUENCY = 181;
    private static final int CHANNELS = 159;
    private static final int BIT_DEPTH = 25188;
    private static final int CUES = 475249515;
    private static final int CUE_POINT = 187;
    private static final int CUE_TIME = 179;
    private static final int CUE_TRACK_POSITIONS = 183;
    private static final int CUE_TRACK = 247;
    private static final int CUE_CLUSTER_POSITION = 241;
    private static final int CLUSTER = 524531317;
    private static final int CLUSTER_TIMECODE = 231;
    private static final int SIMPLE_BLOCK = 163;
    private static final int BLOCK_GROUP = 160;
    private static final int BLOCK = 161;
    private static final int TAGS = 307544935;
    private static final int TAG = 29555;
    private static final int SIMPLE_TAG = 26568;
    private static final int TAG_NAME = 17827;
    private static final int TAG_STRING = 17543;
    private final MediaReader in;
    private final ArrayDeque<Packet> queue = new ArrayDeque();
    private long segmentStart;
    private long segmentEnd = Long.MAX_VALUE;
    private long timecodeScale = 1000000L;
    private double duration = -1.0;
    private long trackNumber = -1L;
    private long codecDelayNs;
    private TrackFormat format;
    private Tags tags = Tags.NONE;
    private String title;
    private long clusterTime;
    private long firstCluster = -1L;
    private long cuesPosition = -1L;
    private long[] cueTimes;
    private long[] cuePositions;

    public MatroskaReader(MediaInput input) throws IOException {
        this.in = new MediaReader(input, 65536);
        this.open();
    }

    private long id() throws IOException {
        int first = this.in.u8();
        if (first == 0) {
            throw new IOException("Bad EBML element id");
        }
        int length = Integer.numberOfLeadingZeros(first) - 23;
        long value = first;
        for (int i = 1; i < length; ++i) {
            value = value << 8 | (long)this.in.u8();
        }
        return value;
    }

    private long size() throws IOException {
        int first = this.in.u8();
        if (first == 0) {
            throw new IOException("Bad EBML size");
        }
        int length = Integer.numberOfLeadingZeros(first) - 23;
        long value = first & 255 >> length;
        boolean allOnes = value == (long)(255 >> length);
        for (int i = 1; i < length; ++i) {
            int b = this.in.u8();
            if (b != 255) {
                allOnes = false;
            }
            value = value << 8 | (long)b;
        }
        return allOnes ? -1L : value;
    }

    private long uint(long size) throws IOException {
        if (size > 8L) {
            throw new IOException("Bad EBML integer of " + size + " bytes");
        }
        long value = 0L;
        for (long i = 0L; i < size; ++i) {
            value = value << 8 | (long)this.in.u8();
        }
        return value;
    }

    private double floating(long size) throws IOException {
        if (size == 4L) {
            return Float.intBitsToFloat((int)this.uint(4L));
        }
        if (size == 8L) {
            return Double.longBitsToDouble(this.uint(8L));
        }
        this.in.skip(size);
        return 0.0;
    }

    private String string(long size) throws IOException {
        int end;
        byte[] bytes = this.in.bytes((int)Math.min(size, 0x100000L));
        if (size > (long)bytes.length) {
            this.in.skip(size - (long)bytes.length);
        }
        for (end = bytes.length; end > 0 && bytes[end - 1] == 0; --end) {
        }
        return new String(bytes, 0, end, StandardCharsets.UTF_8);
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private void open() throws IOException {
        long size;
        if (this.id() != 440786851L) {
            throw new IOException("Not a Matroska or WebM stream");
        }
        this.in.skip(this.size());
        while (true) {
            long id = this.id();
            size = this.size();
            if (id == 408125543L) {
                this.segmentStart = this.in.position();
                if (size == -1L) break;
                this.segmentEnd = this.segmentStart + size;
                break;
            }
            if (size == -1L) {
                throw new IOException("The Matroska stream has no segment");
            }
            this.in.skip(size);
        }
        while (this.firstCluster < 0L && this.in.position() < this.segmentEnd && !this.in.eof()) {
            long end;
            long start = this.in.position();
            long id = this.id();
            long size2 = this.size();
            long l = end = size2 == -1L ? -1L : this.in.position() + size2;
            if (id == 524531317L) {
                this.firstCluster = start;
                this.in.seek(start);
                break;
            }
            if (size2 == -1L) {
                throw new IOException("A Matroska element of unknown size before the first cluster");
            }
            if (id == 357149030L) {
                this.readInfo(end);
            } else if (id == 374648427L) {
                this.readTracks(end);
            } else if (id == 290298740L) {
                this.readSeekHead(end);
            } else if (id == 475249515L) {
                this.readCues(end);
            } else if (id == 307544935L) {
                this.readTags(end);
            }
            this.in.seek(end);
        }
        if (this.format == null) {
            throw new IOException("The Matroska stream holds no audio track we can play");
        }
        if (this.title != null) {
            this.tags = this.tags.orElse(new Tags(Tags.clean(this.title), null));
        }
        if (this.cueTimes == null && this.cuesPosition > 0L && this.in.canSeek()) {
            long here = this.in.position();
            try {
                this.in.seek(this.cuesPosition);
                if (this.id() == 475249515L && (size = this.size()) != -1L) {
                    this.readCues(this.in.position() + size);
                }
            }
            catch (IOException iOException) {
            }
            finally {
                this.in.seek(here);
            }
        }
    }

    private void readInfo(long end) throws IOException {
        while (this.in.position() < end) {
            long id = this.id();
            long size = this.size();
            if (id == 2807729L) {
                this.timecodeScale = this.uint(size);
                continue;
            }
            if (id == 17545L) {
                this.duration = this.floating(size);
                continue;
            }
            if (id == 31657L) {
                this.title = this.string(size);
                continue;
            }
            this.in.skip(size);
        }
    }

    private void readSeekHead(long end) throws IOException {
        while (this.in.position() < end) {
            long id = this.id();
            long size = this.size();
            if (id != 19899L) {
                this.in.skip(size);
                continue;
            }
            long seekEnd = this.in.position() + size;
            long target = -1L;
            long position = -1L;
            while (this.in.position() < seekEnd) {
                long child = this.id();
                long childSize = this.size();
                if (child == 21419L) {
                    target = this.uint(childSize);
                    continue;
                }
                if (child == 21420L) {
                    position = this.uint(childSize);
                    continue;
                }
                this.in.skip(childSize);
            }
            if (target != 475249515L || position < 0L) continue;
            this.cuesPosition = this.segmentStart + position;
        }
    }

    private void readCues(long end) throws IOException {
        ArrayList<long[]> points = new ArrayList<long[]>();
        while (this.in.position() < end) {
            long id = this.id();
            long size = this.size();
            if (id != 187L) {
                this.in.skip(size);
                continue;
            }
            long pointEnd = this.in.position() + size;
            long time = -1L;
            long position = -1L;
            while (this.in.position() < pointEnd) {
                long child = this.id();
                long childSize = this.size();
                if (child == 179L) {
                    time = this.uint(childSize);
                    continue;
                }
                if (child == 183L && position < 0L) {
                    long positionsEnd = this.in.position() + childSize;
                    long track = -1L;
                    long cluster = -1L;
                    while (this.in.position() < positionsEnd) {
                        long grand = this.id();
                        long grandSize = this.size();
                        if (grand == 247L) {
                            track = this.uint(grandSize);
                            continue;
                        }
                        if (grand == 241L) {
                            cluster = this.uint(grandSize);
                            continue;
                        }
                        this.in.skip(grandSize);
                    }
                    if (this.trackNumber >= 0L && track != this.trackNumber) continue;
                    position = cluster;
                    continue;
                }
                this.in.skip(childSize);
            }
            if (time < 0L || position < 0L) continue;
            points.add(new long[]{time, this.segmentStart + position});
        }
        this.cueTimes = new long[points.size()];
        this.cuePositions = new long[points.size()];
        for (int i = 0; i < points.size(); ++i) {
            this.cueTimes[i] = ((long[])points.get(i))[0];
            this.cuePositions[i] = ((long[])points.get(i))[1];
        }
    }

    private void readTags(long end) throws IOException {
        String tagTitle = null;
        String artist = null;
        while (this.in.position() < end) {
            long id = this.id();
            long size = this.size();
            if (id == 29555L) continue;
            if (id == 26568L) {
                long tagEnd = this.in.position() + size;
                String name = null;
                String value = null;
                while (this.in.position() < tagEnd) {
                    long child = this.id();
                    long childSize = this.size();
                    if (child == 17827L) {
                        name = this.string(childSize);
                        continue;
                    }
                    if (child == 17543L) {
                        value = this.string(childSize);
                        continue;
                    }
                    this.in.skip(childSize);
                }
                if ("TITLE".equalsIgnoreCase(name) && tagTitle == null) {
                    tagTitle = value;
                }
                if (!"ARTIST".equalsIgnoreCase(name) || artist != null) continue;
                artist = value;
                continue;
            }
            this.in.skip(size);
        }
        this.tags = this.tags.orElse(new Tags(Tags.clean(tagTitle), Tags.clean(artist)));
    }

    private void readTracks(long end) throws IOException {
        while (this.in.position() < end) {
            TrackFormat found;
            long id = this.id();
            long size = this.size();
            if (id != 174L) {
                this.in.skip(size);
                continue;
            }
            long entryEnd = this.in.position() + size;
            long number = -1L;
            long type = -1L;
            String codec = null;
            byte[] codecPrivate = null;
            long delay = 0L;
            double rate = 8000.0;
            int channels = 1;
            int bitDepth = 0;
            while (this.in.position() < entryEnd) {
                long child = this.id();
                long childSize = this.size();
                if (child == 215L) {
                    number = this.uint(childSize);
                    continue;
                }
                if (child == 131L) {
                    type = this.uint(childSize);
                    continue;
                }
                if (child == 134L) {
                    codec = this.string(childSize);
                    continue;
                }
                if (child == 25506L) {
                    codecPrivate = this.in.bytes((int)childSize);
                    continue;
                }
                if (child == 22186L) {
                    delay = this.uint(childSize);
                    continue;
                }
                if (child == 225L) {
                    long audioEnd = this.in.position() + childSize;
                    while (this.in.position() < audioEnd) {
                        long grand = this.id();
                        long grandSize = this.size();
                        if (grand == 181L) {
                            rate = this.floating(grandSize);
                            continue;
                        }
                        if (grand == 159L) {
                            channels = (int)this.uint(grandSize);
                            continue;
                        }
                        if (grand == 25188L) {
                            bitDepth = (int)this.uint(grandSize);
                            continue;
                        }
                        this.in.skip(grandSize);
                    }
                    continue;
                }
                this.in.skip(childSize);
            }
            if (type != 2L || this.format != null || codec == null || (found = MatroskaReader.formatOf(codec, codecPrivate, (int)Math.round(rate), channels, bitDepth)) == null) continue;
            if (delay > 0L && found.codec() != Codec.OPUS && found.codec() != Codec.VORBIS) {
                found = found.withSkip((int)((delay * (long)found.sampleRate() + 500000000L) / 1000000000L), found.seekPrerollMs());
            }
            this.format = found;
            this.trackNumber = number;
            this.codecDelayNs = delay;
        }
    }

    private static TrackFormat formatOf(String codec, byte[] priv, int rate, int channels, int bitDepth) throws IOException {
        if (codec.equals("A_OPUS")) {
            if (priv == null || priv.length < 19) {
                return null;
            }
            int preSkip = priv[10] & 0xFF | (priv[11] & 0xFF) << 8;
            return TrackFormat.of(Codec.OPUS, 48000, priv[9] & 0xFF, priv).withSkip(preSkip, 80L);
        }
        if (codec.equals("A_VORBIS")) {
            List<byte[]> headers = MatroskaReader.xiph(priv);
            return headers == null ? null : TrackFormat.of(Codec.VORBIS, rate, channels, null).withHeaders(headers);
        }
        if (codec.startsWith("A_AAC")) {
            byte[] asc = priv;
            if (asc == null || asc.length < 2) {
                int profile = codec.contains("/MAIN") ? 1 : 2;
                int index = 4;
                for (int i = 0; i < AacDecoder.SAMPLE_RATES.length; ++i) {
                    if (AacDecoder.SAMPLE_RATES[i] != rate) continue;
                    index = i;
                }
                asc = AacDecoder.configFor(profile, index, channels);
            }
            AacDecoder.Config config = AacDecoder.parseConfig(asc);
            return TrackFormat.of(Codec.AAC, config.sampleRate(), config.outputChannels(), asc);
        }
        if (codec.equals("A_MPEG/L3") || codec.equals("A_MPEG/L2") || codec.equals("A_MPEG/L1")) {
            return TrackFormat.of(Codec.MP3, rate, channels, null);
        }
        if (codec.equals("A_FLAC")) {
            if (priv == null || priv.length < 42) {
                return null;
            }
            return Mp4Reader.flacFromBlocks(Arrays.copyOfRange(priv, 4, priv.length), rate, channels);
        }
        if (codec.equals("A_PCM/INT/LIT") || codec.equals("A_PCM/INT/BIG")) {
            return TrackFormat.pcm(rate, channels, bitDepth > 0 ? bitDepth : 16, codec.endsWith("BIG"), false);
        }
        if (codec.equals("A_PCM/FLOAT/IEEE")) {
            return TrackFormat.pcm(rate, channels, bitDepth > 0 ? bitDepth : 32, false, true);
        }
        return null;
    }

    private static List<byte[]> xiph(byte[] priv) {
        if (priv == null || priv.length < 3) {
            return null;
        }
        int count = (priv[0] & 0xFF) + 1;
        int at = 1;
        int[] sizes = new int[count];
        int total = 0;
        for (int i = 0; i < count - 1; ++i) {
            int b;
            int size = 0;
            do {
                if (at >= priv.length) {
                    return null;
                }
                b = priv[at++] & 0xFF;
                size += b;
            } while (b == 255);
            sizes[i] = size;
            total += size;
        }
        sizes[count - 1] = priv.length - at - total;
        if (sizes[count - 1] < 0) {
            return null;
        }
        ArrayList<byte[]> out = new ArrayList<byte[]>();
        for (int size : sizes) {
            out.add(Arrays.copyOfRange(priv, at, at + size));
            at += size;
        }
        return out;
    }

    @Override
    public TrackFormat format() {
        return this.format;
    }

    @Override
    public long durationMs() {
        return this.duration > 0.0 ? (long)(this.duration * (double)this.timecodeScale / 1000000.0) : -1L;
    }

    @Override
    public Tags tags() {
        return this.tags;
    }

    @Override
    public Packet next() throws IOException {
        while (this.queue.isEmpty()) {
            long size;
            long id;
            if (this.in.position() >= this.segmentEnd || this.in.eof()) {
                return null;
            }
            try {
                id = this.id();
                size = this.size();
            }
            catch (IOException e) {
                return null;
            }
            if (id == 524531317L || id == 408125543L || id == 160L) continue;
            if (id == 231L) {
                this.clusterTime = this.uint(size);
                continue;
            }
            if (id == 163L || id == 161L) {
                this.readBlock(size);
                continue;
            }
            if (size == -1L) {
                return null;
            }
            this.in.skip(size);
        }
        return this.queue.poll();
    }

    private void readBlock(long size) throws IOException {
        int i;
        long end = this.in.position() + size;
        long track = this.blockTrack();
        if (track != this.trackNumber) {
            this.in.seek(end);
            return;
        }
        short relative = (short)this.in.u16();
        int flags = this.in.u8();
        long time = (this.clusterTime + (long)relative) * this.timecodeScale / 1000L - this.codecDelayNs / 1000L;
        int lacing = flags >> 1 & 3;
        if (lacing == 0) {
            this.queue.add(new Packet(this.in.bytes((int)(end - this.in.position())), time));
            return;
        }
        int frames = this.in.u8() + 1;
        int[] sizes = new int[frames];
        if (lacing == 1) {
            for (i = 0; i < frames - 1; ++i) {
                int b;
                int s = 0;
                do {
                    b = this.in.u8();
                    s += b;
                } while (b == 255);
                sizes[i] = s;
            }
        } else if (lacing == 3) {
            sizes[0] = (int)this.vint();
            for (i = 1; i < frames - 1; ++i) {
                long start = this.in.position();
                long raw = this.vint();
                int length = (int)(this.in.position() - start);
                long bias = (1L << 7 * length - 1) - 1L;
                sizes[i] = (int)((long)sizes[i - 1] + raw - bias);
            }
        }
        long remaining = end - this.in.position();
        if (lacing == 2) {
            for (i = 0; i < frames; ++i) {
                sizes[i] = (int)(remaining / (long)frames);
            }
        } else {
            long used = 0L;
            for (int i2 = 0; i2 < frames - 1; ++i2) {
                used += (long)sizes[i2];
            }
            sizes[frames - 1] = (int)(remaining - used);
        }
        for (int i3 = 0; i3 < frames; ++i3) {
            if (sizes[i3] < 0) {
                throw new IOException("Bad Matroska lacing");
            }
            this.queue.add(new Packet(this.in.bytes(sizes[i3]), i3 == 0 ? time : Long.MIN_VALUE));
        }
    }

    private long blockTrack() throws IOException {
        return this.vint();
    }

    private long vint() throws IOException {
        int first = this.in.u8();
        int length = Integer.numberOfLeadingZeros(first) - 23;
        long value = first & 255 >> length;
        for (int i = 1; i < length; ++i) {
            value = value << 8 | (long)this.in.u8();
        }
        return value;
    }

    @Override
    public boolean canSeek() {
        return this.in.canSeek() && this.firstCluster >= 0L;
    }

    @Override
    public long seek(long targetMs) throws IOException {
        long target = Math.max(0L, targetMs) * 1000000L / this.timecodeScale;
        this.queue.clear();
        if (this.cueTimes != null && this.cueTimes.length > 0) {
            int best = 0;
            for (int i = 0; i < this.cueTimes.length; ++i) {
                if (this.cueTimes[i] > target) continue;
                best = i;
            }
            this.in.seek(this.cuePositions[best]);
            return this.cueTimes[best] * this.timecodeScale / 1000000L;
        }
        long position = this.firstCluster;
        long time = 0L;
        this.in.seek(this.firstCluster);
        while (this.in.position() < this.segmentEnd && !this.in.eof()) {
            long start = this.in.position();
            long id = this.id();
            long size = this.size();
            if (id != 524531317L || size == -1L) break;
            long end = this.in.position() + size;
            long clusterStart = -1L;
            if (this.id() == 231L) {
                clusterStart = this.uint(this.size());
            }
            if (clusterStart > target) break;
            position = start;
            time = Math.max(0L, clusterStart);
            this.in.seek(end);
        }
        this.in.seek(position);
        return time * this.timecodeScale / 1000000L;
    }
}

