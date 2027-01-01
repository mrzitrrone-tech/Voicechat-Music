/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media;

import dev.valkdz.cdisc.audio.media.Packet;
import dev.valkdz.cdisc.audio.media.Tags;
import dev.valkdz.cdisc.audio.media.TrackFormat;
import java.io.Closeable;
import java.io.IOException;

public interface Demuxer
extends Closeable {
    public TrackFormat format();

    public long durationMs();

    public Packet next() throws IOException;

    default public boolean canSeek() {
        return false;
    }

    default public long seek(long targetMs) throws IOException {
        throw new IOException("This stream cannot seek");
    }

    default public Tags tags() {
        return Tags.NONE;
    }

    @Override
    default public void close() throws IOException {
    }
}

