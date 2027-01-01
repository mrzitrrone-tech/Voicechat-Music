/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media;

import java.util.Arrays;

public final class Resampler {
    private static final int HALF_TAPS = 16;
    private static final int MAX_PHASES = 4096;
    private static final double KAISER_BETA = 9.0;
    private final int up;
    private final int down;
    private final int half;
    private final float[][] phases;
    private float[] buffer = new float[8192];
    private int filled;
    private long consumed;
    private long outIndex;

    public Resampler(int inRate, int outRate) {
        int g = Resampler.gcd(inRate, outRate);
        int l = outRate / g;
        int m = inRate / g;
        if (l > 4096) {
            m = (int)Math.round((double)m * 4096.0 / (double)l);
            l = 4096;
        }
        this.up = l;
        this.down = m;
        double cutoff = Math.min(1.0, (double)l / (double)m) * 0.97;
        this.half = (int)Math.ceil(16.0 / Math.min(1.0, (double)l / (double)m));
        int taps = 2 * this.half;
        this.phases = new float[l][taps];
        double i0Beta = Resampler.bessel(9.0);
        for (int p = 0; p < l; ++p) {
            int j;
            double frac = (double)p / (double)l;
            double sum = 0.0;
            for (j = 0; j < taps; ++j) {
                double x = (double)(j - this.half + 1) - frac;
                double sinc = x == 0.0 ? 1.0 : Math.sin(Math.PI * cutoff * x) / (Math.PI * cutoff * x);
                double w = x / (double)this.half;
                double window = Math.abs(w) >= 1.0 ? 0.0 : Resampler.bessel(9.0 * Math.sqrt(1.0 - w * w)) / i0Beta;
                double v = sinc * window * cutoff;
                this.phases[p][j] = (float)v;
                sum += v;
            }
            j = 0;
            while (j < taps) {
                float[] fArray = this.phases[p];
                int n = j++;
                fArray[n] = fArray[n] / (float)sum;
            }
        }
        this.reset();
    }

    public void reset() {
        this.filled = this.half - 1;
        Arrays.fill(this.buffer, 0, this.filled, 0.0f);
        this.consumed = 0L;
        this.outIndex = 0L;
    }

    private static int gcd(int a, int b) {
        while (b != 0) {
            int t = a % b;
            a = b;
            b = t;
        }
        return a;
    }

    private static double bessel(double x) {
        double sum = 1.0;
        double term = 1.0;
        for (int k = 1; k < 60 && !((term *= x / (double)(2 * k) * (x / (double)(2 * k))) < (sum += term) * 1.0E-14); ++k) {
        }
        return sum;
    }

    public int latency() {
        return this.half;
    }

    public int maxOutput(int inputSamples) {
        return (int)((long)(inputSamples + 2) * (long)this.up / (long)this.down) + 2;
    }

    public int process(float[] in, int offset, int n, float[] out, int outOffset) {
        if (this.filled + n > this.buffer.length) {
            float[] bigger = new float[Math.max(this.buffer.length * 2, this.filled + n)];
            System.arraycopy(this.buffer, 0, bigger, 0, this.filled);
            this.buffer = bigger;
        }
        System.arraycopy(in, offset, this.buffer, this.filled, n);
        this.filled += n;
        int written = 0;
        int taps = 2 * this.half;
        while (true) {
            long t = this.outIndex * (long)this.down;
            long center = t / (long)this.up;
            int phase = (int)(t % (long)this.up);
            long first = center - (long)this.half + 1L + (long)(this.half - 1);
            int start = (int)(first - this.consumed);
            if (start + taps > this.filled) break;
            float[] h = this.phases[phase];
            float acc = 0.0f;
            for (int j = 0; j < taps; ++j) {
                acc += this.buffer[start + j] * h[j];
            }
            out[outOffset + written++] = acc;
            ++this.outIndex;
        }
        long keepFrom = this.outIndex * (long)this.down / (long)this.up;
        int drop = (int)Math.max(0L, keepFrom - this.consumed);
        if (drop > 0) {
            System.arraycopy(this.buffer, drop, this.buffer, 0, this.filled - drop);
            this.filled -= drop;
            this.consumed += (long)drop;
        }
        return written;
    }
}

