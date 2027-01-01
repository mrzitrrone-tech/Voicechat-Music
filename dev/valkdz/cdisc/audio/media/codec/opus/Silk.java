/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media.codec.opus;

import dev.valkdz.cdisc.audio.media.codec.opus.RangeDecoder;
import dev.valkdz.cdisc.audio.media.codec.opus.SilkTables;

final class Silk {
    static final int MAX_LPC_ORDER = 16;
    static final int MIN_LPC_ORDER = 10;
    static final int LTP_ORDER = 5;
    static final int MAX_NB_SUBFR = 4;
    static final int MAX_FRAME_LENGTH = 320;
    static final int MAX_SUB_FRAME_LENGTH = 80;
    static final int SHELL_CODEC_FRAME_LENGTH = 16;
    static final int LOG2_SHELL_CODEC_FRAME_LENGTH = 4;
    static final int SILK_MAX_PULSES = 16;
    static final int N_RATE_LEVELS = 10;
    static final int MAX_NB_SHELL_BLOCKS = 20;
    static final int TYPE_NO_VOICE_ACTIVITY = 0;
    static final int TYPE_UNVOICED = 1;
    static final int TYPE_VOICED = 2;
    static final int CODE_INDEPENDENTLY = 0;
    static final int CODE_INDEPENDENTLY_NO_LTP_SCALING = 1;
    static final int CODE_CONDITIONALLY = 2;
    static final int NLSF_QUANT_MAX_AMPLITUDE = 4;
    static final int N_LEVELS_QGAIN = 64;
    static final int MIN_DELTA_GAIN_QUANT = -4;
    static final int MAX_DELTA_GAIN_QUANT = 36;
    static final int QUANT_LEVEL_ADJUST_Q10 = 80;
    static final int BWE_AFTER_LOSS_Q16 = 63570;
    static final int STEREO_INTERP_LEN_MS = 8;
    static final int STEREO_QUANT_SUB_STEPS = 5;
    private static final int MAX_LPC_STABILIZE_ITERATIONS = 16;
    private static final int MIN_INV_GAIN_Q30 = Silk.fixConst(1.0E-4, 30);
    private static final int GAIN_OFFSET = 2090;
    private static final int GAIN_INV_SCALE_Q16 = 1907825;
    static final int[][] QUANTIZATION_OFFSETS_Q10 = new int[][]{{100, 240}, {32, 100}};
    static final NlsfCodebook NLSF_CB_NB_MB = new NlsfCodebook(32, 10, 0.18, SilkTables.NLSF_CB1_NB_MB_Q8, SilkTables.NLSF_CB1_WGHT_Q9, SilkTables.NLSF_CB1_I_CDF_NB_MB, SilkTables.NLSF_PRED_NB_MB_Q8, SilkTables.NLSF_CB2_SELECT_NB_MB, SilkTables.NLSF_CB2_I_CDF_NB_MB, SilkTables.NLSF_DELTA_MIN_NB_MB_Q15);
    static final NlsfCodebook NLSF_CB_WB = new NlsfCodebook(32, 16, 0.15, SilkTables.NLSF_CB1_WB_Q8, SilkTables.NLSF_CB1_WB_WGHT_Q9, SilkTables.NLSF_CB1_I_CDF_WB, SilkTables.NLSF_PRED_WB_Q8, SilkTables.NLSF_CB2_SELECT_WB, SilkTables.NLSF_CB2_I_CDF_WB, SilkTables.NLSF_DELTA_MIN_WB_Q15);
    private static final int[] ORDERING16 = new int[]{0, 15, 8, 7, 4, 11, 12, 3, 2, 13, 10, 5, 6, 9, 14, 1};
    private static final int[] ORDERING10 = new int[]{0, 9, 6, 3, 4, 5, 8, 1, 2, 7};
    private static final int QA = 16;
    private static final int A_LIMIT = Silk.fixConst(0.99975, 24);

    private Silk() {
    }

    static int fixConst(double c, int q) {
        return (int)(c * (double)(1L << q) + 0.5);
    }

    static int smulwb(int a, int b) {
        return (int)((long)a * (long)((short)b) >> 16);
    }

