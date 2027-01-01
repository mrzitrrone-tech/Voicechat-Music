/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media.codec.opus;

import dev.valkdz.cdisc.audio.media.codec.opus.CeltMode;
import dev.valkdz.cdisc.audio.media.codec.opus.RangeDecoder;
import dev.valkdz.cdisc.audio.media.codec.opus.Rate;
import java.util.Objects;

final class Bands {
    private static final int BITRES = 3;
    static final int SPREAD_NONE = 0;
    static final int SPREAD_LIGHT = 1;
    static final int SPREAD_NORMAL = 2;
    static final int SPREAD_AGGRESSIVE = 3;
    private static final float EPSILON = 1.0E-15f;
    private static final int[] SPREAD_FACTOR = new int[]{15, 10, 5};
    private static final int[] ORDERY_TABLE = new int[]{1, 0, 3, 0, 2, 1, 7, 0, 4, 3, 6, 1, 5, 2, 15, 0, 8, 7, 12, 3, 11, 4, 14, 1, 9, 6, 13, 2, 10, 5};
    private static final int[] BIT_INTERLEAVE = new int[]{0, 1, 1, 1, 2, 3, 3, 3, 2, 3, 3, 3, 2, 3, 3, 3};
    private static final int[] BIT_DEINTERLEAVE = new int[]{0, 3, 12, 15, 48, 51, 60, 63, 192, 195, 204, 207, 240, 243, 252, 255};
    private static final int[] EXP2_TABLE8 = new int[]{16384, 17866, 19483, 21247, 23170, 25267, 27554, 30048};
    private final CeltMode m = CeltMode.MODE;
    private int band;
    private int intensity;
    private int spread;
    private int tfChange;
    private RangeDecoder ec;
    private int remainingBits;
    private int seed;
    private boolean disableInv;
    private boolean avoidSplitNoise;
    private int sInv;
    private int sImid;
    private int sIside;
    private int sDelta;
    private int sItheta;
    private int sQalloc;

    Bands() {
    }

    static int lcgRand(int seed) {
        return 1664525 * seed + 1013904223;
    }

    private static int fracMul16(int a, int b) {
        return 16384 + (short)a * (short)b >> 15;
    }

    static int bitexactCos(int x) {
        int tmp;
        int x2 = tmp = 4096 + x * x >> 13;
        x2 = Short.MAX_VALUE - x2 + Bands.fracMul16(x2, -7651 + Bands.fracMul16(x2, 8277 + Bands.fracMul16(-626, x2)));
        return 1 + x2;
    }

    static int bitexactLog2tan(int isin, int icos) {
        int lc = RangeDecoder.ilog(icos);
        int ls = RangeDecoder.ilog(isin);
        return (ls - lc) * 2048 + Bands.fracMul16(isin <<= 15 - ls, Bands.fracMul16(isin, -2597) + 7932) - Bands.fracMul16(icos <<= 15 - lc, Bands.fracMul16(icos, -2597) + 7932);
    }

