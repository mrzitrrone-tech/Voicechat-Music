/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.player;

import dev.valkdz.cdisc.audio.media.AudioDecoder;
import dev.valkdz.cdisc.audio.media.Demuxer;
import dev.valkdz.cdisc.audio.media.Media;
import dev.valkdz.cdisc.audio.media.MediaInput;
import dev.valkdz.cdisc.audio.media.Packet;
import dev.valkdz.cdisc.audio.media.Resampler;
import dev.valkdz.cdisc.audio.player.PreloadingInput;
import dev.valkdz.cdisc.audio.player.TrackExecutor;
import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class Playback {
    private static final int MAX_BAD_PACKETS = 50;
    private static final int MAX_PENDING_SECONDS = 5;
    private final TrackExecutor executor;
    private final long startMs;
    private long positionMs;

    Playback(TrackExecutor executor, long startMs) {
        this.executor = executor;
        this.startMs = startMs;
        this.positionMs = startMs;
    }

    public long startMs() {
        return this.startMs;
    }

    long positionMs() {
        return this.positionMs;
    }

    public boolean stopped() {
        return this.executor.stopped();
    }

    public <T extends Closeable> T register(T resource) {
        this.executor.register(resource);
        return resource;
    }

    public void checkpoint() {
        this.executor.checkpoint();
    }

    public void idle() throws InterruptedException {
        while (true) {
            if (this.executor.stopped()) {
                throw new TrackExecutor.Stopped();
            }
            this.executor.takeSeek();
            Thread.sleep(200L);
        }
    }

    public void decode(MediaInput input, String mimeType) throws Exception {
        this.decode(input, mimeType, 0L);
    }

    public void decode(MediaInput input, String mimeType, long openedAtMs) throws Exception {
        this.register(input);
        MediaInput preloaded = PreloadingInput.wrap(input);
        if (preloaded != input) {
            input = this.register(preloaded);
        }
        try (Demuxer demuxer = Media.open(input, mimeType);){
            this.decode(demuxer, openedAtMs);
        }
    }

    public void decode(Demuxer demuxer) throws Exception {
        this.decode(demuxer, 0L);
    }

    /*
     * Enabled aggressive block sorting
     * Enabled unnecessary exception pruning
     * Enabled aggressive exception aggregation
     * Lifted jumps to return sites
     */
    public void decode(Demuxer demuxer, long openedAtMs) throws Exception {
        this.register(demuxer);
        AudioDecoder decoder = Media.decoder(demuxer.format());
        Pipeline pipeline = new Pipeline(decoder.sampleRate(), decoder.channels());
        long preroll = demuxer.format().seekPrerollMs();
        if (this.startMs > 0L && demuxer.canSeek()) {
            long landed = demuxer.seek(Math.max(0L, this.startMs - preroll));
            pipeline.restart(landed, this.startMs, 0, false);
        } else if (openedAtMs > 0L) {
            pipeline.restart(openedAtMs, this.startMs, 0, true);
        } else {
            pipeline.restart(0L, this.startMs, demuxer.format().skipSamples(), true);
        }
        float[][] buffer = new float[decoder.channels()][decoder.maxSamples()];
        int bad = 0;
        while (true) {
            int n;
            try {
                this.executor.checkpoint();
            }
            catch (TrackExecutor.SeekRequested seek) {
                if (!demuxer.canSeek()) {
                    throw seek;
                }
                long target = this.executor.takeSeek();
                if (target < 0L) continue;
                long landed = demuxer.seek(Math.max(0L, target - preroll));
                decoder.reset();
                pipeline.restart(landed, target, 0, false);
                continue;
            }
            Packet packet = demuxer.next();
            if (packet == null) {
                pipeline.finish();
                return;
            }
            try {
                n = decoder.decode(packet, buffer);
                bad = 0;
            }
            catch (IOException e) {
                if (++bad <= 50) continue;
                throw e;
            }
            try {
                pipeline.write(buffer, n, packet.timeUs());
                continue;
            }
            catch (TrackExecutor.SeekRequested seek) {
                if (!demuxer.canSeek()) throw seek;
                continue;
            }
            break;
        }
    }

    public void writePcm(byte[] frame, long timecode) throws InterruptedException {
        this.executor.offer(frame, timecode);
        this.positionMs = timecode;
    }

    private final class Pipeline {
        private final int rate;
        private final int channels;
        private final Resampler[] resamplers;
        private float[] resampledLeft = new float[0];
        private float[] resampledRight = new float[0];
        private final short[] frame = new short[1920];
        private int frameFill;
        private long outSample;
        private long dropUntil;
        private int skipInput;
        private boolean timeKnown;
        private long fedSamples;
        private long resampledSamples;
        private final List<float[][]> pending = new ArrayList<float[][]>();
        private long pendingSamples;

        Pipeline(int rate, int channels) {
            this.rate = rate;
            this.channels = channels;
            if (rate != 48000) {
                this.resamplers = new Resampler[channels];
                for (int c = 0; c < channels; ++c) {
                    this.resamplers[c] = new Resampler(rate, 48000);
                }
            } else {
                this.resamplers = null;
            }
        }

        void restart(long landedMs, long targetMs, int skip, boolean exact) {
            this.outSample = landedMs * 48L;
            this.dropUntil = targetMs * 48L;
            this.skipInput = skip;
            this.frameFill = 0;
            this.fedSamples = 0L;
            this.resampledSamples = 0L;
            this.pending.clear();
            this.pendingSamples = 0L;
            boolean bl = this.timeKnown = exact || skip > 0;
            if (this.resamplers != null) {
                for (Resampler r : this.resamplers) {
                    r.reset();
                }
            }
        }

        void write(float[][] pcm, int n, long timeUs) throws InterruptedException {
            if (n <= 0) {
                return;
            }
            int from = 0;
            if (this.skipInput > 0) {
                from = Math.min(n, this.skipInput);
                this.skipInput -= from;
                if (from == n) {
                    return;
                }
            }
            int count = n - from;
            if (!this.timeKnown) {
                if (timeUs == Long.MIN_VALUE && this.pendingSamples + (long)count <= (long)(this.rate * 5)) {
                    float[][] copy = new float[this.channels][];
                    for (int c = 0; c < this.channels; ++c) {
                        copy[c] = Arrays.copyOfRange(pcm[c], from, n);
                    }
                    this.pending.add(copy);
                    this.pendingSamples += (long)count;
                    return;
                }
                this.timeKnown = true;
                if (timeUs != Long.MIN_VALUE) {
                    this.outSample = timeUs * 48L / 1000L - this.pendingSamples * 48000L / (long)this.rate;
                }
                for (float[][] block : this.pending) {
                    this.feed(block, 0, block[0].length);
                }
                this.pending.clear();
                this.pendingSamples = 0L;
            }
            this.feed(pcm, from, count);
        }

        private void feed(float[][] pcm, int from, int count) throws InterruptedException {
            if (this.resamplers == null) {
                this.emit(pcm[0], this.channels > 1 ? pcm[1] : pcm[0], from, count);
                return;
            }
            this.fedSamples += (long)count;
            this.resample(pcm, from, count, Long.MAX_VALUE);
        }

        private void resample(float[][] pcm, int from, int count, long limit) throws InterruptedException {
            int capacity = this.resamplers[0].maxOutput(count);
            if (this.resampledLeft.length < capacity) {
                this.resampledLeft = new float[capacity];
                this.resampledRight = new float[capacity];
            }
            int produced = this.resamplers[0].process(pcm[0], from, count, this.resampledLeft, 0);
            if (this.channels > 1) {
                this.resamplers[1].process(pcm[1], from, count, this.resampledRight, 0);
            }
            produced = (int)Math.min((long)produced, limit - this.resampledSamples);
            this.resampledSamples += (long)produced;
            this.emit(this.resampledLeft, this.channels > 1 ? this.resampledRight : this.resampledLeft, 0, produced);
        }

        private void emit(float[] left, float[] right, int from, int count) throws InterruptedException {
            for (int i = 0; i < count; ++i) {
                if (this.outSample < this.dropUntil) {
                    ++this.outSample;
                    continue;
                }
                this.frame[this.frameFill * 2] = this.toShort(left[from + i]);
                this.frame[this.frameFill * 2 + 1] = this.toShort(right[from + i]);
                ++this.outSample;
                if (++this.frameFill != 960) continue;
                this.flushFrame();
            }
        }

        private void flushFrame() throws InterruptedException {
            byte[] data = new byte[3840];
            for (int i = 0; i < 1920; ++i) {
                short s = this.frame[i];
                data[2 * i] = (byte)s;
                data[2 * i + 1] = (byte)(s >> 8);
            }
            long timecode = (this.outSample - 960L) / 48L;
            this.frameFill = 0;
            Playback.this.positionMs = timecode;
            Playback.this.executor.offer(data, timecode);
        }

        void finish() throws InterruptedException {
            if (!this.timeKnown) {
                this.timeKnown = true;
                for (float[][] block : this.pending) {
                    this.feed(block, 0, block[0].length);
                }
                this.pending.clear();
            }
            if (this.resamplers != null && this.fedSamples > 0L) {
                float[][] silence = new float[this.channels][this.resamplers[0].latency() + 2];
                this.resample(silence, 0, silence[0].length, this.fedSamples * 48000L / (long)this.rate);
            }
            if (this.frameFill == 0) {
                return;
            }
            for (int i = this.frameFill * 2; i < this.frame.length; ++i) {
                this.frame[i] = 0;
            }
            this.outSample += (long)(960 - this.frameFill);
            this.frameFill = 960;
            this.flushFrame();
        }

        private short toShort(float v) {
            float s = v * 32768.0f;
            if (s >= 32767.0f) {
                return Short.MAX_VALUE;
            }
            if (s <= -32768.0f) {
                return Short.MIN_VALUE;
            }
            return (short)Math.round(s);
        }
    }
}

