/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media.codec.opus;

import dev.valkdz.cdisc.audio.media.codec.opus.Bands;
import dev.valkdz.cdisc.audio.media.codec.opus.CeltEnergyTables;
import dev.valkdz.cdisc.audio.media.codec.opus.CeltMode;
import dev.valkdz.cdisc.audio.media.codec.opus.RangeDecoder;
import dev.valkdz.cdisc.audio.media.codec.opus.Rate;
import java.util.Arrays;
import java.util.Objects;

final class CeltDecoder {
    static final int DECODE_BUFFER_SIZE = 2048;
    private static final int MAX_PERIOD = 1024;
    private static final int LPC_ORDER = 24;
    private static final int COMBFILTER_MINPERIOD = 15;
    private static final int PLC_PITCH_LAG_MAX = 720;
    private static final int PLC_PITCH_LAG_MIN = 100;
    private static final float VERY_SMALL = 1.0E-30f;
    private static final int BITRES = 3;
    private static final float[] E_MEANS = new float[]{6.4375f, 6.25f, 5.75f, 5.3125f, 5.0625f, 4.8125f, 4.5f, 4.375f, 4.875f, 4.6875f, 4.5625f, 4.4375f, 4.875f, 4.625f, 4.3125f, 4.5f, 4.375f, 4.625f, 4.75f, 4.4375f, 3.75f, 3.75f, 3.75f, 3.75f, 3.75f};
    private static final float[] PRED_COEF = new float[]{0.8984375f, 0.796875f, 0.6484375f, 0.5f};
    private static final float[] BETA_COEF = new float[]{0.9200134f, 0.6799927f, 0.36999512f, 0.2000122f};
    private static final float BETA_INTRA = 0.1499939f;
    private static final int[][] E_PROB_MODEL = CeltEnergyTables.E_PROB_MODEL;
    private static final int[] SMALL_ENERGY_ICDF = new int[]{2, 1, 0};
    private static final int[] TRIM_ICDF = new int[]{126, 124, 119, 109, 87, 41, 19, 9, 4, 2, 0};
    private static final int[] SPREAD_ICDF = new int[]{25, 23, 2, 0};
    private static final int[] TAPSET_ICDF = new int[]{2, 1, 0};
    private static final int[][] TF_SELECT_TABLE = new int[][]{{0, -1, 0, -1, 0, -1, 0, -1}, {0, -1, 0, -2, 1, 0, 1, -1}, {0, -2, 0, -3, 2, 0, 1, -1}, {0, -2, 0, -3, 3, 0, 1, -1}};
    private static final float[][] COMB_GAINS = new float[][]{{0.30664062f, 0.21704102f, 0.12963867f}, {0.4638672f, 0.2680664f, 0.0f}, {0.7998047f, 0.100097656f, 0.0f}};
    private final CeltMode mode = CeltMode.MODE;
    private final Bands bands = new Bands();
    private final RangeDecoder ownDecoder = new RangeDecoder();
    final int channels;
    int streamChannels;
    int start;
    int end;
    final boolean disableInv;
    int rng;
    private int error;
    private int lastPitchIndex;
    private int lossDuration;
    private boolean skipPlc;
    private int postfilterPeriod;
    private int postfilterPeriodOld;
    private float postfilterGain;
    private float postfilterGainOld;
    private int postfilterTapset;
    private int postfilterTapsetOld;
    private boolean prefilterAndFold;
    private final float[] preemphMemD = new float[2];
    final float[][] decodeMem;
    private final float[][] lpc;
    private final float[] oldBandE;
    private final float[] oldLogE;
    private final float[] oldLogE2;
    private final float[] backgroundLogE;

    CeltDecoder(int channels) {
        this.channels = channels;
        this.streamChannels = channels;
        this.start = 0;
        Objects.requireNonNull(this.mode);
        this.end = 21;
        this.disableInv = channels == 1;
        Objects.requireNonNull(this.mode);
        int n = 21;
        Objects.requireNonNull(this.mode);
        this.decodeMem = new float[channels][2048 + 120];
        this.lpc = new float[channels][24];
        this.oldBandE = new float[2 * n];
        this.oldLogE = new float[2 * n];
        this.oldLogE2 = new float[2 * n];
        this.backgroundLogE = new float[2 * n];
        this.reset();
    }

    void reset() {
        this.rng = 0;
        this.error = 0;
        this.lastPitchIndex = 0;
        this.lossDuration = 0;
        this.postfilterPeriod = 0;
        this.postfilterPeriodOld = 0;
        this.postfilterGain = 0.0f;
        this.postfilterGainOld = 0.0f;
        this.postfilterTapset = 0;
        this.postfilterTapsetOld = 0;
        this.prefilterAndFold = false;
        this.preemphMemD[1] = 0.0f;
        this.preemphMemD[0] = 0.0f;
        for (float[] mem : this.decodeMem) {
            Arrays.fill(mem, 0.0f);
        }
        for (float[] l : this.lpc) {
            Arrays.fill(l, 0.0f);
        }
        Arrays.fill(this.oldBandE, 0.0f);
        Arrays.fill(this.backgroundLogE, 0.0f);
        Arrays.fill(this.oldLogE, -28.0f);
        Arrays.fill(this.oldLogE2, -28.0f);
        this.skipPlc = true;
    }

