/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.player;

public final class AudioFrame {
    public static final int SAMPLES = 960;
    public static final int CHANNELS = 2;
    public static final int BYTES = 3840;
    public static final int SAMPLE_RATE = 48000;
    private final byte[] data;
    private final long timecode;

    AudioFrame(byte[] data, long timecode) {
        this.data = data;
        this.timecode = timecode;
    }

    public byte[] getData() {
        return this.data;
    }

    public int getDataLength() {
        return this.data.length;
    }

    public long getTimecode() {
        return this.timecode;
    }

    public boolean isTerminator() {
        return false;
    }
}