    int quantAllBands(int start, int end, float[] x, int yOffset, int[] collapseMasks, int[] pulses, int shortBlocks, int spread, int dualStereo, int intensity, int[] tfRes, int totalBits, int balance, RangeDecoder ec, int lm, int codedBands, int seed, boolean disableInv) {
        int[] eBands = this.m.eBands;
        int mm = 1 << lm;
        int bb = shortBlocks != 0 ? mm : 1;
        int normOffset = mm * eBands[start];
        int c = yOffset >= 0 ? 2 : 1;
        Objects.requireNonNull(this.m);
        float[] norm = new float[c * (mm * eBands[21 - 1] - normOffset)];
        Objects.requireNonNull(this.m);
        int norm2 = mm * eBands[21 - 1] - normOffset;
        float[] scratch = x;
        Objects.requireNonNull(this.m);
        int scratchOff = mm * eBands[21 - 1];
        int lowbandOffset = 0;
        boolean updateLowband = true;
        this.ec = ec;
        this.intensity = intensity;
        this.seed = seed;
        this.spread = spread;
        this.disableInv = disableInv;
        this.avoidSplitNoise = bb > 1;
        for (int i = start; i < end; ++i) {
            int ycm;
            int xcm;
            int b;
            this.band = i;
            boolean last = i == end - 1;
            float[] xa = x;
            int xo = mm * eBands[i];
            float[] ya = (float[])(yOffset >= 0 ? x : null);
            int yo = yOffset >= 0 ? yOffset + mm * eBands[i] : 0;
            int n = mm * eBands[i + 1] - mm * eBands[i];
            int tell = ec.tellFrac();
            if (i != start) {
                balance -= tell;
            }
            this.remainingBits = totalBits - tell - 1;
            if (i <= codedBands - 1) {
                int currBalance = Bands.sdiv(balance, Math.min(3, codedBands - i));
                b = Math.max(0, Math.min(16383, Math.min(this.remainingBits + 1, pulses[i] + currBalance)));
            } else {
                b = 0;
            }
            if (!(mm * eBands[i] - n < mm * eBands[start] && i != start + 1 || !updateLowband && lowbandOffset != 0)) {
                lowbandOffset = i;
            }
            if (i == start + 1) {
                this.specialHybridFolding(norm, norm2, start, mm, dualStereo);
            }
            this.tfChange = tfRes[i];
            float[] scr = scratch;
            int scrOff = scratchOff;
            Objects.requireNonNull(this.m);
            if (i >= 21) {
                xa = norm;
                xo = 0;
                if (ya != null) {
                    ya = norm;
                    yo = 0;
                }
                scr = null;
            }
            if (last) {
                scr = null;
            }
            int effectiveLowband = -1;
            if (lowbandOffset != 0 && (spread != 3 || bb > 1 || this.tfChange < 0)) {
                effectiveLowband = Math.max(0, mm * eBands[lowbandOffset] - normOffset - n);
                int foldStart = lowbandOffset;
                while (mm * eBands[--foldStart] > effectiveLowband + normOffset) {
                }
                int foldEnd = lowbandOffset - 1;
                while (++foldEnd < i && mm * eBands[foldEnd] < effectiveLowband + normOffset + n) {
                }
                xcm = 0;
                ycm = 0;
                int foldI = foldStart;
                do {
                    xcm |= collapseMasks[foldI * c];
                    ycm |= collapseMasks[foldI * c + c - 1];
                } while (++foldI < foldEnd);
            } else {
                xcm = ycm = (1 << bb) - 1;
            }
            if (dualStereo != 0 && i == intensity) {
                dualStereo = 0;
                for (int j = 0; j < mm * eBands[i] - normOffset; ++j) {
                    norm[j] = 0.5f * (norm[j] + norm[norm2 + j]);
                }
            }
            float[] lowOut = last ? null : norm;
            int lowOutOff = mm * eBands[i] - normOffset;
            if (dualStereo != 0) {
                xcm = this.quantBand(xa, xo, n, b / 2, bb, (float[])(effectiveLowband != -1 ? norm : null), effectiveLowband, lm, lowOut, lowOutOff, 1.0f, scr, scrOff, xcm);
                ycm = this.quantBand(ya, yo, n, b / 2, bb, (float[])(effectiveLowband != -1 ? norm : null), norm2 + effectiveLowband, lm, last ? null : norm, norm2 + lowOutOff, 1.0f, scr, scrOff, ycm);
            } else {
                xcm = ya != null ? this.quantBandStereo(xa, xo, ya, yo, n, b, bb, (float[])(effectiveLowband != -1 ? norm : null), effectiveLowband, lm, lowOut, lowOutOff, scr, scrOff, xcm | ycm) : this.quantBand(xa, xo, n, b, bb, (float[])(effectiveLowband != -1 ? norm : null), effectiveLowband, lm, lowOut, lowOutOff, 1.0f, scr, scrOff, xcm | ycm);
                ycm = xcm;
            }
            collapseMasks[i * c] = xcm & 0xFF;
            collapseMasks[i * c + c - 1] = ycm & 0xFF;
            balance += pulses[i] + tell;
            updateLowband = b > n << 3;
            this.avoidSplitNoise = false;
        }
        return this.seed;
    }

