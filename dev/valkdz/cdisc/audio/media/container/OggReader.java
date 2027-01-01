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
import dev.valkdz.cdisc.audio.media.container.VorbisComments;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;

public final class OggReader
implements Demuxer {
    private static final int SYNC_SEARCH = 0x100000;
    private final MediaReader in;
    private final ArrayDeque<Packet> queue = new ArrayDeque();
    private final ByteArrayOutputStream partial = new ByteArrayOutputStream();
    private int serial;
    private boolean serialKnown;
    private TrackFormat format;
    private Tags tags = Tags.NONE;
    private int sampleRate;
    private long granuleOffset;
    private long lastGranule = -1L;
    private long dataStart;
    private long durationMs = -1L;
    private boolean ended;
    private boolean skipContinued;

    public OggReader(MediaInput input) throws IOException {
        this.in = new MediaReader(input, 65536);
        this.open();
    }

    private void open() throws IOException {
        ArrayList<byte[]> headers = new ArrayList<byte[]>();
        Packet first = this.rawNext();
        if (first == null) {
            throw new IOException("The Ogg stream is empty");
        }
        byte[] id = Arrays.copyOfRange(first.data(), first.offset(), first.offset() + first.length());
        if (OggReader.startsWith(id, "OpusHead")) {
            int channels = id[9] & 0xFF;
            int preSkip = id[10] & 0xFF | (id[11] & 0xFF) << 8;
            this.sampleRate = 48000;
            this.granuleOffset = preSkip;
            Packet comments = this.rawNext();
            if (comments != null && OggReader.startsWithAt(comments, "OpusTags")) {
                this.tags = VorbisComments.parse(OggReader.copy(comments), 8);
            } else if (comments != null) {
                this.queue.addFirst(comments);
            }
            this.format = TrackFormat.of(Codec.OPUS, 48000, channels, id).withSkip(preSkip, 80L);
        } else if (id.length >= 7 && id[0] == 1 && OggReader.startsWithAt(first, 1, "vorbis")) {
            int channels = id[11] & 0xFF;
            this.sampleRate = (int)((long)id[12] & 0xFFL | ((long)id[13] & 0xFFL) << 8 | ((long)id[14] & 0xFFL) << 16 | ((long)id[15] & 0xFFL) << 24);
            headers.add(id);
            for (int i = 0; i < 2; ++i) {
                Packet header = this.rawNext();
                if (header == null) {
                    throw new IOException("The Vorbis headers are incomplete");
                }
                byte[] bytes = OggReader.copy(header);
                if (i == 0 && bytes.length > 7 && bytes[0] == 3) {
                    this.tags = VorbisComments.parse(bytes, 7);
                }
                headers.add(bytes);
            }
            this.format = TrackFormat.of(Codec.VORBIS, this.sampleRate, channels, null).withHeaders(headers);
        } else if (id.length >= 51 && id[0] == 127 && OggReader.startsWithAt(first, 1, "FLAC")) {
            Packet header;
            byte[] streamInfo = Arrays.copyOfRange(id, 17, 51);
            this.sampleRate = (streamInfo[10] & 0xFF) << 12 | (streamInfo[11] & 0xFF) << 4 | (streamInfo[12] & 0xF0) >> 4;
            int channels = ((streamInfo[12] & 0xE) >> 1) + 1;
            int extra = (id[7] & 0xFF) << 8 | id[8] & 0xFF;
            for (int i = 0; i < extra && (header = this.rawNext()) != null; ++i) {
                byte[] bytes = OggReader.copy(header);
                if (bytes.length <= 4 || (bytes[0] & 0x7F) != 4) continue;
                this.tags = this.tags.orElse(VorbisComments.parse(bytes, 4));
            }
            this.format = TrackFormat.of(Codec.FLAC, this.sampleRate, channels, streamInfo);
        } else {
            throw new IOException("The Ogg stream holds no Opus, Vorbis or FLAC audio");
        }
        this.dataStart = this.in.position();
        this.findDuration();
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private void findDuration() throws IOException {
        long length = this.in.length();
        if (!this.in.canSeek() || length <= 0L) {
            return;
        }
        long here = this.in.position();
        try {
            long from = Math.max(this.dataStart, length - 131072L);
            this.in.seek(from);
            long granule = -1L;
            byte[] header = new byte[27];
            while (this.syncPage()) {
                this.in.peek(header, 27);
                long g = OggReader.le64(header, 6);
                int s = OggReader.le32(header, 14);
                if (s == this.serial && g >= 0L) {
                    granule = g;
                }
                this.in.skip(4L);
            }
            if (granule > 0L && this.sampleRate > 0) {
                this.durationMs = (granule - this.granuleOffset) * 1000L / (long)this.sampleRate;
            }
        }
        finally {
            this.in.seek(here);
            this.ended = false;
        }
    }

    private static boolean startsWith(byte[] data, String text) {
        if (data.length < text.length()) {
            return false;
        }
        for (int i = 0; i < text.length(); ++i) {
            if (data[i] == text.charAt(i)) continue;
            return false;
        }
        return true;
    }

    private static boolean startsWithAt(Packet packet, String text) {
        return OggReader.startsWithAt(packet, 0, text);
    }

    private static boolean startsWithAt(Packet packet, int at, String text) {
        if (packet.length() < at + text.length()) {
            return false;
        }
        for (int i = 0; i < text.length(); ++i) {
            if (packet.data()[packet.offset() + at + i] == text.charAt(i)) continue;
            return false;
        }
        return true;
    }

    private static byte[] copy(Packet packet) {
        return Arrays.copyOfRange(packet.data(), packet.offset(), packet.offset() + packet.length());
    }

    private boolean syncPage() throws IOException {
        byte[] look = new byte[4];
        for (int scanned = 0; scanned < 0x100000; ++scanned) {
            if (this.in.peek(look, 4) < 4) {
                return false;
            }
            if (look[0] == 79 && look[1] == 103 && look[2] == 103 && look[3] == 83) {
                return true;
            }
            this.in.skip(1L);
        }
        return false;
    }

    private Packet rawNext() throws IOException {
        while (this.queue.isEmpty()) {
            if (!this.ended && this.readPage()) continue;
            return null;
        }
        return this.queue.poll();
    }

    private boolean readPage() throws IOException {
        boolean continued;
        if (!this.syncPage()) {
            this.ended = true;
            return false;
        }
        byte[] header = this.in.bytes(27);
        int type = header[5] & 0xFF;
        long granule = OggReader.le64(header, 6);
        int pageSerial = OggReader.le32(header, 14);
        int segments = header[26] & 0xFF;
        byte[] lacing = this.in.bytes(segments);
        int total = 0;
        for (byte b : lacing) {
            total += b & 0xFF;
        }
        byte[] body = this.in.bytes(total);
        if (!this.serialKnown) {
            this.serial = pageSerial;
            this.serialKnown = true;
        }
        if (pageSerial != this.serial) {
            return true;
        }
        boolean bl = continued = (type & 1) != 0;
        if (!continued) {
            this.partial.reset();
        }
        boolean dropping = continued && this.skipContinued;
        this.skipContinued = false;
        long pageStartTime = this.lastGranule >= 0L && this.sampleRate > 0 ? Math.max(0L, this.lastGranule - this.granuleOffset) * 1000000L / (long)this.sampleRate : Long.MIN_VALUE;
        boolean firstOnPage = true;
        int at = 0;
        for (int i = 0; i < segments; ++i) {
            int size = lacing[i] & 0xFF;
            if (!dropping) {
                this.partial.write(body, at, size);
            }
            at += size;
            if (size < 255 && dropping) {
                dropping = false;
                this.partial.reset();
                continue;
            }
            if (size >= 255) continue;
            byte[] packet = this.partial.toByteArray();
            this.partial.reset();
            this.queue.add(new Packet(packet, firstOnPage ? pageStartTime : Long.MIN_VALUE));
            firstOnPage = false;
        }
        if (granule >= 0L) {
            this.lastGranule = granule;
        }
        if ((type & 4) != 0) {
            this.ended = true;
        }
        return true;
    }

    private static long le64(byte[] b, int at) {
        long v = 0L;
        for (int i = 7; i >= 0; --i) {
            v = v << 8 | (long)(b[at + i] & 0xFF);
        }
        return v;
    }

    private static int le32(byte[] b, int at) {
        return b[at] & 0xFF | (b[at + 1] & 0xFF) << 8 | (b[at + 2] & 0xFF) << 16 | (b[at + 3] & 0xFF) << 24;
    }

    @Override
    public TrackFormat format() {
        return this.format;
    }

    @Override
    public long durationMs() {
        return this.durationMs;
    }

    @Override
    public Tags tags() {
        return this.tags;
    }

    @Override
    public Packet next() throws IOException {
        return this.rawNext();
    }

    @Override
    public boolean canSeek() {
        return this.in.canSeek() && this.durationMs > 0L;
    }

    @Override
    public long seek(long targetMs) throws IOException {
        long target = Math.max(0L, targetMs) * (long)this.sampleRate / 1000L + this.granuleOffset;
        long lo = this.dataStart;
        long hi = this.in.length();
        long best = this.dataStart;
        long bestGranule = 0L;
        byte[] header = new byte[27];
        while (hi - lo > 8192L) {
            long mid = (lo + hi) / 2L;
            this.in.seek(mid);
            this.ended = false;
            if (!this.syncPage()) {
                hi = mid;
                continue;
            }
            long pageAt = this.in.position();
            this.in.peek(header, 27);
            long granule = OggReader.le64(header, 6);
            if (granule < 0L || OggReader.le32(header, 14) != this.serial) {
                lo = pageAt + 1L;
                continue;
            }
            if (granule < target) {
                best = pageAt;
                bestGranule = granule;
                lo = pageAt + 1L;
                continue;
            }
            hi = mid;
        }
        this.in.seek(best);
        this.queue.clear();
        this.partial.reset();
        this.ended = false;
        long l = this.lastGranule = best == this.dataStart ? -1L : bestGranule;
        if (best != this.dataStart) {
            this.readPage();
            this.queue.clear();
            this.partial.reset();
            this.skipContinued = true;
        } else {
            this.lastGranule = this.granuleOffset;
        }
        return Math.max(0L, (this.lastGranule - this.granuleOffset) * 1000L / (long)this.sampleRate);
    }
}