    static int smlawb(int a, int b, int c) {
        return a + (int)((long)b * (long)((short)c) >> 16);
    }

    static int smulww(int a, int b) {
        return (int)((long)a * (long)b >> 16);
    }

    static int smlaww(int a, int b, int c) {
        return a + (int)((long)b * (long)c >> 16);
    }

    static int smulbb(int a, int b) {
        return (short)a * (short)b;
    }

    static int smlabb(int a, int b, int c) {
        return a + (short)b * (short)c;
    }

    static int smmul(int a, int b) {
        return (int)((long)a * (long)b >> 32);
    }

    static int rshiftRound(int a, int shift) {
        return shift == 1 ? (a >> 1) + (a & 1) : (a >> shift - 1) + 1 >> 1;
    }

    static long rshiftRound64(long a, int shift) {
        return shift == 1 ? (a >> 1) + (a & 1L) : (a >> shift - 1) + 1L >> 1;
    }

    static int sat16(int a) {
        return a > Short.MAX_VALUE ? Short.MAX_VALUE : Math.max(a, Short.MIN_VALUE);
    }

    static int addSat32(int a, int b) {
        long sum = (long)a + (long)b;
        return sum > Integer.MAX_VALUE ? Integer.MAX_VALUE : (sum < Integer.MIN_VALUE ? Integer.MIN_VALUE : (int)sum);
    }

    static int subSat32(int a, int b) {
        long diff = (long)a - (long)b;
        return diff > Integer.MAX_VALUE ? Integer.MAX_VALUE : (diff < Integer.MIN_VALUE ? Integer.MIN_VALUE : (int)diff);
    }

    static int limit(int a, int l1, int l2) {
        return l1 > l2 ? (a > l1 ? l1 : Math.max(a, l2)) : (a > l2 ? l2 : Math.max(a, l1));
    }

    static int lshiftSat32(int a, int shift) {
        return Silk.limit(a, Integer.MIN_VALUE >> shift, Integer.MAX_VALUE >> shift) << shift;
    }

    static int clz32(int in) {
        return in == 0 ? 32 : Integer.numberOfLeadingZeros(in);
    }

    static int div32varQ(int a32, int b32, int qres) {
        int aHeadrm = Silk.clz32(Math.abs(a32)) - 1;
        int aNrm = a32 << aHeadrm;
        int bHeadrm = Silk.clz32(Math.abs(b32)) - 1;
        int bNrm = b32 << bHeadrm;
        int bInv = 0x1FFFFFFF / (bNrm >> 16);
        int result = Silk.smulwb(aNrm, bInv);
        aNrm -= Silk.smmul(bNrm, result) << 3;
        result = Silk.smlawb(result, aNrm, bInv);
        int lshift = 29 + aHeadrm - bHeadrm - qres;
        if (lshift < 0) {
            return Silk.lshiftSat32(result, -lshift);
        }
        return lshift < 32 ? result >> lshift : 0;
    }

    static int inverse32varQ(int b32, int qres) {
        int bHeadrm = Silk.clz32(Math.abs(b32)) - 1;
        int bNrm = b32 << bHeadrm;
        int bInv = 0x1FFFFFFF / (bNrm >> 16);
        int result = bInv << 16;
        int errQ32 = 0x20000000 - Silk.smulwb(bNrm, bInv) << 3;
        result = Silk.smlaww(result, errQ32, bInv);
        int lshift = 61 - bHeadrm - qres;
        if (lshift <= 0) {
            return Silk.lshiftSat32(result, -lshift);
        }
        return lshift < 32 ? result >> lshift : 0;
    }

    static int log2lin(int inLogQ7) {
        if (inLogQ7 < 0) {
            return 0;
        }
        if (inLogQ7 >= 3967) {
            return Integer.MAX_VALUE;
        }
        int out = 1 << (inLogQ7 >> 7);
        int fracQ7 = inLogQ7 & 0x7F;
        out = inLogQ7 < 2048 ? (out += out * Silk.smlawb(fracQ7, Silk.smulbb(fracQ7, 128 - fracQ7), -174) >> 7) : (out += (out >> 7) * Silk.smlawb(fracQ7, Silk.smulbb(fracQ7, 128 - fracQ7), -174));
        return out;
    }