    private static int sdiv(int n, int d) {
        return n < 0 ? -Integer.divideUnsigned(-n, d) : Integer.divideUnsigned(n, d);
    }

    private void specialHybridFolding(float[] norm, int norm2, int start, int mm, int dualStereo) {
        int[] eBands = this.m.eBands;
        int n2 = mm * (eBands[start + 2] - eBands[start + 1]);
        int n1 = mm * (eBands[start + 1] - eBands[start]);
        if (n2 - n1 > 0) {
            System.arraycopy(norm, 2 * n1 - n2, norm, n1, n2 - n1);
        }
        if (dualStereo != 0 && n2 - n1 > 0) {
            System.arraycopy(norm, norm2 + 2 * n1 - n2, norm, norm2 + n1, n2 - n1);
        }
    }

    private static int computeQn(int n, int b, int offset, int pulseCap, boolean stereo) {
        int qn;
        int n2 = 2 * n - 1;
        if (stereo && n == 2) {
            --n2;
        }
        int qb = Bands.sdiv(b + n2 * offset, n2);
        qb = Math.min(b - pulseCap - 32, qb);
        if ((qb = Math.min(64, qb)) < 4) {
            qn = 1;
        } else {
            qn = EXP2_TABLE8[qb & 7] >> 14 - (qb >> 3);
            qn = qn + 1 >> 1 << 1;
        }
        return qn;
    }

    private int computeTheta(int n, int[] b, int bb, int b0, int lm, boolean stereo, int fill) {
        int delta;
        int iside;
        int imid;
        int pulseCap = this.m.logN[this.band] + lm * 8;
        int offset = (pulseCap >> 1) - (stereo && n == 2 ? 16 : 4);
        int qn = Bands.computeQn(n, b[0], offset, pulseCap, stereo);
        if (stereo && this.band >= this.intensity) {
            qn = 1;
        }
        int tell = this.ec.tellFrac();
        int itheta = 0;
        int inv = 0;
        if (qn != 1) {
            if (stereo && n > 2) {
                int p0 = 3;
                int x0 = qn / 2;
                int ft = p0 * (x0 + 1) + x0;
                int fs = this.ec.decode(ft);
                int x = fs < (x0 + 1) * p0 ? fs / p0 : x0 + 1 + (fs - (x0 + 1) * p0);
                this.ec.update(x <= x0 ? p0 * x : x - 1 - x0 + (x0 + 1) * p0, x <= x0 ? p0 * (x + 1) : x - x0 + (x0 + 1) * p0, ft);
                itheta = x;
            } else if (b0 > 1 || stereo) {
                itheta = (int)this.ec.uint(qn + 1);
            } else {
                int fl;
                int fs;
                int ft = ((qn >> 1) + 1) * ((qn >> 1) + 1);
                int fm = this.ec.decode(ft);
                if (fm < (qn >> 1) * ((qn >> 1) + 1) >> 1) {
                    itheta = Bands.isqrt32(8L * (long)fm + 1L) - 1 >> 1;
                    fs = itheta + 1;
                    fl = itheta * (itheta + 1) >> 1;
                } else {
                    itheta = 2 * (qn + 1) - Bands.isqrt32(8L * (long)(ft - fm - 1) + 1L) >> 1;
                    fs = qn + 1 - itheta;
                    fl = ft - ((qn + 1 - itheta) * (qn + 2 - itheta) >> 1);
                }
                this.ec.update(fl, fl + fs, ft);
            }
            itheta = Integer.divideUnsigned(itheta * 16384, qn);
        } else if (stereo) {
            inv = b[0] > 16 && this.remainingBits > 16 ? (this.ec.bitLogp(2) ? 1 : 0) : 0;
            if (this.disableInv) {
                inv = 0;
            }
            itheta = 0;
        }
        int qalloc = this.ec.tellFrac() - tell;
        b[0] = b[0] - qalloc;
        if (itheta == 0) {
            imid = Short.MAX_VALUE;
            iside = 0;
            fill &= (1 << bb) - 1;
            delta = -16384;
        } else if (itheta == 16384) {
            imid = 0;
            iside = Short.MAX_VALUE;
            fill &= (1 << bb) - 1 << bb;
            delta = 16384;
        } else {
            imid = Bands.bitexactCos(itheta);
            iside = Bands.bitexactCos(16384 - itheta);
            delta = Bands.fracMul16(n - 1 << 7, Bands.bitexactLog2tan(iside, imid));
        }
        this.sInv = inv;
        this.sImid = imid;
        this.sIside = iside;
        this.sDelta = delta;
        this.sItheta = itheta;
        this.sQalloc = qalloc;
        return fill;
    }

