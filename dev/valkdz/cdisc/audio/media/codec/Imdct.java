/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media.codec;

public final class Imdct {
    private final int n;
    private final int half;
    private final int quarter;
    private final float scale;
    private final float[] preCos;
    private final float[] preSin;
    private final float[] postCos;
    private final float[] postSin;
    private final float[] re;
    private final float[] im;
    private final float[] dct;
    private final float[] fftCos;
    private final float[] fftSin;
    private final int[] bitReverse;

    public Imdct(int n, double scale) {
        if (Integer.bitCount(n) != 1 || n < 16) {
            throw new IllegalArgumentException("IMDCT size " + n);
        }
        this.n = n;
        this.half = n / 2;
        this.quarter = n / 4;
        this.scale = (float)scale;
        this.preCos = new float[this.quarter];
        this.preSin = new float[this.quarter];
        this.postCos = new float[this.quarter];
        this.postSin = new float[this.quarter];
        for (int p = 0; p < this.quarter; ++p) {
            double a = -Math.PI * (double)p / (double)this.half;
            this.preCos[p] = (float)Math.cos(a);
            this.preSin[p] = (float)Math.sin(a);
            double b = -Math.PI * ((double)p + 0.25) / (double)this.half;
            this.postCos[p] = (float)Math.cos(b);
            this.postSin[p] = (float)Math.sin(b);
        }
        this.re = new float[this.quarter];
        this.im = new float[this.quarter];
        this.dct = new float[this.half];
        this.fftCos = new float[this.quarter / 2];
        this.fftSin = new float[this.quarter / 2];
        for (int i = 0; i < this.quarter / 2; ++i) {
            this.fftCos[i] = (float)Math.cos(Math.PI * -2 * (double)i / (double)this.quarter);
            this.fftSin[i] = (float)Math.sin(Math.PI * -2 * (double)i / (double)this.quarter);
        }
        this.bitReverse = new int[this.quarter];
        int bits = Integer.numberOfTrailingZeros(this.quarter);
        for (int i = 0; i < this.quarter; ++i) {
            this.bitReverse[i] = Integer.reverse(i) >>> 32 - bits;
        }
    }

    public int size() {
        return this.n;
    }

    public void transform(float[] in, int inOffset, float[] out, int outOffset) {
        int i;
        float b;
        float a;
        for (int p = 0; p < this.quarter; ++p) {
            a = in[inOffset + 2 * p];
            b = in[inOffset + this.half - 1 - 2 * p];
            int r = this.bitReverse[p];
            this.re[r] = a * this.preCos[p] - b * this.preSin[p];
            this.im[r] = a * this.preSin[p] + b * this.preCos[p];
        }
        this.fft();
        for (int j = 0; j < this.quarter; ++j) {
            a = this.re[j] * this.postCos[j] - this.im[j] * this.postSin[j];
            b = this.re[j] * this.postSin[j] + this.im[j] * this.postCos[j];
            this.dct[2 * j] = a * this.scale;
            this.dct[this.half - 1 - 2 * j] = -b * this.scale;
        }
        int m2 = this.half / 2;
        for (i = 0; i < m2; ++i) {
            out[outOffset + i] = this.dct[i + m2];
        }
        for (i = m2; i < 3 * m2; ++i) {
            out[outOffset + i] = -this.dct[3 * m2 - 1 - i];
        }
        for (i = 3 * m2; i < this.n; ++i) {
            out[outOffset + i] = -this.dct[i - 3 * m2];
        }
    }

    private void fft() {
        for (int size = 2; size <= this.quarter; size <<= 1) {
            int step = this.quarter / size;
            int halfSize = size >> 1;
            for (int start = 0; start < this.quarter; start += size) {
                for (int k = 0; k < halfSize; ++k) {
                    float wr = this.fftCos[k * step];
                    float wi = this.fftSin[k * step];
                    int a = start + k;
                    int b = a + halfSize;
                    float tr = this.re[b] * wr - this.im[b] * wi;
                    float ti = this.re[b] * wi + this.im[b] * wr;
                    this.re[b] = this.re[a] - tr;
                    this.im[b] = this.im[a] - ti;
                    int n = a;
                    this.re[n] = this.re[n] + tr;
                    int n2 = a;
                    this.im[n2] = this.im[n2] + ti;
                }
            }
        }
    }
}