    static int gainsDequant(int[] gainQ16, int[] ind, int prevInd, boolean conditional, int nbSubfr) {
        for (int k = 0; k < nbSubfr; ++k) {
            int threshold;
            int indTmp;
            prevInd = k == 0 && !conditional ? Math.max(ind[k], prevInd - 16) : ((indTmp = ind[k] + -4) > (threshold = 8 + prevInd) ? (prevInd += (indTmp << 1) - threshold) : (prevInd += indTmp));
            prevInd = Silk.limit(prevInd, 0, 63);
            gainQ16[k] = Silk.log2lin(Math.min(Silk.smulwb(1907825, prevInd) + 2090, 3967));
        }
        return prevInd;
    }

    static void nlsfUnpack(int[] ecIx, int[] predQ8, NlsfCodebook cb, int cb1Index) {
        int sel = cb1Index * cb.order / 2;
        for (int i = 0; i < cb.order; i += 2) {
            int entry = cb.ecSel[sel++];
            ecIx[i] = Silk.smulbb(entry >> 1 & 7, 9);
            predQ8[i] = cb.predQ8[i + (entry & 1) * (cb.order - 1)];
            ecIx[i + 1] = Silk.smulbb(entry >> 5 & 7, 9);
            predQ8[i + 1] = cb.predQ8[i + (entry >> 4 & 1) * (cb.order - 1) + 1];
        }
    }

    static void nlsfDecode(int[] nlsfQ15, int[] indices, NlsfCodebook cb) {
        int[] predQ8 = new int[16];
        int[] ecIx = new int[16];
        int[] resQ10 = new int[16];
        Silk.nlsfUnpack(ecIx, predQ8, cb, indices[0]);
        int outQ10 = 0;
        int adj = Silk.fixConst(0.1, 10);
        for (int i = cb.order - 1; i >= 0; --i) {
            int predQ10 = Silk.smulbb(outQ10, predQ8[i]) >> 8;
            outQ10 = indices[i + 1] << 10;
            if (outQ10 > 0) {
                outQ10 = (short)(outQ10 - adj);
            } else if (outQ10 < 0) {
                outQ10 = (short)(outQ10 + adj);
            }
            outQ10 = Silk.smlawb(predQ10, outQ10, cb.quantStepSizeQ16);
            resQ10[i] = (short)outQ10;
        }
        int base = indices[0] * cb.order;
        for (int i = 0; i < cb.order; ++i) {
            int tmp = (resQ10[i] << 14) / cb.cb1WghtQ9[base + i] + ((short)cb.cb1NlsfQ8[base + i] << 7);
            nlsfQ15[i] = Silk.limit(tmp, 0, Short.MAX_VALUE);
        }
        Silk.nlsfStabilize(nlsfQ15, cb.deltaMinQ15, cb.order);
    }

    static void nlsfStabilize(int[] nlsf, int[] deltaMin, int l) {
        int i;
        for (int loops = 0; loops < 20; ++loops) {
            int minDiff = nlsf[0] - deltaMin[0];
            int idx = 0;
            for (int i2 = 1; i2 <= l - 1; ++i2) {
                int diff = nlsf[i2] - (nlsf[i2 - 1] + deltaMin[i2]);
                if (diff >= minDiff) continue;
                minDiff = diff;
                idx = i2;
            }
            int diff = 32768 - (nlsf[l - 1] + deltaMin[l]);
            if (diff < minDiff) {
                minDiff = diff;
                idx = l;
            }
            if (minDiff >= 0) {
                return;
            }
            if (idx == 0) {
                nlsf[0] = deltaMin[0];
                continue;
            }
            if (idx == l) {
                nlsf[l - 1] = 32768 - deltaMin[l];
                continue;
            }
            int minCenter = 0;
            for (int k = 0; k < idx; ++k) {
                minCenter += deltaMin[k];
            }
            minCenter += deltaMin[idx] >> 1;
            int maxCenter = 32768;
            for (int k = l; k > idx; --k) {
                maxCenter -= deltaMin[k];
            }
            short center = (short)Silk.limit(Silk.rshiftRound(nlsf[idx - 1] + nlsf[idx], 1), minCenter, maxCenter -= deltaMin[idx] >> 1);
            nlsf[idx - 1] = (short)(center - (deltaMin[idx] >> 1));
            nlsf[idx] = (short)(nlsf[idx - 1] + deltaMin[idx]);
        }
        for (i = 1; i < l; ++i) {
            int value = nlsf[i];
            for (int j = i - 1; j >= 0 && value < nlsf[j]; --j) {
                nlsf[j + 1] = nlsf[j];
            }
            nlsf[j + 1] = value;
        }
        nlsf[0] = Math.max(nlsf[0], deltaMin[0]);
        for (i = 1; i < l; ++i) {
            nlsf[i] = Math.max(nlsf[i], (short)Silk.sat16(nlsf[i - 1] + deltaMin[i]));
        }
        nlsf[l - 1] = Math.min(nlsf[l - 1], 32768 - deltaMin[l]);
        for (i = l - 2; i >= 0; --i) {
            nlsf[i] = Math.min(nlsf[i], nlsf[i + 1] - deltaMin[i + 1]);
        }
    }