    static int isqrt32(long val) {
        int g = 0;
        int bshift = RangeDecoder.ilog(val) - 1 >> 1;
        long b = 1L << bshift;
        do {
            long t;
            if ((t = ((long)g << 1) + b << bshift) <= val) {
                g += (int)b;
                val -= t;
            }
            b >>= 1;
        } while (--bshift >= 0);
        return g;
    }

    private int quantBandN1(float[] x, int xo, float[] y, int yo, float[] lowOut, int loo) {
        boolean stereo = y != null;
        float[] a = x;
        int ao = xo;
        for (int c = 0; c < (stereo ? 2 : 1); ++c) {
            int sign = 0;
            if (this.remainingBits >= 8) {
                sign = this.ec.bits(1);
                this.remainingBits -= 8;
            }
            a[ao] = sign != 0 ? -1.0f : 1.0f;
            a = y;
            ao = yo;
        }
        if (lowOut != null) {
            lowOut[loo] = x[xo];
        }
        return 1;
    }

    private int quantPartition(float[] x, int xo, int n, int b, int bb, float[] low, int lo, int lm, float gain, int fill) {
        int b0 = bb;
        int cm = 0;
        int[] nArray = this.m.cacheIndex;
        Objects.requireNonNull(this.m);
        int cache = nArray[(lm + 1) * 21 + this.band];
        if (lm != -1 && b > this.m.cacheBits[cache + this.m.cacheBits[cache]] + 12 && n > 2) {
            int yo = xo + (n >>= 1);
            --lm;
            if (bb == 1) {
                fill = fill & 1 | fill << 1;
            }
            bb = bb + 1 >> 1;
            int[] bRef = new int[]{b};
            fill = this.computeTheta(n, bRef, bb, b0, lm, false, fill);
            b = bRef[0];
            int imid = this.sImid;
            int iside = this.sIside;
            int delta = this.sDelta;
            int itheta = this.sItheta;
            int qalloc = this.sQalloc;
            float mid = 3.0517578E-5f * (float)imid;
            float side = 3.0517578E-5f * (float)iside;
            if (b0 > 1 && (itheta & 0x3FFF) != 0) {
                delta = itheta > 8192 ? (delta -= delta >> 4 - lm) : Math.min(0, delta + (n << 3 >> 5 - lm));
            }
            int mbits = Math.max(0, Math.min(b, (b - delta) / 2));
            int sbits = b - mbits;
            this.remainingBits -= qalloc;
            float[] low2 = low;
            int lo2 = low != null ? lo + n : 0;
            int rebalance = this.remainingBits;
            if (mbits >= sbits) {
                cm = this.quantPartition(x, xo, n, mbits, bb, low, lo, lm, gain * mid, fill);
                if ((rebalance = mbits - (rebalance - this.remainingBits)) > 24 && itheta != 0) {
                    sbits += rebalance - 24;
                }
                cm |= this.quantPartition(x, yo, n, sbits, bb, low2, lo2, lm, gain * side, fill >> bb) << (b0 >> 1);
            } else {
                cm = this.quantPartition(x, yo, n, sbits, bb, low2, lo2, lm, gain * side, fill >> bb) << (b0 >> 1);
                if ((rebalance = sbits - (rebalance - this.remainingBits)) > 24 && itheta != 16384) {
                    mbits += rebalance - 24;
                }
                cm |= this.quantPartition(x, xo, n, mbits, bb, low, lo, lm, gain * mid, fill);
            }
        } else {
            int q = Rate.bits2pulses(this.m, this.band, lm, b);
            int currBits = Rate.pulses2bits(this.m, this.band, lm, q);
            this.remainingBits -= currBits;
            while (this.remainingBits < 0 && q > 0) {
                this.remainingBits += currBits;
                currBits = Rate.pulses2bits(this.m, this.band, lm, --q);
                this.remainingBits -= currBits;
            }
            if (q != 0) {
                int k = Rate.getPulses(q);
                cm = this.algUnquant(x, xo, n, k, this.spread, bb, gain);
            } else {
                int cmMask = (int)((1L << bb) - 1L);
                if ((fill &= cmMask) == 0) {
                    for (int j = 0; j < n; ++j) {
                        x[xo + j] = 0.0f;
                    }
                } else {
                    if (low == null) {
                        for (int j = 0; j < n; ++j) {
                            this.seed = Bands.lcgRand(this.seed);
                            x[xo + j] = this.seed >> 20;
                        }
                        cm = cmMask;
                    } else {
                        for (int j = 0; j < n; ++j) {
                            this.seed = Bands.lcgRand(this.seed);
                            float tmp = 0.00390625f;
                            tmp = (this.seed & 0x8000) != 0 ? tmp : -tmp;
                            x[xo + j] = low[lo + j] + tmp;
                        }
                        cm = fill;
                    }
                    Bands.renormaliseVector(x, xo, n, gain);
                }
            }
        }
        return cm;
    }

