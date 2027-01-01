/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media.codec.opus;

import dev.valkdz.cdisc.audio.media.codec.opus.CeltTables;
import dev.valkdz.cdisc.audio.media.codec.opus.KissFft;

final class CeltMode {
    static final CeltMode MODE = new CeltMode();
    final int fs = 48000;
    final int overlap = 120;
    final int nbEBands = 21;
    final int effEBands = 21;
    final float preemph0 = 0.8500061f;
    final int[] eBands = CeltTables.EBANDS;
    final int maxLM = 3;
    final int nbShortMdcts = 8;
    final int shortMdctSize = 120;
    final int nbAllocVectors = 11;
    final int[] allocVectors = CeltTables.BAND_ALLOCATION;
    final int[] logN = CeltTables.LOG_N;
    final float[] window = new float[120];
    final int mdctN = 1920;
    final int mdctMaxShift = 3;
    final KissFft[] kfft = new KissFft[4];
    final float[] trig;
    final int[] cacheIndex = CeltTables.CACHE_INDEX;
    final int[] cacheBits = CeltTables.CACHE_BITS;
    final int[] cacheCaps = CeltTables.CACHE_CAPS;

    private CeltMode() {
        int i;
        for (i = 0; i < 120; ++i) {
            double s = Math.sin(1.5707963267948966 * ((double)i + 0.5) / 120.0);
            this.window[i] = (float)Math.sin(1.5707963267948966 * s * s);
        }
        this.kfft[0] = new KissFft(480, null);
        for (i = 1; i <= 3; ++i) {
            this.kfft[i] = new KissFft(480 >> i, this.kfft[0]);
        }
        int n = 1920;
        int n2 = n >> 1;
        this.trig = new float[1920 - (n2 >> 3)];
        int at = 0;
        for (int shift = 0; shift <= 3; ++shift) {
            for (int i2 = 0; i2 < n2; ++i2) {
                this.trig[at + i2] = (float)Math.cos(Math.PI * 2 * ((double)i2 + 0.125) / (double)n);
            }
            at += n2;
            n2 >>= 1;
            n >>= 1;
        }
    }

    void mdctBackward(float[] in, int inOff, float[] out, int outOff, int shift, int stride) {
        int n = 1920;
        int t = 0;
        for (int i = 0; i < shift; ++i) {
            t += (n >>= 1);
        }
        int n2 = n >> 1;
        int n4 = n >> 2;
        KissFft fft = this.kfft[shift];
        int xp1 = inOff;
        int xp2 = inOff + stride * (n2 - 1);
        int yp = outOff + 60;
        for (int i = 0; i < n4; ++i) {
            int rev = fft.bitrev[i];
            float x1 = in[xp1];
            float x2 = in[xp2];
            float yr = x2 * this.trig[t + i] + x1 * this.trig[t + n4 + i];
            float yi = x1 * this.trig[t + i] - x2 * this.trig[t + n4 + i];
            out[yp + 2 * rev + 1] = yr;
            out[yp + 2 * rev] = yi;
            xp1 += 2 * stride;
            xp2 -= 2 * stride;
        }
        fft.impl(out, yp);
        int yp0 = outOff + 60;
        int yp1 = outOff + 60 + n2 - 2;
        for (int i = 0; i < n4 + 1 >> 1; ++i) {
            float re = out[yp0 + 1];
            float im = out[yp0];
            float t0 = this.trig[t + i];
            float t1 = this.trig[t + n4 + i];
            float yr = re * t0 + im * t1;
            float yi = re * t1 - im * t0;
            re = out[yp1 + 1];
            im = out[yp1];
            out[yp0] = yr;
            out[yp1 + 1] = yi;
            t0 = this.trig[t + n4 - i - 1];
            t1 = this.trig[t + n2 - i - 1];
            yr = re * t0 + im * t1;
            yi = re * t1 - im * t0;
            out[yp1] = yr;
            out[yp0 + 1] = yi;
            yp0 += 2;
            yp1 -= 2;
        }
        int x = outOff + 120 - 1;
        int y = outOff;
        int wp1 = 0;
        int wp2 = 119;
        for (int i = 0; i < 60; ++i) {
            float x1 = out[x];
            float x2 = out[y];
            out[y++] = this.window[wp2] * x2 - this.window[wp1] * x1;
            out[x--] = this.window[wp1] * x2 + this.window[wp2] * x1;
            ++wp1;
            --wp2;
        }
    }
}