    int decode(byte[] data, int offset, int len, float[] pcm, int pcmOffset, int frameSize, RangeDecoder dec) {
        int i;
        int i2;
        boolean intraEner;
        int cc = this.channels;
        int c2 = this.streamChannels;
        Objects.requireNonNull(this.mode);
        int nbEBands = 21;
        Objects.requireNonNull(this.mode);
        int overlap = 120;
        int[] eBands = this.mode.eBands;
        int lm = 0;
        while (true) {
            Objects.requireNonNull(this.mode);
            if (lm > 3) break;
            Objects.requireNonNull(this.mode);
            if (120 << lm == frameSize) break;
            ++lm;
        }
        Objects.requireNonNull(this.mode);
        if (lm > 3) {
            return -1;
        }
        int mm = 1 << lm;
        if (len < 0 || len > 1275) {
            return -1;
        }
        Objects.requireNonNull(this.mode);
        int n = mm * 120;
        int outSyn = 2048 - n;
        Objects.requireNonNull(this.mode);
        int effEnd = Math.min(this.end, 21);
        if (data == null || len <= 1) {
            this.decodeLost(n, lm);
            this.deemphasis(pcm, pcmOffset, n, cc, outSyn);
            return frameSize;
        }
        if (this.lossDuration == 0) {
            this.skipPlc = false;
        }
        if (dec == null) {
            this.ownDecoder.init(data, offset, len);
            dec = this.ownDecoder;
        }
        if (c2 == 1) {
            for (int i3 = 0; i3 < nbEBands; ++i3) {
                this.oldBandE[i3] = Math.max(this.oldBandE[i3], this.oldBandE[nbEBands + i3]);
            }
        }
        int totalBits = len * 8;
        int tell = dec.tell();
        boolean silence = tell >= totalBits ? true : (tell == 1 ? dec.bitLogp(15) : false);
        if (silence) {
            tell = len * 8;
            dec.nbitsTotal += tell - dec.tell();
        }
        float postfilterGainNew = 0.0f;
        int postfilterPitch = 0;
        int postfilterTapsetNew = 0;
        if (this.start == 0 && tell + 16 <= totalBits) {
            if (dec.bitLogp(1)) {
                int octave = (int)dec.uint(6L);
                postfilterPitch = (16 << octave) + dec.bits(4 + octave) - 1;
                int qg = dec.bits(3);
                if (dec.tell() + 2 <= totalBits) {
                    postfilterTapsetNew = dec.icdf(TAPSET_ICDF, 2);
                }
                postfilterGainNew = 0.09375f * (float)(qg + 1);
            }
            tell = dec.tell();
        }
        boolean isTransient = false;
        if (lm > 0 && tell + 3 <= totalBits) {
            isTransient = dec.bitLogp(3);
            tell = dec.tell();
        }
        int shortBlocks = isTransient ? mm : 0;
        boolean bl = intraEner = tell + 3 <= totalBits && dec.bitLogp(3);
        if (!intraEner && this.lossDuration != 0) {
            for (int c = 0; c < 2; ++c) {
                float safety = 0.0f;
                int missing = Math.min(10, this.lossDuration >> lm);
                if (lm == 0) {
                    safety = 1.5f;
                } else if (lm == 1) {
                    safety = 0.5f;
                }
                for (i2 = this.start; i2 < this.end; ++i2) {
                    int at = c * nbEBands + i2;
                    if (this.oldBandE[at] < Math.max(this.oldLogE[at], this.oldLogE2[at])) {
                        float e0 = this.oldBandE[at];
                        float e1 = this.oldLogE[at];
                        float e2 = this.oldLogE2[at];
                        float slope = Math.max(e1 - e0, 0.5f * (e2 - e0));
                        this.oldBandE[at] = Math.max(-20.0f, e0 -= Math.max(0.0f, (float)(1 + missing) * slope));
                    } else {
                        this.oldBandE[at] = Math.min(Math.min(this.oldBandE[at], this.oldLogE[at]), this.oldLogE2[at]);
                    }
                    int n2 = at;
                    this.oldBandE[n2] = this.oldBandE[n2] - safety;
                }
            }
        }
        this.unquantCoarseEnergy(this.start, this.end, intraEner, dec, c2, lm);
        int[] tfRes = new int[nbEBands];
        CeltDecoder.tfDecode(this.start, this.end, isTransient, tfRes, lm, dec);
        tell = dec.tell();
        int spreadDecision = 2;
        if (tell + 4 <= totalBits) {
            spreadDecision = dec.icdf(SPREAD_ICDF, 5);
        }
        int[] cap = new int[nbEBands];
        for (i2 = 0; i2 < nbEBands; ++i2) {
            int width = eBands[i2 + 1] - eBands[i2] << lm;
            cap[i2] = (this.mode.cacheCaps[nbEBands * (2 * lm + c2 - 1) + i2] + 64) * c2 * width >> 2;
        }
        int[] offsets = new int[nbEBands];
        int dynallocLogp = 6;
        totalBits <<= 3;
        tell = dec.tellFrac();
        for (int i4 = this.start; i4 < this.end; ++i4) {
            int boost;
            int width = c2 * (eBands[i4 + 1] - eBands[i4]) << lm;
            int quanta = Math.min(width << 3, Math.max(48, width));
            int loopLogp = dynallocLogp;
            for (boost = 0; tell + (loopLogp << 3) < totalBits && boost < cap[i4]; boost += quanta, totalBits -= quanta) {
                boolean flag = dec.bitLogp(loopLogp);
                tell = dec.tellFrac();
                if (!flag) break;
                loopLogp = 1;
            }
            offsets[i4] = boost;
            if (boost <= 0) continue;
            dynallocLogp = Math.max(2, dynallocLogp - 1);
        }
        int[] fineQuant = new int[nbEBands];
        int allocTrim = tell + 48 <= totalBits ? dec.icdf(TRIM_ICDF, 7) : 5;
        int bits = (len * 8 << 3) - dec.tellFrac() - 1;
        int antiCollapseRsv = isTransient && lm >= 2 && bits >= lm + 2 << 3 ? 8 : 0;
        int[] pulses = new int[nbEBands];
        int[] finePriority = new int[nbEBands];
        Rate.Allocation alloc = new Rate.Allocation();
        Rate.compute(this.mode, this.start, this.end, offsets, cap, allocTrim, bits -= antiCollapseRsv, pulses, fineQuant, finePriority, c2, lm, dec, alloc);
        this.unquantFineEnergy(this.start, this.end, fineQuant, dec, c2);
        for (int c = 0; c < cc; ++c) {
            System.arraycopy(this.decodeMem[c], n, this.decodeMem[c], 0, 2048 - n + overlap);
        }
        int[] collapseMasks = new int[c2 * nbEBands];
        float[] x = new float[c2 * n];
        this.rng = this.bands.quantAllBands(this.start, this.end, x, c2 == 2 ? n : -1, collapseMasks, pulses, shortBlocks, spreadDecision, alloc.dualStereo, alloc.intensity, tfRes, len * 64 - antiCollapseRsv, alloc.balance, dec, lm, alloc.codedBands, this.rng, this.disableInv);
        boolean antiCollapseOn = antiCollapseRsv > 0 && dec.bits(1) != 0;
        this.unquantEnergyFinalise(this.start, this.end, fineQuant, finePriority, len * 8 - dec.tell(), dec, c2);
        if (antiCollapseOn) {
            this.antiCollapse(x, collapseMasks, lm, c2, n, this.start, this.end, pulses, this.rng);
        }
        if (silence) {
            for (i = 0; i < c2 * nbEBands; ++i) {
                this.oldBandE[i] = -28.0f;
            }
        }
        if (this.prefilterAndFold) {
            this.prefilterAndFold(n);
        }
        this.synthesis(x, outSyn, this.oldBandE, this.start, effEnd, c2, cc, isTransient, lm, silence);
        for (int c = 0; c < cc; ++c) {
            this.postfilterPeriod = Math.max(this.postfilterPeriod, 15);
            this.postfilterPeriodOld = Math.max(this.postfilterPeriodOld, 15);
            float[] mem = this.decodeMem[c];
            Objects.requireNonNull(this.mode);
            CeltDecoder.combFilter(mem, outSyn, mem, outSyn, this.postfilterPeriodOld, this.postfilterPeriod, 120, this.postfilterGainOld, this.postfilterGain, this.postfilterTapsetOld, this.postfilterTapset, this.mode.window, overlap);
            if (lm == 0) continue;
            Objects.requireNonNull(this.mode);
            Objects.requireNonNull(this.mode);
            Objects.requireNonNull(this.mode);
            CeltDecoder.combFilter(mem, outSyn + 120, mem, outSyn + 120, this.postfilterPeriod, postfilterPitch, n - 120, this.postfilterGain, postfilterGainNew, this.postfilterTapset, postfilterTapsetNew, this.mode.window, overlap);
        }
        this.postfilterPeriodOld = this.postfilterPeriod;
        this.postfilterGainOld = this.postfilterGain;
        this.postfilterTapsetOld = this.postfilterTapset;
        this.postfilterPeriod = postfilterPitch;
        this.postfilterGain = postfilterGainNew;
        this.postfilterTapset = postfilterTapsetNew;
        if (lm != 0) {
            this.postfilterPeriodOld = this.postfilterPeriod;
            this.postfilterGainOld = this.postfilterGain;
            this.postfilterTapsetOld = this.postfilterTapset;
        }
        if (c2 == 1) {
            System.arraycopy(this.oldBandE, 0, this.oldBandE, nbEBands, nbEBands);
        }
        if (!isTransient) {
            System.arraycopy(this.oldLogE, 0, this.oldLogE2, 0, 2 * nbEBands);
            System.arraycopy(this.oldBandE, 0, this.oldLogE, 0, 2 * nbEBands);
        } else {
            for (i = 0; i < 2 * nbEBands; ++i) {
                this.oldLogE[i] = Math.min(this.oldLogE[i], this.oldBandE[i]);
            }
        }
        float maxBackgroundIncrease = (float)Math.min(160, this.lossDuration + mm) * 0.001f;
        for (int i5 = 0; i5 < 2 * nbEBands; ++i5) {
            this.backgroundLogE[i5] = Math.min(this.backgroundLogE[i5] + maxBackgroundIncrease, this.oldBandE[i5]);
        }
        for (int c = 0; c < 2; ++c) {
            int i6;
            for (i6 = 0; i6 < this.start; ++i6) {
                this.oldBandE[c * nbEBands + i6] = 0.0f;
                this.oldLogE2[c * nbEBands + i6] = -28.0f;
                this.oldLogE[c * nbEBands + i6] = -28.0f;
            }
            for (i6 = this.end; i6 < nbEBands; ++i6) {
                this.oldBandE[c * nbEBands + i6] = 0.0f;
                this.oldLogE2[c * nbEBands + i6] = -28.0f;
                this.oldLogE[c * nbEBands + i6] = -28.0f;
            }
        }
        this.rng = (int)dec.rng;
        this.deemphasis(pcm, pcmOffset, n, cc, outSyn);
        this.lossDuration = 0;
        this.prefilterAndFold = false;
        if (dec.tell() > 8 * len) {
            return -1;
        }
        if (dec.error) {
            this.error = 1;
        }
        return frameSize;
    }