    private int quantBand(float[] x, int xo, int n, int b, int bb, float[] low, int lo, int lm, float[] lowOut, int loo, float gain, float[] scratch, int so, int fill) {
        int k;
        int n0 = n;
        int nb = n;
        int b0 = bb;
        int timeDivide = 0;
        int recombine = 0;
        boolean longBlocks = b0 == 1;
        int tf = this.tfChange;
        nb = Integer.divideUnsigned(nb, bb);
        if (n == 1) {
            return this.quantBandN1(x, xo, null, 0, lowOut, loo);
        }
        if (tf > 0) {
            recombine = tf;
        }
        if (scratch != null && low != null && (recombine != 0 || (nb & 1) == 0 && tf < 0 || b0 > 1)) {
            System.arraycopy(low, lo, scratch, so, n);
            low = scratch;
            lo = so;
        }
        for (int k2 = 0; k2 < recombine; ++k2) {
            if (low != null) {
                Bands.haar1(low, lo, n >> k2, 1 << k2);
            }
            fill = BIT_INTERLEAVE[fill & 0xF] | BIT_INTERLEAVE[fill >> 4] << 2;
        }
        bb >>= recombine;
        nb <<= recombine;
        while ((nb & 1) == 0 && tf < 0) {
            if (low != null) {
                Bands.haar1(low, lo, nb, bb);
            }
            fill |= fill << bb;
            bb <<= 1;
            nb >>= 1;
            ++timeDivide;
            ++tf;
        }
        b0 = bb;
        int nb0 = nb;
        if (b0 > 1 && low != null) {
            Bands.deinterleaveHadamard(low, lo, nb >> recombine, b0 << recombine, longBlocks);
        }
        int cm = this.quantPartition(x, xo, n, b, bb, low, lo, lm, gain, fill);
        if (b0 > 1) {
            Bands.interleaveHadamard(x, xo, nb >> recombine, b0 << recombine, longBlocks);
        }
        nb = nb0;
        bb = b0;
        for (k = 0; k < timeDivide; ++k) {
            cm |= cm >>> (bb >>= 1);
            Bands.haar1(x, xo, nb <<= 1, bb);
        }
        for (k = 0; k < recombine; ++k) {
            cm = BIT_DEINTERLEAVE[cm];
            Bands.haar1(x, xo, n0 >> k, 1 << k);
        }
        bb <<= recombine;
        if (lowOut != null) {
            float nScale = (float)Math.sqrt(n0);
            for (int j = 0; j < n0; ++j) {
                lowOut[loo + j] = nScale * x[xo + j];
            }
        }
        return cm &= (1 << bb) - 1;
    }

