/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.feature.karaoke;

final class Fft {
    private Fft() {
    }

    static int size(int atLeast) {
        int n;
        for (n = 1; n < atLeast; n <<= 1) {
        }
        return n;
    }

    static void transform(double[] re, double[] im, boolean inverse) {
        int i;
        int n = re.length;
        int j = 0;
        for (i = 1; i < n; ++i) {
            int bit = n >> 1;
            while ((j & bit) != 0) {
                j ^= bit;
                bit >>= 1;
            }
            if (i >= (j ^= bit)) continue;
            double t = re[i];
            re[i] = re[j];
            re[j] = t;
            t = im[i];
            im[i] = im[j];
            im[j] = t;
        }
        for (int length = 2; length <= n; length <<= 1) {
            double angle = Math.PI * 2 / (double)length * (double)(inverse ? 1 : -1);
            double stepRe = Math.cos(angle);
            double stepIm = Math.sin(angle);
            int half = length >> 1;
            for (int start = 0; start < n; start += length) {
                double wRe = 1.0;
                double wIm = 0.0;
                for (int k = 0; k < half; ++k) {
                    int a = start + k;
                    int b = a + half;
                    double bRe = re[b] * wRe - im[b] * wIm;
                    double bIm = re[b] * wIm + im[b] * wRe;
                    re[b] = re[a] - bRe;
                    im[b] = im[a] - bIm;
                    int n2 = a;
                    re[n2] = re[n2] + bRe;
                    int n3 = a;
                    im[n3] = im[n3] + bIm;
                    double next = wRe * stepRe - wIm * stepIm;
                    wIm = wRe * stepIm + wIm * stepRe;
                    wRe = next;
                }
            }
        }
        if (inverse) {
            i = 0;
            while (i < n) {
                int n4 = i;
                re[n4] = re[n4] / (double)n;
                int n5 = i++;
                im[n5] = im[n5] / (double)n;
            }
        }
    }

    static double[] correlate(Spectrum a, float[] b, int maxLag) {
        int n = a.re().length;
        double[] re = new double[n];
        double[] im = new double[n];
        for (int i = 0; i < b.length && i < n; ++i) {
            re[i] = b[i];
        }
        Fft.transform(re, im, false);
        for (int k = 0; k < n; ++k) {
            double r = a.re()[k] * re[k] + a.im()[k] * im[k];
            double i = a.im()[k] * re[k] - a.re()[k] * im[k];
            re[k] = r;
            im[k] = i;
        }
        Fft.transform(re, im, true);
        double[] out = new double[2 * maxLag + 1];
        for (int lag = -maxLag; lag <= maxLag; ++lag) {
            out[lag + maxLag] = re[Math.floorMod(lag, n)];
        }
        return out;
    }

    record Spectrum(double[] re, double[] im) {
        static Spectrum of(float[] a, int n) {
            double[] re = new double[n];
            double[] im = new double[n];
            for (int i = 0; i < a.length && i < n; ++i) {
                re[i] = a[i];
            }
            Fft.transform(re, im, false);
            return new Spectrum(re, im);
        }
    }
}