    private void unquantCoarseEnergy(int start, int end, boolean intra, RangeDecoder dec, int c2, int lm) {
        float beta;
        float coef;
        int[] probModel = E_PROB_MODEL[lm * 2 + (intra ? 1 : 0)];
        float[] prev = new float[]{0.0f, 0.0f};
        if (intra) {
            coef = 0.0f;
            beta = 0.1499939f;
        } else {
            beta = BETA_COEF[lm];
            coef = PRED_COEF[lm];
        }
        int budget = dec.storage * 8;
        for (int i = start; i < end; ++i) {
            for (int c = 0; c < c2; ++c) {
                float tmp;
                int qi;
                int tell = dec.tell();
                if (budget - tell >= 15) {
                    int pi = 2 * Math.min(i, 20);
                    qi = dec.laplace(probModel[pi] << 7, probModel[pi + 1] << 6);
                } else if (budget - tell >= 2) {
                    qi = dec.icdf(SMALL_ENERGY_ICDF, 2);
                    qi = qi >> 1 ^ -(qi & 1);
                } else {
                    qi = budget - tell >= 1 ? (dec.bitLogp(1) ? -1 : 0) : -1;
                }
                float q = qi;
                Objects.requireNonNull(this.mode);
                int at = i + c * 21;
                this.oldBandE[at] = Math.max(-9.0f, this.oldBandE[at]);
                this.oldBandE[at] = tmp = coef * this.oldBandE[at] + prev[c] + q;
                prev[c] = prev[c] + q - beta * q;
            }
        }
    }