    private int quantBandStereo(float[] x, int xo, float[] y, int yo, int n, int b, int bb, float[] low, int lo, int lm, float[] lowOut, int loo, float[] scratch, int so, int fill) {
        int cm;
        if (n == 1) {
            return this.quantBandN1(x, xo, y, yo, lowOut, loo);
        }
        int origFill = fill;
        int[] bRef = new int[]{b};
        fill = this.computeTheta(n, bRef, bb, bb, lm, true, fill);
        b = bRef[0];
        int inv = this.sInv;
        int imid = this.sImid;
        int iside = this.sIside;
        int delta = this.sDelta;
        int itheta = this.sItheta;
        int qalloc = this.sQalloc;
        float mid = 3.0517578E-5f * (float)imid;
        float side = 3.0517578E-5f * (float)iside;
        if (n == 2) {
            mbits = b;
            sbits = 0;
            if (itheta != 0 && itheta != 16384) {
                sbits = 8;
            }
            mbits -= sbits;
            boolean c = itheta > 8192;
            this.remainingBits -= qalloc + sbits;
            float[] x2 = c ? y : x;
            int x2o = c ? yo : xo;
            float[] y2 = c ? x : y;
            int y2o = c ? xo : yo;
            int sign = 0;
            if (sbits != 0) {
                sign = this.ec.bits(1);
            }
            sign = 1 - 2 * sign;
            cm = this.quantBand(x2, x2o, n, mbits, bb, low, lo, lm, lowOut, loo, 1.0f, scratch, so, origFill);
            y2[y2o] = (float)(-sign) * x2[x2o + 1];
            y2[y2o + 1] = (float)sign * x2[x2o];
            x[xo] = mid * x[xo];
            x[xo + 1] = mid * x[xo + 1];
            y[yo] = side * y[yo];
            y[yo + 1] = side * y[yo + 1];
            float tmp = x[xo];
            x[xo] = tmp - y[yo];
            y[yo] = tmp + y[yo];
            tmp = x[xo + 1];
            x[xo + 1] = tmp - y[yo + 1];
            y[yo + 1] = tmp + y[yo + 1];
        } else {
            mbits = Math.max(0, Math.min(b, (b - delta) / 2));
            sbits = b - mbits;
            this.remainingBits -= qalloc;
            int rebalance = this.remainingBits;
            if (mbits >= sbits) {
                cm = this.quantBand(x, xo, n, mbits, bb, low, lo, lm, lowOut, loo, 1.0f, scratch, so, fill);
                if ((rebalance = mbits - (rebalance - this.remainingBits)) > 24 && itheta != 0) {
                    sbits += rebalance - 24;
                }
                cm |= this.quantBand(y, yo, n, sbits, bb, null, 0, lm, null, 0, side, null, 0, fill >> bb);
            } else {
                cm = this.quantBand(y, yo, n, sbits, bb, null, 0, lm, null, 0, side, null, 0, fill >> bb);
                if ((rebalance = sbits - (rebalance - this.remainingBits)) > 24 && itheta != 16384) {
                    mbits += rebalance - 24;
                }
                cm |= this.quantBand(x, xo, n, mbits, bb, low, lo, lm, lowOut, loo, 1.0f, scratch, so, fill);
            }
        }
        if (n != 2) {
            Bands.stereoMerge(x, xo, y, yo, mid, n);
        }
        if (inv != 0) {
            for (int j = 0; j < n; ++j) {
                y[yo + j] = -y[yo + j];
            }
        }
        return cm;
    }