    private static void findPoly(int[] out, int[] cLsf, int off, int dd) {
        out[0] = 65536;
        out[1] = -cLsf[off];
        for (int k = 1; k < dd; ++k) {
            int ftmp = cLsf[off + 2 * k];
            out[k + 1] = (out[k - 1] << 1) - (int)Silk.rshiftRound64((long)ftmp * (long)out[k], 16);
            for (int n = k; n > 1; --n) {
                int n2 = n;
                out[n2] = out[n2] + (out[n - 2] - (int)Silk.rshiftRound64((long)ftmp * (long)out[n - 1], 16));
            }
            out[1] = out[1] - ftmp;
        }
    }

    static void nlsf2a(int[] aQ12, int[] nlsf, int d) {
        int[] ordering = d == 16 ? ORDERING16 : ORDERING10;
        int[] cosLsf = new int[16];
        int[] p = new int[9];
        int[] q = new int[9];
        int[] a32 = new int[16];
        for (int k = 0; k < d; ++k) {
            int fInt = nlsf[k] >> 8;
            int fFrac = nlsf[k] - (fInt << 8);
            int cosVal = SilkTables.LSFCOS_TAB_FIX_Q12[fInt];
            int delta = SilkTables.LSFCOS_TAB_FIX_Q12[fInt + 1] - cosVal;
            cosLsf[ordering[k]] = Silk.rshiftRound((cosVal << 8) + delta * fFrac, 4);
        }
        int dd = d >> 1;
        Silk.findPoly(p, cosLsf, 0, dd);
        Silk.findPoly(q, cosLsf, 1, dd);
        for (int k = 0; k < dd; ++k) {
            int ptmp = p[k + 1] + p[k];
            int qtmp = q[k + 1] - q[k];
            a32[k] = -qtmp - ptmp;
            a32[d - k - 1] = qtmp - ptmp;
        }
        Silk.lpcFit(aQ12, a32, 12, 17, d);
        for (int i = 0; Silk.lpcInversePredGain(aQ12, d) == 0 && i < 16; ++i) {
            Silk.bwexpander32(a32, d, 65536 - (2 << i));
            for (int k = 0; k < d; ++k) {
                aQ12[k] = (short)Silk.rshiftRound(a32[k], 5);
            }
        }
    }

    static void lpcFit(int[] aOut, int[] aIn, int qout, int qin, int d) {
        int i;
        int idx = 0;
        for (i = 0; i < 10; ++i) {
            int maxabs = 0;
            for (int k = 0; k < d; ++k) {
                int absval = Math.abs(aIn[k]);
                if (absval <= maxabs) continue;
                maxabs = absval;
                idx = k;
            }
            if ((maxabs = Silk.rshiftRound(maxabs, qin - qout)) <= Short.MAX_VALUE) break;
            maxabs = Math.min(maxabs, 163838);
            int chirp = Silk.fixConst(0.999, 16) - (maxabs - Short.MAX_VALUE << 14) / (maxabs * (idx + 1) >> 2);
            Silk.bwexpander32(aIn, d, chirp);
        }
        if (i == 10) {
            for (k = 0; k < d; ++k) {
                aOut[k] = (short)Silk.sat16(Silk.rshiftRound(aIn[k], qin - qout));
                aIn[k] = aOut[k] << qin - qout;
            }
        } else {
            for (k = 0; k < d; ++k) {
                aOut[k] = (short)Silk.rshiftRound(aIn[k], qin - qout);
            }
        }
    }