    private void unquantFineEnergy(int start, int end, int[] fineQuant, RangeDecoder dec, int c2) {
        for (int i = start; i < end; ++i) {
            if (fineQuant[i] <= 0) continue;
            for (int c = 0; c < c2; ++c) {
                int q2 = dec.bits(fineQuant[i]);
                float offset = ((float)q2 + 0.5f) * (float)(1 << 14 - fineQuant[i]) * 6.1035156E-5f - 0.5f;
                Objects.requireNonNull(this.mode);
                int n = i + c * 21;
                this.oldBandE[n] = this.oldBandE[n] + offset;
            }
        }
    }

    private void unquantEnergyFinalise(int start, int end, int[] fineQuant, int[] finePriority, int bitsLeft, RangeDecoder dec, int c2) {
        for (int prio = 0; prio < 2; ++prio) {
            for (int i = start; i < end && bitsLeft >= c2; ++i) {
                if (fineQuant[i] >= 8 || finePriority[i] != prio) continue;
                for (int c = 0; c < c2; ++c) {
                    int q2 = dec.bits(1);
                    float offset = ((float)q2 - 0.5f) * (float)(1 << 14 - fineQuant[i] - 1) * 6.1035156E-5f;
                    Objects.requireNonNull(this.mode);
                    int n = i + c * 21;
                    this.oldBandE[n] = this.oldBandE[n] + offset;
                    --bitsLeft;
                }
            }
        }
    }

    private static void tfDecode(int start, int end, boolean isTransient, int[] tfRes, int lm, RangeDecoder dec) {
        int t;
        long budget = (long)dec.storage * 8L;
        long tell = dec.tell();
        int logp = isTransient ? 2 : 4;
        int tfSelectRsv = lm > 0 && tell + (long)logp + 1L <= budget ? 1 : 0;
        budget -= (long)tfSelectRsv;
        int tfChanged = 0;
        int curr = 0;
        for (int i = start; i < end; ++i) {
            if (tell + (long)logp <= budget) {
                int n = dec.bitLogp(logp) ? 1 : 0;
                tell = dec.tell();
                tfChanged |= (curr ^= n);
            }
            tfRes[i] = curr;
            logp = isTransient ? 4 : 5;
        }
        int tfSelect = 0;
        int n = t = isTransient ? 4 : 0;
        if (tfSelectRsv != 0 && TF_SELECT_TABLE[lm][t + tfChanged] != TF_SELECT_TABLE[lm][t + 2 + tfChanged]) {
            tfSelect = dec.bitLogp(1) ? 1 : 0;
        }
        for (int i = start; i < end; ++i) {
            tfRes[i] = TF_SELECT_TABLE[lm][t + 2 * tfSelect + tfRes[i]];
        }
    }

    private void antiCollapse(float[] x, int[] collapseMasks, int lm, int c2, int size, int start, int end, int[] pulses, int seed) {
        Objects.requireNonNull(this.mode);
        int nb = 21;
        for (int i = start; i < end; ++i) {
            int n0 = this.mode.eBands[i + 1] - this.mode.eBands[i];
            int depth = Integer.divideUnsigned(1 + pulses[i], n0) >> lm;
            float thresh = 0.5f * (float)Math.exp(0.6931471805599453 * (double)(-0.125f * (float)depth));
            float sqrt1 = (float)(1.0 / Math.sqrt(n0 << lm));
            for (int c = 0; c < c2; ++c) {
                float prev1 = this.oldLogE[c * nb + i];
                float prev2 = this.oldLogE2[c * nb + i];
                if (c2 == 1) {
                    prev1 = Math.max(prev1, this.oldLogE[nb + i]);
                    prev2 = Math.max(prev2, this.oldLogE2[nb + i]);
                }
                float ediff = this.oldBandE[c * nb + i] - Math.min(prev1, prev2);
                ediff = Math.max(0.0f, ediff);
                float r = 2.0f * (float)Math.exp(0.6931471805599453 * (double)(-ediff));
                if (lm == 3) {
                    r *= 1.4142135f;
                }
                r = Math.min(thresh, r);
                r *= sqrt1;
                int xo = c * size + (this.mode.eBands[i] << lm);
                boolean renormalize = false;
                for (int k = 0; k < 1 << lm; ++k) {
                    if ((collapseMasks[i * c2 + c] & 1 << k) != 0) continue;
                    for (int j = 0; j < n0; ++j) {
                        x[xo + (j << lm) + k] = ((seed = Bands.lcgRand(seed)) & 0x8000) != 0 ? r : -r;
                    }
                    renormalize = true;
                }
                if (!renormalize) continue;
                Bands.renormaliseVector(x, xo, n0 << lm, 1.0f);
            }
        }
    }

