/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media;

import dev.valkdz.cdisc.audio.media.Demuxer;
import dev.valkdz.cdisc.audio.media.Packet;
import dev.valkdz.cdisc.audio.media.TrackFormat;
import java.io.IOException;

public final class ChainedDemuxer
implements Demuxer {
    private final Segments segments;
    private Demuxer current;
    private final TrackFormat format;

    public ChainedDemuxer(Segments segments) throws IOException {
        this.segments = segments;
        this.current = segments.next();
        if (this.current == null) {
            throw new IOException("The stream has no segments");
        }
        this.format = this.current.format();
    }

    @Override
    public TrackFormat format() {
        return this.format;
    }

    @Override
    public long durationMs() {
        return -1L;
    }

    @Override
    public Packet next() throws IOException {
        while (this.current != null) {
            Packet packet = this.current.next();
            if (packet != null) {
                return new Packet(packet.data(), packet.offset(), packet.length(), Long.MIN_VALUE);
            }
            this.current.close();
            this.current = this.segments.next();
        }
        return null;
    }

    @Override
    public void close() throws IOException {
        Demuxer open = this.current;
        this.current = null;
        if (open != null) {
            open.close();
        }
    }

    public static interface Segments {
        public Demuxer next() throws IOException;
    }
}