    private static void stereoMerge(float[] x, int xo, float[] y, int yo, float mid, int n) {
        float xp = 0.0f;
        float side = 0.0f;
        for (int i = 0; i < n; ++i) {
            xp += y[yo + i] * x[xo + i];
            side += y[yo + i] * y[yo + i];
        }
        xp = mid * xp;
        float mid2 = mid;
        float el = mid2 * mid2 + side - 2.0f * xp;
        float er = mid2 * mid2 + side + 2.0f * xp;
        if (er < 6.0E-4f || el < 6.0E-4f) {
            System.arraycopy(x, xo, y, yo, n);
            return;
        }
        float lgain = (float)(1.0 / Math.sqrt(el));
        float rgain = (float)(1.0 / Math.sqrt(er));
        for (int j = 0; j < n; ++j) {
            float l = mid * x[xo + j];
            float r = y[yo + j];
            x[xo + j] = lgain * (l - r);
            y[yo + j] = rgain * (l + r);
        }
    }

    static void haar1(float[] x, int xo, int n0, int stride) {
        n0 >>= 1;
        for (int i = 0; i < stride; ++i) {
            for (int j = 0; j < n0; ++j) {
                float tmp1 = 0.70710677f * x[xo + stride * 2 * j + i];
                float tmp2 = 0.70710677f * x[xo + stride * (2 * j + 1) + i];
                x[xo + stride * 2 * j + i] = tmp1 + tmp2;
                x[xo + stride * (2 * j + 1) + i] = tmp1 - tmp2;
            }
        }
    }

    private static void deinterleaveHadamard(float[] x, int xo, int n0, int stride, boolean hadamard) {
        int n = n0 * stride;
        float[] tmp = new float[n];
        if (hadamard) {
            int ordery = stride - 2;
            for (int i = 0; i < stride; ++i) {
                for (int j = 0; j < n0; ++j) {
                    tmp[Bands.ORDERY_TABLE[ordery + i] * n0 + j] = x[xo + j * stride + i];
                }
            }
        } else {
            for (int i = 0; i < stride; ++i) {
                for (int j = 0; j < n0; ++j) {
                    tmp[i * n0 + j] = x[xo + j * stride + i];
                }
            }
        }
        System.arraycopy(tmp, 0, x, xo, n);
    }

    private static void interleaveHadamard(float[] x, int xo, int n0, int stride, boolean hadamard) {
        int n = n0 * stride;
        float[] tmp = new float[n];
        if (hadamard) {
            int ordery = stride - 2;
            for (int i = 0; i < stride; ++i) {
                for (int j = 0; j < n0; ++j) {
                    tmp[j * stride + i] = x[xo + ORDERY_TABLE[ordery + i] * n0 + j];
                }
            }
        } else {
            for (int i = 0; i < stride; ++i) {
                for (int j = 0; j < n0; ++j) {
                    tmp[j * stride + i] = x[xo + i * n0 + j];
                }
            }
        }
        System.arraycopy(tmp, 0, x, xo, n);
    }

    static void renormaliseVector(float[] x, int xo, int n, float gain) {
        float e = 1.0E-15f;
        for (int i = 0; i < n; ++i) {
            e += x[xo + i] * x[xo + i];
        }
        float g = (float)(1.0 / Math.sqrt(e)) * gain;
        for (int i = 0; i < n; ++i) {
            x[xo + i] = g * x[xo + i];
        }
    }

    private int algUnquant(float[] x, int xo, int n, int k, int spread, int bb, float gain) {
        int[] iy = new int[n];
        float ryy = this.decodePulses(iy, n, k);
        float g = (float)(1.0 / Math.sqrt(ryy)) * gain;
        for (int i = 0; i < n; ++i) {
            x[xo + i] = g * (float)iy[i];
        }
        Bands.expRotation(x, xo, n, -1, bb, k, spread);
        return Bands.extractCollapseMask(iy, n, bb);
    }

    private static int extractCollapseMask(int[] iy, int n, int bb) {
        if (bb <= 1) {
            return 1;
        }
        int n0 = Integer.divideUnsigned(n, bb);
        int mask = 0;
        for (int i = 0; i < bb; ++i) {
            int tmp = 0;
            for (int j = 0; j < n0; ++j) {
                tmp |= iy[i * n0 + j];
            }
            if (tmp == 0) continue;
            mask |= 1 << i;
        }
        return mask;
    }