    private void denormaliseBands(float[] x, int xo, float[] freq, float[] bandLogE, int bandOffset, int start, int end, int mm, boolean silence) {
        int i;
        int[] eBands = this.mode.eBands;
        Objects.requireNonNull(this.mode);
        int n = mm * 120;
        int bound = mm * eBands[end];
        if (silence) {
            bound = 0;
            end = 0;
            start = 0;
        }
        int f = 0;
        int xi = xo + mm * eBands[start];
        for (i = 0; i < mm * eBands[start]; ++i) {
            freq[f++] = 0.0f;
        }
        for (i = start; i < end; ++i) {
            int j = mm * eBands[i];
            int bandEnd = mm * eBands[i + 1];
            float lg = bandLogE[bandOffset + i] + E_MEANS[i];
            float g = (float)Math.exp(0.6931471805599453 * (double)Math.min(32.0f, lg));
            do {
                freq[f++] = x[xi++] * g;
            } while (++j < bandEnd);
        }
        Arrays.fill(freq, bound, n, 0.0f);
    }

    private void synthesis(float[] x, int outSyn, float[] bandE, int start, int effEnd, int c2, int cc, boolean isTransient, int lm, boolean silence) {
        int shift;
        int nbSize;
        int b;
        Objects.requireNonNull(this.mode);
        int overlap = 120;
        Objects.requireNonNull(this.mode);
        int nb = 21;
        Objects.requireNonNull(this.mode);
        int n = 120 << lm;
        float[] freq = new float[n];
        int mm = 1 << lm;
        if (isTransient) {
            b = mm;
            Objects.requireNonNull(this.mode);
            nbSize = 120;
            Objects.requireNonNull(this.mode);
            shift = 3;
        } else {
            b = 1;
            Objects.requireNonNull(this.mode);
            nbSize = 120 << lm;
            Objects.requireNonNull(this.mode);
            shift = 3 - lm;
        }
        if (cc == 2 && c2 == 1) {
            int k;
            this.denormaliseBands(x, 0, freq, bandE, 0, start, effEnd, mm, silence);
            float[] freq2 = (float[])freq.clone();
            for (k = 0; k < b; ++k) {
                this.mode.mdctBackward(freq2, k, this.decodeMem[0], outSyn + nbSize * k, shift, b);
            }
            for (k = 0; k < b; ++k) {
                this.mode.mdctBackward(freq, k, this.decodeMem[1], outSyn + nbSize * k, shift, b);
            }
        } else if (cc == 1 && c2 == 2) {
            float[] freq2 = new float[n];
            this.denormaliseBands(x, 0, freq, bandE, 0, start, effEnd, mm, silence);
            this.denormaliseBands(x, n, freq2, bandE, nb, start, effEnd, mm, silence);
            for (int i = 0; i < n; ++i) {
                freq[i] = 0.5f * freq[i] + 0.5f * freq2[i];
            }
            for (int k = 0; k < b; ++k) {
                this.mode.mdctBackward(freq, k, this.decodeMem[0], outSyn + nbSize * k, shift, b);
            }
        } else {
            for (int c = 0; c < cc; ++c) {
                this.denormaliseBands(x, c * n, freq, bandE, c * nb, start, effEnd, mm, silence);
                for (int k = 0; k < b; ++k) {
                    this.mode.mdctBackward(freq, k, this.decodeMem[c], outSyn + nbSize * k, shift, b);
                }
            }
        }
    }

    static void combFilter(float[] y, int yo, float[] x, int xo, int t0, int t1, int n, float g0, float g1, int tapset0, int tapset1, float[] window, int overlap) {
        int i;
        if (g0 == 0.0f && g1 == 0.0f) {
            if (x != y || xo != yo) {
                System.arraycopy(x, xo, y, yo, n);
            }
            return;
        }
        t0 = Math.max(t0, 15);
        t1 = Math.max(t1, 15);
        float g00 = g0 * COMB_GAINS[tapset0][0];
        float g01 = g0 * COMB_GAINS[tapset0][1];
        float g02 = g0 * COMB_GAINS[tapset0][2];
        float g10 = g1 * COMB_GAINS[tapset1][0];
        float g11 = g1 * COMB_GAINS[tapset1][1];
        float g12 = g1 * COMB_GAINS[tapset1][2];
        float x1 = x[xo - t1 + 1];
        float x2 = x[xo - t1];
        float x3 = x[xo - t1 - 1];
        float x4 = x[xo - t1 - 2];
        if (g0 == g1 && t0 == t1 && tapset0 == tapset1) {
            overlap = 0;
        }
        for (i = 0; i < overlap; ++i) {
            float x0 = x[xo + i - t1 + 2];
            float f = window[i] * window[i];
            y[yo + i] = x[xo + i] + (1.0f - f) * g00 * x[xo + i - t0] + (1.0f - f) * g01 * (x[xo + i - t0 + 1] + x[xo + i - t0 - 1]) + (1.0f - f) * g02 * (x[xo + i - t0 + 2] + x[xo + i - t0 - 2]) + f * g10 * x2 + f * g11 * (x1 + x3) + f * g12 * (x0 + x4);
            x4 = x3;
            x3 = x2;
            x2 = x1;
            x1 = x0;
        }
        if (g1 == 0.0f) {
            if (x != y || xo != yo) {
                System.arraycopy(x, xo + overlap, y, yo + overlap, n - overlap);
            }
            return;
        }
        int yb = yo + i;
        int xb = xo + i;
        int count = n - i;
        x4 = x[xb - t1 - 2];
        x3 = x[xb - t1 - 1];
        x2 = x[xb - t1];
        x1 = x[xb - t1 + 1];
        for (int k = 0; k < count; ++k) {
            float x0 = x[xb + k - t1 + 2];
            y[yb + k] = x[xb + k] + g10 * x2 + g11 * (x1 + x3) + g12 * (x0 + x4);
            x4 = x3;
            x3 = x2;
            x2 = x1;
            x1 = x0;
        }
    }