    static void bwexpander(int[] ar, int d, int chirpQ16) {
        int chirpMinusOne = chirpQ16 - 65536;
        for (int i = 0; i < d - 1; ++i) {
            ar[i] = (short)Silk.rshiftRound(chirpQ16 * ar[i], 16);
            chirpQ16 += Silk.rshiftRound(chirpQ16 * chirpMinusOne, 16);
        }
        ar[d - 1] = (short)Silk.rshiftRound(chirpQ16 * ar[d - 1], 16);
    }

    static void bwexpander32(int[] ar, int d, int chirpQ16) {
        int chirpMinusOne = chirpQ16 - 65536;
        for (int i = 0; i < d - 1; ++i) {
            ar[i] = Silk.smulww(chirpQ16, ar[i]);
            chirpQ16 += Silk.rshiftRound(chirpQ16 * chirpMinusOne, 16);
        }
        ar[d - 1] = Silk.smulww(chirpQ16, ar[d - 1]);
    }

    static int lpcInversePredGain(int[] aQ12, int order) {
        int rcMult1;
        int rc;
        int k;
        int[] a = new int[16];
        int dcResp = 0;
        for (int k2 = 0; k2 < order; ++k2) {
            dcResp += aQ12[k2];
            a[k2] = aQ12[k2] << 12;
        }
        if (dcResp >= 4096) {
            return 0;
        }
        int invGain = 0x40000000;
        for (k = order - 1; k > 0; --k) {
            if (a[k] > A_LIMIT || a[k] < -A_LIMIT) {
                return 0;
            }
            rc = -(a[k] << 7);
            rcMult1 = 0x40000000 - Silk.smmul(rc, rc);
            if ((invGain = Silk.smmul(invGain, rcMult1) << 2) < MIN_INV_GAIN_Q30) {
                return 0;
            }
            int mult2Q = 32 - Silk.clz32(Math.abs(rcMult1));
            int rcMult2 = Silk.inverse32varQ(rcMult1, mult2Q + 30);
            for (int n = 0; n < k + 1 >> 1; ++n) {
                int tmp1 = a[n];
                int tmp2 = a[k - n - 1];
                long tmp64 = Silk.rshiftRound64((long)Silk.subSat32(tmp1, (int)Silk.rshiftRound64((long)tmp2 * (long)rc, 31)) * (long)rcMult2, mult2Q);
                if (tmp64 > Integer.MAX_VALUE || tmp64 < Integer.MIN_VALUE) {
                    return 0;
                }
                a[n] = (int)tmp64;
                tmp64 = Silk.rshiftRound64((long)Silk.subSat32(tmp2, (int)Silk.rshiftRound64((long)tmp1 * (long)rc, 31)) * (long)rcMult2, mult2Q);
                if (tmp64 > Integer.MAX_VALUE || tmp64 < Integer.MIN_VALUE) {
                    return 0;
                }
                a[k - n - 1] = (int)tmp64;
            }
        }
        if (a[k] > A_LIMIT || a[k] < -A_LIMIT) {
            return 0;
        }
        rc = -(a[0] << 7);
        rcMult1 = 0x40000000 - Silk.smmul(rc, rc);
        if ((invGain = Silk.smmul(invGain, rcMult1) << 2) < MIN_INV_GAIN_Q30) {
            return 0;
        }
        return invGain;
    }

    static void lpcAnalysisFilter(int[] out, int outOff, int[] in, int inOff, int[] b, int len, int d) {
        for (int ix = d; ix < len; ++ix) {
            int p = inOff + ix - 1;
            int acc = Silk.smulbb(in[p], b[0]);
            for (int j = 1; j < d; ++j) {
                acc += (short)in[p - j] * (short)b[j];
            }
            acc = (in[p + 1] << 12) - acc;
            out[outOff + ix] = (short)Silk.sat16(Silk.rshiftRound(acc, 12));
        }
        for (int j = 0; j < d; ++j) {
            out[outOff + j] = 0;
        }
    }