    static void expRotation(float[] x, int xo, int len, int dir, int stride, int k, int spread) {
        if (2 * k >= len || spread == 0) {
            return;
        }
        int factor = SPREAD_FACTOR[spread - 1];
        float gain = (float)len / (float)(len + factor * k);
        float theta = 0.5f * (gain * gain);
        float c = (float)Math.cos(1.5707964f * theta);
        float s = (float)Math.cos(1.5707964f * (1.0f - theta));
        int stride2 = 0;
        if (len >= 8 * stride) {
            stride2 = 1;
            while ((stride2 * stride2 + stride2) * stride + (stride >> 2) < len) {
                ++stride2;
            }
        }
        len = Integer.divideUnsigned(len, stride);
        for (int i = 0; i < stride; ++i) {
            if (dir < 0) {
                if (stride2 != 0) {
                    Bands.expRotation1(x, xo + i * len, len, stride2, s, c);
                }
                Bands.expRotation1(x, xo + i * len, len, 1, c, s);
                continue;
            }
            Bands.expRotation1(x, xo + i * len, len, 1, c, -s);
            if (stride2 == 0) continue;
            Bands.expRotation1(x, xo + i * len, len, stride2, s, -c);
        }
    }

    private static void expRotation1(float[] x, int xo, int len, int stride, float c, float s) {
        float x2;
        float x1;
        int i;
        float ms = -s;
        int p = xo;
        for (i = 0; i < len - stride; ++i) {
            x1 = x[p];
            x2 = x[p + stride];
            x[p + stride] = c * x2 + s * x1;
            x[p++] = c * x1 + ms * x2;
        }
        p = xo + len - 2 * stride - 1;
        for (i = len - 2 * stride - 1; i >= 0; --i) {
            x1 = x[p];
            x2 = x[p + stride];
            x[p + stride] = c * x2 + s * x1;
            x[p--] = c * x1 + ms * x2;
        }
    }

    private float decodePulses(int[] y, int n, int k) {
        long[] u = new long[k + 2];
        long v = Bands.ncwrsUrow(n, k, u);
        long i = this.ec.uint(v);
        return Bands.cwrsi(n, k, i, y, u);
    }

    private static long ncwrsUrow(int n, int k, long[] u) {
        int j;
        int len = k + 2;
        u[0] = 0L;
        u[1] = 1L;
        for (j = 2; j < len; ++j) {
            u[j] = (j << 1) - 1;
        }
        for (j = 2; j < n; ++j) {
            Bands.unext(u, 1, k + 1, 1L);
        }
        return u[k] + u[k + 1] & 0xFFFFFFFFL;
    }

    private static void unext(long[] ui, int off, int len, long ui0) {
        int j = 1;
        do {
            long ui1 = ui[off + j] + ui[off + j - 1] + ui0 & 0xFFFFFFFFL;
            ui[off + j - 1] = ui0;
            ui0 = ui1;
        } while (++j < len);
        ui[off + j - 1] = ui0;
    }

    private static void uprev(long[] ui, int n, long ui0) {
        int j = 1;
        do {
            long ui1 = ui[j] - ui[j - 1] - ui0 & 0xFFFFFFFFL;
            ui[j - 1] = ui0;
            ui0 = ui1;
        } while (++j < n);
        ui[j - 1] = ui0;
    }

    private static float cwrsi(int n, int k, long i, int[] y, long[] u) {
        float yy = 0.0f;
        int j = 0;
        do {
            int val;
            long p;
            int s;
            int n2 = s = i >= (p = u[k + 1]) ? -1 : 0;
            if (s != 0) {
                i -= p;
            }
            int yj = k;
            p = u[k];
            while (p > i) {
                p = u[--k];
            }
            i -= p;
            y[j] = val = (yj -= k) + s ^ s;
            yy += (float)(val * val);
            Bands.uprev(u, k + 2, 0L);
        } while (++j < n);
        return yy;
    }
}