    private void deemphasis(float[] pcm, int pcmOffset, int n, int c2, int outSyn) {
        float coef0 = this.mode.preemph0;
        for (int c = 0; c < c2; ++c) {
            float[] in = this.decodeMem[c];
            float m = this.preemphMemD[c];
            for (int j = 0; j < n; ++j) {
                float tmp = in[outSyn + j] + 1.0E-30f + m;
                m = coef0 * tmp;
                pcm[pcmOffset + j * c2 + c] = tmp * 3.0517578E-5f;
            }
            this.preemphMemD[c] = m;
        }
    }

    private void prefilterAndFold(int n) {
        Objects.requireNonNull(this.mode);
        int overlap = 120;
        float[] etmp = new float[overlap];
        for (int c = 0; c < this.channels; ++c) {
            float[] mem = this.decodeMem[c];
            CeltDecoder.combFilter(etmp, 0, mem, 2048 - n, this.postfilterPeriodOld, this.postfilterPeriod, overlap, -this.postfilterGainOld, -this.postfilterGain, this.postfilterTapsetOld, this.postfilterTapset, null, 0);
            for (int i = 0; i < overlap / 2; ++i) {
                mem[2048 - n + i] = this.mode.window[i] * etmp[overlap - 1 - i] + this.mode.window[overlap - i - 1] * etmp[i];
            }
        }
    }

    private void decodeLost(int n, int lm) {
        boolean noiseBased;
        int c2 = this.channels;
        Objects.requireNonNull(this.mode);
        int nbEBands = 21;
        Objects.requireNonNull(this.mode);
        int overlap = 120;
        int[] eBands = this.mode.eBands;
        int outSyn = 2048 - n;
        boolean bl = noiseBased = this.lossDuration >= 40 || this.start != 0 || this.skipPlc;
        if (noiseBased) {
            Objects.requireNonNull(this.mode);
            int effEnd = Math.max(this.start, Math.min(this.end, 21));
            float[] x = new float[c2 * n];
            for (int c = 0; c < c2; ++c) {
                System.arraycopy(this.decodeMem[c], n, this.decodeMem[c], 0, 2048 - n + overlap);
            }
            if (this.prefilterAndFold) {
                this.prefilterAndFold(n);
            }
            float decay = this.lossDuration == 0 ? 1.5f : 0.5f;
            for (int c = 0; c < c2; ++c) {
                for (int i = this.start; i < this.end; ++i) {
                    int at = c * nbEBands + i;
                    this.oldBandE[at] = Math.max(this.backgroundLogE[at], this.oldBandE[at] - decay);
                }
            }
            int seed = this.rng;
            for (int c = 0; c < c2; ++c) {
                for (int i = this.start; i < effEnd; ++i) {
                    int boffs = n * c + (eBands[i] << lm);
                    int blen = eBands[i + 1] - eBands[i] << lm;
                    for (int j = 0; j < blen; ++j) {
                        seed = Bands.lcgRand(seed);
                        x[boffs + j] = seed >> 20;
                    }
                    Bands.renormaliseVector(x, boffs, blen, 1.0f);
                }
            }
            this.rng = seed;
            this.synthesis(x, outSyn, this.oldBandE, this.start, effEnd, c2, c2, false, lm, false);
            this.prefilterAndFold = false;
            this.skipPlc = true;
        } else {
            int pitchIndex;
            float fade = 1.0f;
            if (this.lossDuration == 0) {
                this.lastPitchIndex = pitchIndex = this.plcPitchSearch(c2);
            } else {
                pitchIndex = this.lastPitchIndex;
                fade = 0.8f;
            }
            int excLength = Math.min(2 * pitchIndex, 1024);
            float[] excBuf = new float[1048];
            int exc = 24;
            float[] firTmp = new float[excLength];
            float[] window = this.mode.window;
            for (int c = 0; c < c2; ++c) {
                int i;
                int i2;
                float[] buf = this.decodeMem[c];
                for (int i3 = 0; i3 < 1048; ++i3) {
                    excBuf[exc + i3 - 24] = buf[1000 + i3];
                }
                if (this.lossDuration == 0) {
                    float[] ac = new float[25];
                    CeltDecoder.autocorr(excBuf, exc, ac, window, overlap, 24, 1024);
                    ac[0] = ac[0] * 1.0001f;
                    for (int i4 = 1; i4 <= 24; ++i4) {
                        int n2 = i4;
                        ac[n2] = ac[n2] - ac[i4] * 6.400001E-5f * (float)i4 * (float)i4;
                    }
                    CeltDecoder.lpcFromAutocorr(this.lpc[c], ac, 24);
                }
                CeltDecoder.fir(excBuf, exc + 1024 - excLength, this.lpc[c], firTmp, excLength, 24);
                System.arraycopy(firTmp, 0, excBuf, exc + 1024 - excLength, excLength);
                float e1 = 1.0f;
                float e2 = 1.0f;
                int decayLength = excLength >> 1;
                for (int i5 = 0; i5 < decayLength; ++i5) {
                    float e = excBuf[exc + 1024 - decayLength + i5];
                    e1 += e * e;
                    e = excBuf[exc + 1024 - 2 * decayLength + i5];
                    e2 += e * e;
                }
                e1 = Math.min(e1, e2);
                float decay = (float)Math.sqrt(e1 / e2);
                System.arraycopy(buf, n, buf, 0, 2048 - n);
                int extrapolationOffset = 1024 - pitchIndex;
                int extrapolationLen = n + overlap;
                float attenuation = fade * decay;
                float s1 = 0.0f;
                int i6 = 0;
                int j = 0;
                while (i6 < extrapolationLen) {
                    if (j >= pitchIndex) {
                        j -= pitchIndex;
                        attenuation *= decay;
                    }
                    buf[2048 - n + i6] = attenuation * excBuf[exc + extrapolationOffset + j];
                    float tmp = buf[1024 - n + extrapolationOffset + j];
                    s1 += tmp * tmp;
                    ++i6;
                    ++j;
                }
                float[] lpcMem = new float[24];
                for (int i7 = 0; i7 < 24; ++i7) {
                    lpcMem[i7] = buf[2048 - n - 1 - i7];
                }
                CeltDecoder.iir(buf, 2048 - n, this.lpc[c], extrapolationLen, 24, lpcMem);
                float s2 = 0.0f;
                for (i2 = 0; i2 < extrapolationLen; ++i2) {
                    float tmp = buf[2048 - n + i2];
                    s2 += tmp * tmp;
                }
                if (!(s1 > 0.2f * s2)) {
                    for (i2 = 0; i2 < extrapolationLen; ++i2) {
                        buf[2048 - n + i2] = 0.0f;
                    }
                    continue;
                }
                if (!(s1 < s2)) continue;
                float ratio = (float)Math.sqrt((s1 / 2.0f + 1.0f) / (s2 + 1.0f));
                for (i = 0; i < overlap; ++i) {
                    float g = 1.0f - window[i] * (1.0f - ratio);
                    buf[2048 - n + i] = g * buf[2048 - n + i];
                }
                for (i = overlap; i < extrapolationLen; ++i) {
                    buf[2048 - n + i] = ratio * buf[2048 - n + i];
                }
            }
            this.prefilterAndFold = true;
        }
        this.lossDuration = Math.min(10000, this.lossDuration + (1 << lm));
    }