    static void decodePitch(int lagIndex, int contourIndex, int[] pitchLags, int fsKHz, int nbSubfr) {
        int cbkSize;
        int[] cb;
        if (fsKHz == 8) {
            if (nbSubfr == 4) {
                cb = SilkTables.CB_LAGS_STAGE2;
                cbkSize = 11;
            } else {
                cb = SilkTables.CB_LAGS_STAGE2_10_MS;
                cbkSize = 3;
            }
        } else if (nbSubfr == 4) {
            cb = SilkTables.CB_LAGS_STAGE3;
            cbkSize = 34;
        } else {
            cb = SilkTables.CB_LAGS_STAGE3_10_MS;
            cbkSize = 12;
        }
        int minLag = Silk.smulbb(2, fsKHz);
        int maxLag = Silk.smulbb(18, fsKHz);
        int lag = minLag + lagIndex;
        for (int k = 0; k < nbSubfr; ++k) {
            pitchLags[k] = Silk.limit(lag + cb[k * cbkSize + contourIndex], minLag, maxLag);
        }
    }

    static void stereoDecodePred(RangeDecoder dec, int[] predQ13) {
        int[][] ix = new int[2][3];
        int n = dec.icdf(SilkTables.STEREO_PRED_JOINT_I_CDF, 8);
        ix[0][2] = n / 5;
        ix[1][2] = n - 5 * ix[0][2];
        for (n = 0; n < 2; ++n) {
            ix[n][0] = dec.icdf(SilkTables.UNIFORM3_I_CDF, 8);
            ix[n][1] = dec.icdf(SilkTables.UNIFORM5_I_CDF, 8);
        }
        for (n = 0; n < 2; ++n) {
            int[] nArray = ix[n];
            nArray[0] = nArray[0] + 3 * ix[n][2];
            int low = SilkTables.STEREO_PRED_QUANT_Q13[ix[n][0]];
            int step = Silk.smulwb(SilkTables.STEREO_PRED_QUANT_Q13[ix[n][0] + 1] - low, Silk.fixConst(0.1, 16));
            predQ13[n] = Silk.smlabb(low, step, 2 * ix[n][1] + 1);
        }
        predQ13[0] = predQ13[0] - predQ13[1];
    }

    static void shellDecoder(int[] pulses0, int off, RangeDecoder dec, int pulses4) {
        int[] p3 = new int[2];
        int[] p2 = new int[4];
        int[] p1 = new int[8];
        Silk.split(p3, 0, dec, pulses4, SilkTables.SHELL_CODE_TABLE3);
        Silk.split(p2, 0, dec, p3[0], SilkTables.SHELL_CODE_TABLE2);
        Silk.split(p1, 0, dec, p2[0], SilkTables.SHELL_CODE_TABLE1);
        Silk.split(pulses0, off, dec, p1[0], SilkTables.SHELL_CODE_TABLE0);
        Silk.split(pulses0, off + 2, dec, p1[1], SilkTables.SHELL_CODE_TABLE0);
        Silk.split(p1, 2, dec, p2[1], SilkTables.SHELL_CODE_TABLE1);
        Silk.split(pulses0, off + 4, dec, p1[2], SilkTables.SHELL_CODE_TABLE0);
        Silk.split(pulses0, off + 6, dec, p1[3], SilkTables.SHELL_CODE_TABLE0);
        Silk.split(p2, 2, dec, p3[1], SilkTables.SHELL_CODE_TABLE2);
        Silk.split(p1, 4, dec, p2[2], SilkTables.SHELL_CODE_TABLE1);
        Silk.split(pulses0, off + 8, dec, p1[4], SilkTables.SHELL_CODE_TABLE0);
        Silk.split(pulses0, off + 10, dec, p1[5], SilkTables.SHELL_CODE_TABLE0);
        Silk.split(p1, 6, dec, p2[3], SilkTables.SHELL_CODE_TABLE1);
        Silk.split(pulses0, off + 12, dec, p1[6], SilkTables.SHELL_CODE_TABLE0);
        Silk.split(pulses0, off + 14, dec, p1[7], SilkTables.SHELL_CODE_TABLE0);
    }

