/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media;

import dev.valkdz.cdisc.audio.media.Packet;
import java.io.IOException;

public interface AudioDecoder {
    public int sampleRate();

    public int channels();

    public int maxSamples();

    public int decode(Packet var1, float[][] var2) throws IOException;

    public void reset();
}