    private int plcPitchSearch(int c2) {
        float[] lp = new float[1024];
        this.pitchDownsample(c2, lp, 2048);
        int pitch = CeltDecoder.pitchSearch(lp, 360, lp, 0, 1328, 620);
        return 720 - pitch;
    }

    private void pitchDownsample(int c2, float[] xlp, int len) {
        int i;
        float[] x0 = this.decodeMem[0];
        for (int i2 = 1; i2 < len >> 1; ++i2) {
            xlp[i2] = 0.25f * x0[2 * i2 - 1] + 0.25f * x0[2 * i2 + 1] + 0.5f * x0[2 * i2];
        }
        xlp[0] = 0.25f * x0[1] + 0.5f * x0[0];
        if (c2 == 2) {
            float[] x1 = this.decodeMem[1];
            for (i = 1; i < len >> 1; ++i) {
                int n = i;
                xlp[n] = xlp[n] + (0.25f * x1[2 * i - 1] + 0.25f * x1[2 * i + 1] + 0.5f * x1[2 * i]);
            }
            xlp[0] = xlp[0] + (0.25f * x1[1] + 0.5f * x1[0]);
        }
        float[] ac = new float[5];
        CeltDecoder.autocorr(xlp, 0, ac, null, 0, 4, len >> 1);
        ac[0] = ac[0] * 1.0001f;
        for (i = 1; i <= 4; ++i) {
            int n = i;
            ac[n] = ac[n] - ac[i] * (0.008f * (float)i) * (0.008f * (float)i);
        }
        float[] lpc4 = new float[4];
        CeltDecoder.lpcFromAutocorr(lpc4, ac, 4);
        float tmp = 1.0f;
        for (int i3 = 0; i3 < 4; ++i3) {
            tmp = 0.9f * tmp;
            lpc4[i3] = lpc4[i3] * tmp;
        }
        float c1 = 0.8f;
        float[] lpc2 = new float[]{lpc4[0] + 0.8f, lpc4[1] + c1 * lpc4[0], lpc4[2] + c1 * lpc4[1], lpc4[3] + c1 * lpc4[2], c1 * lpc4[3]};
        float mem0 = 0.0f;
        float mem1 = 0.0f;
        float mem2 = 0.0f;
        float mem3 = 0.0f;
        float mem4 = 0.0f;
        for (int i4 = 0; i4 < len >> 1; ++i4) {
            float sum = xlp[i4] + lpc2[0] * mem0 + lpc2[1] * mem1 + lpc2[2] * mem2 + lpc2[3] * mem3 + lpc2[4] * mem4;
            mem4 = mem3;
            mem3 = mem2;
            mem2 = mem1;
            mem1 = mem0;
            mem0 = xlp[i4];
            xlp[i4] = sum;
        }
    }