    private static void split(int[] child, int at, RangeDecoder dec, int p, int[] table) {
        if (p > 0) {
            child[at] = dec.icdf(table, SilkTables.SHELL_CODE_TABLE_OFFSETS[p], 8);
            child[at + 1] = p - child[at];
        } else {
            child[at] = 0;
            child[at + 1] = 0;
        }
    }

    static void decodePulses(RangeDecoder dec, int[] pulses, int signalType, int quantOffsetType, int frameLength) {
        int i;
        int[] sumPulses = new int[20];
        int[] nLshifts = new int[20];
        int rateLevel = dec.icdf(SilkTables.RATE_LEVELS_I_CDF, (signalType >> 1) * 9, 8);
        int iter = frameLength >> 4;
        if (iter * 16 < frameLength) {
            ++iter;
        }
        int cdf = rateLevel * 18;
        for (i = 0; i < iter; ++i) {
            nLshifts[i] = 0;
            sumPulses[i] = dec.icdf(SilkTables.PULSES_PER_BLOCK_I_CDF, cdf, 8);
            while (sumPulses[i] == 17) {
                int n = i;
                nLshifts[n] = nLshifts[n] + 1;
                sumPulses[i] = dec.icdf(SilkTables.PULSES_PER_BLOCK_I_CDF, 162 + (nLshifts[i] == 10 ? 1 : 0), 8);
            }
        }
        for (i = 0; i < iter; ++i) {
            int off = i * 16;
            if (sumPulses[i] > 0) {
                Silk.shellDecoder(pulses, off, dec, sumPulses[i]);
                continue;
            }
            for (int k = 0; k < 16; ++k) {
                pulses[off + k] = 0;
            }
        }
        for (i = 0; i < iter; ++i) {
            if (nLshifts[i] <= 0) continue;
            int nls = nLshifts[i];
            int off = i * 16;
            for (int k = 0; k < 16; ++k) {
                int absQ = pulses[off + k];
                for (int j = 0; j < nls; ++j) {
                    absQ <<= 1;
                    absQ += dec.icdf(SilkTables.LSB_I_CDF, 8);
                }
                pulses[off + k] = absQ;
            }
            int n = i;
            sumPulses[n] = sumPulses[n] | nls << 5;
        }
        int[] icdf = new int[2];
        int signOff = Silk.smulbb(7, quantOffsetType + (signalType << 1));
        int length = frameLength + 8 >> 4;
        int q = 0;
        for (int i2 = 0; i2 < length; ++i2) {
            int p = sumPulses[i2];
            if (p > 0) {
                icdf[0] = SilkTables.SIGN_I_CDF[signOff + Math.min(p & 0x1F, 6)];
                for (int j = 0; j < 16; ++j) {
                    if (pulses[q + j] <= 0) continue;
                    int n = q + j;
                    pulses[n] = pulses[n] * ((dec.icdf(icdf, 8) << 1) - 1);
                }
            }
            q += 16;
        }
    }

    static final class NlsfCodebook {
        final int nVectors;
        final int order;
        final int quantStepSizeQ16;
        final int[] cb1NlsfQ8;
        final int[] cb1WghtQ9;
        final int[] cb1Icdf;
        final int[] predQ8;
        final int[] ecSel;
        final int[] ecIcdf;
        final int[] deltaMinQ15;

        NlsfCodebook(int nVectors, int order, double step, int[] cb1, int[] wght, int[] cb1Icdf, int[] pred, int[] ecSel, int[] ecIcdf, int[] deltaMin) {
            this.nVectors = nVectors;
            this.order = order;
            this.quantStepSizeQ16 = Silk.fixConst(step, 16);
            this.cb1NlsfQ8 = cb1;
            this.cb1WghtQ9 = wght;
            this.cb1Icdf = cb1Icdf;
            this.predQ8 = pred;
            this.ecSel = ecSel;
            this.ecIcdf = ecIcdf;
            this.deltaMinQ15 = deltaMin;
        }
    }
}