    private static int pitchSearch(float[] xlp, int xo, float[] y, int yo, int len, int maxPitch) {
        float b;
        float a;
        float c;
        int j;
        int lag = len + maxPitch;
        float[] x4 = new float[len >> 2];
        float[] y4 = new float[lag >> 2];
        float[] xcorr = new float[maxPitch >> 1];
        for (j = 0; j < len >> 2; ++j) {
            x4[j] = xlp[xo + 2 * j];
        }
        for (j = 0; j < lag >> 2; ++j) {
            y4[j] = y[yo + 2 * j];
        }
        for (int i = 0; i < maxPitch >> 2; ++i) {
            float sum = 0.0f;
            for (int j2 = 0; j2 < len >> 2; ++j2) {
                sum += x4[j2] * y4[i + j2];
            }
            xcorr[i] = sum;
        }
        int[] best = new int[]{0, 1};
        CeltDecoder.findBestPitch(xcorr, y4, 0, len >> 2, maxPitch >> 2, best);
        for (int i = 0; i < maxPitch >> 1; ++i) {
            xcorr[i] = 0.0f;
            if (Math.abs(i - 2 * best[0]) > 2 && Math.abs(i - 2 * best[1]) > 2) continue;
            float sum = 0.0f;
            for (int j3 = 0; j3 < len >> 1; ++j3) {
                sum += xlp[xo + j3] * y[yo + i + j3];
            }
            xcorr[i] = Math.max(-1.0f, sum);
        }
        CeltDecoder.findBestPitch(xcorr, y, yo, len >> 1, maxPitch >> 1, best);
        int offset = best[0] > 0 && best[0] < (maxPitch >> 1) - 1 ? ((c = xcorr[best[0] + 1]) - (a = xcorr[best[0] - 1]) > 0.7f * ((b = xcorr[best[0]]) - a) ? 1 : (a - c > 0.7f * (b - c) ? -1 : 0)) : 0;
        return 2 * best[0] - offset;
    }

    private static void findBestPitch(float[] xcorr, float[] y, int yo, int len, int maxPitch, int[] best) {
        float syy = 1.0f;
        float[] bestNum = new float[]{-1.0f, -1.0f};
        float[] bestDen = new float[]{0.0f, 0.0f};
        best[0] = 0;
        best[1] = 1;
        for (int j = 0; j < len; ++j) {
            syy += y[yo + j] * y[yo + j];
        }
        for (int i = 0; i < maxPitch; ++i) {
            float x16;
            float num;
            if (xcorr[i] > 0.0f && (num = (x16 = xcorr[i] * 1.0E-12f) * x16) * bestDen[1] > bestNum[1] * syy) {
                if (num * bestDen[0] > bestNum[0] * syy) {
                    bestNum[1] = bestNum[0];
                    bestDen[1] = bestDen[0];
                    best[1] = best[0];
                    bestNum[0] = num;
                    bestDen[0] = syy;
                    best[0] = i;
                } else {
                    bestNum[1] = num;
                    bestDen[1] = syy;
                    best[1] = i;
                }
            }
            syy += y[yo + i + len] * y[yo + i + len] - y[yo + i] * y[yo + i];
            syy = Math.max(1.0f, syy);
        }
    }

    private static void autocorr(float[] x, int xo, float[] ac, float[] window, int overlap, int lag, int n) {
        float[] xx = new float[n];
        System.arraycopy(x, xo, xx, 0, n);
        if (overlap > 0) {
            for (int i = 0; i < overlap; ++i) {
                xx[i] = x[xo + i] * window[i];
                xx[n - i - 1] = x[xo + n - i - 1] * window[i];
            }
        }
        for (int k = 0; k <= lag; ++k) {
            float d = 0.0f;
            for (int i = k; i < n; ++i) {
                d += xx[i] * xx[i - k];
            }
            ac[k] = d;
        }
    }

    private static void lpcFromAutocorr(float[] lpc, float[] ac, int p) {
        float error = ac[0];
        Arrays.fill(lpc, 0, p, 0.0f);
        if (ac[0] > 1.0E-10f) {
            for (int i = 0; i < p; ++i) {
                float r;
                float rr = 0.0f;
                for (int j = 0; j < i; ++j) {
                    rr += lpc[j] * ac[i - j];
                }
                lpc[i] = r = -((rr += ac[i + 1]) / error);
                for (int j = 0; j < i + 1 >> 1; ++j) {
                    float tmp1 = lpc[j];
                    float tmp2 = lpc[i - 1 - j];
                    lpc[j] = tmp1 + r * tmp2;
                    lpc[i - 1 - j] = tmp2 + r * tmp1;
                }
                if ((error -= r * r * error) <= 0.001f * ac[0]) break;
            }
        }
    }

    private static void fir(float[] x, int xo, float[] num, float[] y, int n, int ord) {
        for (int i = 0; i < n; ++i) {
            float sum = x[xo + i];
            for (int j = 0; j < ord; ++j) {
                sum += num[ord - j - 1] * x[xo + i + j - ord];
            }
            y[i] = sum;
        }
    }

    private static void iir(float[] x, int xo, float[] den, int n, int ord, float[] mem) {
        for (int i = 0; i < n; ++i) {
            int j;
            float sum = x[xo + i];
            for (j = 0; j < ord; ++j) {
                sum -= den[j] * mem[j];
            }
            for (j = ord - 1; j >= 1; --j) {
                mem[j] = mem[j - 1];
            }
            mem[0] = sum;
            x[xo + i] = sum;
        }
    }
}

