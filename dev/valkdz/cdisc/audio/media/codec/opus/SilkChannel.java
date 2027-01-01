/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media.codec.opus;

import dev.valkdz.cdisc.audio.media.codec.opus.RangeDecoder;
import dev.valkdz.cdisc.audio.media.codec.opus.Silk;
import dev.valkdz.cdisc.audio.media.codec.opus.SilkTables;
import java.util.Arrays;

final class SilkChannel {
    private static final int[][] LTP_VQ = new int[][]{SilkTables.LTP_GAIN_VQ_0, SilkTables.LTP_GAIN_VQ_1, SilkTables.LTP_GAIN_VQ_2};
    private static final int[][] LTP_GAIN_ICDF = new int[][]{SilkTables.LTP_GAIN_I_CDF_0, SilkTables.LTP_GAIN_I_CDF_1, SilkTables.LTP_GAIN_I_CDF_2};
    int prevGainQ16;
    final int[] excQ14 = new int[320];
    final int[] sLpcQ14Buf = new int[16];
    final int[] outBuf = new int[480];
    int lagPrev;
    int lastGainIndex;
    int fsKHz;
    int fsApiHz;
    int nbSubfr;
    int frameLength;
    int subfrLength;
    int ltpMemLength;
    int lpcOrder;
    final int[] prevNlsfQ15 = new int[16];
    boolean firstFrameAfterReset;
    int[] pitchLagLowBitsIcdf;
    int[] pitchContourIcdf;
    int nFramesDecoded;
    int nFramesPerPacket;
    int ecPrevSignalType;
    int ecPrevLagIndex;
    final int[] vadFlags = new int[3];
    int lbrrFlag;
    final int[] lbrrFlags = new int[3];
    final Resampler resampler = new Resampler();
    Silk.NlsfCodebook nlsfCb;
    int lossCnt;
    int prevSignalType;
    final int[] gainsIndices = new int[4];
    final int[] ltpIndex = new int[4];
    final int[] nlsfIndices = new int[17];
    int lagIndex;
    int contourIndex;
    int signalType;
    int quantOffsetType;
    int nlsfInterpCoefQ2;
    int perIndex;
    int ltpScaleIndex;
    int seed;
    private final int[] pitchL = new int[4];
    private final int[] gainsQ16 = new int[4];
    private final int[][] predCoefQ12 = new int[2][16];
    private final int[] ltpCoefQ14 = new int[20];
    private int ltpScaleQ14;

    SilkChannel() {
    }

    void reset() {
        this.prevGainQ16 = 65536;
        Arrays.fill(this.excQ14, 0);
        Arrays.fill(this.sLpcQ14Buf, 0);
        Arrays.fill(this.outBuf, 0);
        this.lagPrev = 0;
        this.lastGainIndex = 0;
        this.fsKHz = 0;
        this.fsApiHz = 0;
        this.nbSubfr = 0;
        this.frameLength = 0;
        this.subfrLength = 0;
        this.ltpMemLength = 0;
        this.lpcOrder = 0;
        Arrays.fill(this.prevNlsfQ15, 0);
        this.firstFrameAfterReset = true;
        this.nFramesDecoded = 0;
        this.nFramesPerPacket = 0;
        this.ecPrevSignalType = 0;
        this.ecPrevLagIndex = 0;
        Arrays.fill(this.vadFlags, 0);
        this.lbrrFlag = 0;
        Arrays.fill(this.lbrrFlags, 0);
        this.resampler.clear();
        this.lossCnt = 0;
        this.prevSignalType = 0;
    }

    void setFs(int fs, int fsApi) {
        this.subfrLength = Silk.smulbb(5, fs);
        int length = Silk.smulbb(this.nbSubfr, this.subfrLength);
        if (this.fsKHz != fs || this.fsApiHz != fsApi) {
            this.resampler.init(Silk.smulbb(fs, 1000), fsApi);
            this.fsApiHz = fsApi;
        }
        if (this.fsKHz != fs || length != this.frameLength) {
            if (fs == 8) {
                this.pitchContourIcdf = this.nbSubfr == 4 ? SilkTables.PITCH_CONTOUR_NB_I_CDF : SilkTables.PITCH_CONTOUR_10_MS_NB_I_CDF;
            } else {
                int[] nArray = this.pitchContourIcdf = this.nbSubfr == 4 ? SilkTables.PITCH_CONTOUR_I_CDF : SilkTables.PITCH_CONTOUR_10_MS_I_CDF;
            }
            if (this.fsKHz != fs) {
                this.ltpMemLength = Silk.smulbb(20, fs);
                if (fs == 8 || fs == 12) {
                    this.lpcOrder = 10;
                    this.nlsfCb = Silk.NLSF_CB_NB_MB;
                } else {
                    this.lpcOrder = 16;
                    this.nlsfCb = Silk.NLSF_CB_WB;
                }
                this.pitchLagLowBitsIcdf = fs == 16 ? SilkTables.UNIFORM8_I_CDF : (fs == 12 ? SilkTables.UNIFORM6_I_CDF : SilkTables.UNIFORM4_I_CDF);
                this.firstFrameAfterReset = true;
                this.lagPrev = 100;
                this.lastGainIndex = 10;
                this.prevSignalType = 0;
                Arrays.fill(this.outBuf, 0);
                Arrays.fill(this.sLpcQ14Buf, 0);
            }
            this.fsKHz = fs;
            this.frameLength = length;
        }
    }

    void decodeIndices(RangeDecoder dec, int frameIndex, boolean decodeLbrr, int condCoding) {
        int ix = decodeLbrr || this.vadFlags[frameIndex] != 0 ? dec.icdf(SilkTables.TYPE_OFFSET_VAD_I_CDF, 8) + 2 : dec.icdf(SilkTables.TYPE_OFFSET_NO_VAD_I_CDF, 8);
        this.signalType = ix >> 1;
        this.quantOffsetType = ix & 1;
        if (condCoding == 2) {
            this.gainsIndices[0] = dec.icdf(SilkTables.DELTA_GAIN_I_CDF, 8);
        } else {
            this.gainsIndices[0] = (byte)(dec.icdf(SilkTables.GAIN_I_CDF, this.signalType * 8, 8) << 3);
            this.gainsIndices[0] = (byte)(this.gainsIndices[0] + dec.icdf(SilkTables.UNIFORM8_I_CDF, 8));
        }
        for (int i = 1; i < this.nbSubfr; ++i) {
            this.gainsIndices[i] = dec.icdf(SilkTables.DELTA_GAIN_I_CDF, 8);
        }
        this.nlsfIndices[0] = dec.icdf(this.nlsfCb.cb1Icdf, (this.signalType >> 1) * this.nlsfCb.nVectors, 8);
        int[] ecIx = new int[16];
        int[] predQ8 = new int[16];
        Silk.nlsfUnpack(ecIx, predQ8, this.nlsfCb, this.nlsfIndices[0]);
        for (int i = 0; i < this.nlsfCb.order; ++i) {
            ix = dec.icdf(this.nlsfCb.ecIcdf, ecIx[i], 8);
            if (ix == 0) {
                ix -= dec.icdf(SilkTables.NLSF_EXT_I_CDF, 8);
            } else if (ix == 8) {
                ix += dec.icdf(SilkTables.NLSF_EXT_I_CDF, 8);
            }
            this.nlsfIndices[i + 1] = ix - 4;
        }
        int n = this.nlsfInterpCoefQ2 = this.nbSubfr == 4 ? dec.icdf(SilkTables.NLSF_INTERPOLATION_FACTOR_I_CDF, 8) : 4;
        if (this.signalType == 2) {
            int delta;
            boolean absolute = true;
            if (condCoding == 2 && this.ecPrevSignalType == 2 && (delta = dec.icdf(SilkTables.PITCH_DELTA_I_CDF, 8)) > 0) {
                this.lagIndex = (short)(this.ecPrevLagIndex + (delta -= 9));
                absolute = false;
            }
            if (absolute) {
                this.lagIndex = (short)(dec.icdf(SilkTables.PITCH_LAG_I_CDF, 8) * (this.fsKHz >> 1));
                this.lagIndex = (short)(this.lagIndex + dec.icdf(this.pitchLagLowBitsIcdf, 8));
            }
            this.ecPrevLagIndex = this.lagIndex;
            this.contourIndex = dec.icdf(this.pitchContourIcdf, 8);
            this.perIndex = dec.icdf(SilkTables.LTP_PER_INDEX_I_CDF, 8);
            for (int k = 0; k < this.nbSubfr; ++k) {
                this.ltpIndex[k] = dec.icdf(LTP_GAIN_ICDF[this.perIndex], 8);
            }
            this.ltpScaleIndex = condCoding == 0 ? dec.icdf(SilkTables.LTPSCALE_I_CDF, 8) : 0;
        }
        this.ecPrevSignalType = this.signalType;
        this.seed = dec.icdf(SilkTables.UNIFORM4_I_CDF, 8);
    }

    int decodeFrame(RangeDecoder dec, int[] out, int outOff, int lostFlag, int condCoding) {
        int l = this.frameLength;
        this.ltpScaleQ14 = 0;
        if (lostFlag == 0 || lostFlag == 2 && this.lbrrFlags[this.nFramesDecoded] == 1) {
            int[] pulses = new int[l + 16 - 1 & 0xFFFFFFF0];
            this.decodeIndices(dec, this.nFramesDecoded, lostFlag != 0, condCoding);
            Silk.decodePulses(dec, pulses, this.signalType, this.quantOffsetType, this.frameLength);
            this.decodeParameters(condCoding);
            this.decodeCore(out, outOff, pulses);
            int mvLen = this.ltpMemLength - this.frameLength;
            System.arraycopy(this.outBuf, this.frameLength, this.outBuf, 0, mvLen);
            System.arraycopy(out, outOff, this.outBuf, mvLen, this.frameLength);
            this.lossCnt = 0;
            this.prevSignalType = this.signalType;
            this.firstFrameAfterReset = false;
        } else {
            Arrays.fill(out, outOff, outOff + l, 0);
            for (int k = 0; k < this.nbSubfr; ++k) {
                this.pitchL[k] = this.lagPrev;
            }
            int mvLen = this.ltpMemLength - this.frameLength;
            System.arraycopy(this.outBuf, this.frameLength, this.outBuf, 0, mvLen);
            System.arraycopy(out, outOff, this.outBuf, mvLen, this.frameLength);
            ++this.lossCnt;
        }
        this.lagPrev = this.pitchL[this.nbSubfr - 1];
        return l;
    }

    private void decodeParameters(int condCoding) {
        int[] nlsfQ15 = new int[16];
        int[] nlsf0Q15 = new int[16];
        this.lastGainIndex = Silk.gainsDequant(this.gainsQ16, this.gainsIndices, this.lastGainIndex, condCoding == 2, this.nbSubfr);
        Silk.nlsfDecode(nlsfQ15, this.nlsfIndices, this.nlsfCb);
        Silk.nlsf2a(this.predCoefQ12[1], nlsfQ15, this.lpcOrder);
        if (this.firstFrameAfterReset) {
            this.nlsfInterpCoefQ2 = 4;
        }
        if (this.nlsfInterpCoefQ2 < 4) {
            for (int i = 0; i < this.lpcOrder; ++i) {
                nlsf0Q15[i] = (short)(this.prevNlsfQ15[i] + (this.nlsfInterpCoefQ2 * (nlsfQ15[i] - this.prevNlsfQ15[i]) >> 2));
            }
            Silk.nlsf2a(this.predCoefQ12[0], nlsf0Q15, this.lpcOrder);
        } else {
            System.arraycopy(this.predCoefQ12[1], 0, this.predCoefQ12[0], 0, this.lpcOrder);
        }
        System.arraycopy(nlsfQ15, 0, this.prevNlsfQ15, 0, this.lpcOrder);
        if (this.lossCnt != 0) {
            Silk.bwexpander(this.predCoefQ12[0], this.lpcOrder, 63570);
            Silk.bwexpander(this.predCoefQ12[1], this.lpcOrder, 63570);
        }
        if (this.signalType == 2) {
            Silk.decodePitch(this.lagIndex, this.contourIndex, this.pitchL, this.fsKHz, this.nbSubfr);
            int[] cbk = LTP_VQ[this.perIndex];
            for (int k = 0; k < this.nbSubfr; ++k) {
                int ix = this.ltpIndex[k];
                for (int i = 0; i < 5; ++i) {
                    this.ltpCoefQ14[k * 5 + i] = (short)(cbk[ix * 5 + i] << 7);
                }
            }
            this.ltpScaleQ14 = SilkTables.LTPSCALES_TABLE_Q14[this.ltpScaleIndex];
        } else {
            Arrays.fill(this.pitchL, 0, this.nbSubfr, 0);
            Arrays.fill(this.ltpCoefQ14, 0, 5 * this.nbSubfr, 0);
            this.perIndex = 0;
            this.ltpScaleQ14 = 0;
        }
    }

    private void decodeCore(int[] xq, int xqOff, int[] pulses) {
        int[] sLtp = new int[this.ltpMemLength];
        int[] sLtpQ15 = new int[this.ltpMemLength + this.frameLength];
        int[] resQ14 = new int[this.subfrLength];
        int[] sLpcQ14 = new int[this.subfrLength + 16];
        int[] aTmp = new int[16];
        int offsetQ10 = Silk.QUANTIZATION_OFFSETS_Q10[this.signalType >> 1][this.quantOffsetType];
        boolean nlsfInterpolation = this.nlsfInterpCoefQ2 < 4;
        int randSeed = this.seed;
        for (int i = 0; i < this.frameLength; ++i) {
            randSeed = 907633515 + randSeed * 196314165;
            this.excQ14[i] = pulses[i] << 14;
            if (this.excQ14[i] > 0) {
                int n = i;
                this.excQ14[n] = this.excQ14[n] - 1280;
            } else if (this.excQ14[i] < 0) {
                int n = i;
                this.excQ14[n] = this.excQ14[n] + 1280;
            }
            int n = i;
            this.excQ14[n] = this.excQ14[n] + (offsetQ10 << 4);
            if (randSeed < 0) {
                this.excQ14[i] = -this.excQ14[i];
            }
            randSeed += pulses[i];
        }
        System.arraycopy(this.sLpcQ14Buf, 0, sLpcQ14, 0, 16);
        int pexc = 0;
        int pxq = xqOff;
        int sLtpBufIdx = this.ltpMemLength;
        int lag = 0;
        for (int k = 0; k < this.nbSubfr; ++k) {
            int resOff;
            int[] res;
            int i;
            int gainAdjQ16;
            int[] aQ12 = this.predCoefQ12[k >> 1];
            System.arraycopy(aQ12, 0, aTmp, 0, this.lpcOrder);
            int bOff = k * 5;
            int type = this.signalType;
            int gainQ10 = this.gainsQ16[k] >> 6;
            int invGainQ31 = Silk.inverse32varQ(this.gainsQ16[k], 47);
            if (this.gainsQ16[k] != this.prevGainQ16) {
                gainAdjQ16 = Silk.div32varQ(this.prevGainQ16, this.gainsQ16[k], 16);
                for (int i2 = 0; i2 < 16; ++i2) {
                    sLpcQ14[i2] = Silk.smulww(gainAdjQ16, sLpcQ14[i2]);
                }
            } else {
                gainAdjQ16 = 65536;
            }
            this.prevGainQ16 = this.gainsQ16[k];
            if (this.lossCnt != 0 && this.prevSignalType == 2 && this.signalType != 2 && k < 2) {
                Arrays.fill(this.ltpCoefQ14, bOff, bOff + 5, 0);
                this.ltpCoefQ14[bOff + 2] = Silk.fixConst(0.25, 14);
                type = 2;
                this.pitchL[k] = this.lagPrev;
            }
            if (type == 2) {
                int i3;
                lag = this.pitchL[k];
                if (k == 0 || k == 2 && nlsfInterpolation) {
                    int startIdx = this.ltpMemLength - lag - this.lpcOrder - 2;
                    if (k == 2) {
                        System.arraycopy(xq, xqOff, this.outBuf, this.ltpMemLength, 2 * this.subfrLength);
                    }
                    Silk.lpcAnalysisFilter(sLtp, startIdx, this.outBuf, startIdx + k * this.subfrLength, aQ12, this.ltpMemLength - startIdx, this.lpcOrder);
                    if (k == 0) {
                        invGainQ31 = Silk.smulwb(invGainQ31, this.ltpScaleQ14) << 2;
                    }
                    for (i3 = 0; i3 < lag + 2; ++i3) {
                        sLtpQ15[sLtpBufIdx - i3 - 1] = Silk.smulwb(invGainQ31, sLtp[this.ltpMemLength - i3 - 1]);
                    }
                } else if (gainAdjQ16 != 65536) {
                    for (i = 0; i < lag + 2; ++i) {
                        sLtpQ15[sLtpBufIdx - i - 1] = Silk.smulww(gainAdjQ16, sLtpQ15[sLtpBufIdx - i - 1]);
                    }
                }
                int predLag = sLtpBufIdx - lag + 2;
                for (i3 = 0; i3 < this.subfrLength; ++i3) {
                    int ltpPred = 2;
                    ltpPred = Silk.smlawb(ltpPred, sLtpQ15[predLag], this.ltpCoefQ14[bOff]);
                    ltpPred = Silk.smlawb(ltpPred, sLtpQ15[predLag - 1], this.ltpCoefQ14[bOff + 1]);
                    ltpPred = Silk.smlawb(ltpPred, sLtpQ15[predLag - 2], this.ltpCoefQ14[bOff + 2]);
                    ltpPred = Silk.smlawb(ltpPred, sLtpQ15[predLag - 3], this.ltpCoefQ14[bOff + 3]);
                    ltpPred = Silk.smlawb(ltpPred, sLtpQ15[predLag - 4], this.ltpCoefQ14[bOff + 4]);
                    ++predLag;
                    resQ14[i3] = this.excQ14[pexc + i3] + (ltpPred << 1);
                    sLtpQ15[sLtpBufIdx] = resQ14[i3] << 1;
                    ++sLtpBufIdx;
                }
                res = resQ14;
                resOff = 0;
            } else {
                res = this.excQ14;
                resOff = pexc;
            }
            for (i = 0; i < this.subfrLength; ++i) {
                int lpcPred = this.lpcOrder >> 1;
                for (int j = 0; j < this.lpcOrder; ++j) {
                    lpcPred = Silk.smlawb(lpcPred, sLpcQ14[16 + i - 1 - j], aTmp[j]);
                }
                sLpcQ14[16 + i] = Silk.addSat32(res[resOff + i], Silk.lshiftSat32(lpcPred, 4));
                xq[pxq + i] = (short)Silk.sat16(Silk.rshiftRound(Silk.smulww(sLpcQ14[16 + i], gainQ10), 8));
            }
            System.arraycopy(sLpcQ14, this.subfrLength, sLpcQ14, 0, 16);
            pexc += this.subfrLength;
            pxq += this.subfrLength;
        }
        System.arraycopy(sLpcQ14, 0, this.sLpcQ14Buf, 0, 16);
    }

    static final class Resampler {
        private static final int ORDER_FIR_12 = 8;
        private static final int[][] DELAY_MATRIX_DEC = new int[][]{{4, 0, 2, 0, 0}, {0, 9, 4, 7, 4}, {0, 3, 12, 7, 7}};
        final int[] sIir = new int[6];
        final int[] sFir = new int[8];
        final int[] delayBuf = new int[48];
        boolean copy;
        int batchSize;
        int invRatioQ16;
        int fsInKHz;
        int fsOutKHz;
        int inputDelay;

        Resampler() {
        }

        void clear() {
            Arrays.fill(this.sIir, 0);
            Arrays.fill(this.sFir, 0);
            Arrays.fill(this.delayBuf, 0);
            this.copy = false;
            this.batchSize = 0;
            this.invRatioQ16 = 0;
            this.fsInKHz = 0;
            this.fsOutKHz = 0;
            this.inputDelay = 0;
        }

        void copyFrom(Resampler other) {
            System.arraycopy(other.sIir, 0, this.sIir, 0, this.sIir.length);
            System.arraycopy(other.sFir, 0, this.sFir, 0, this.sFir.length);
            System.arraycopy(other.delayBuf, 0, this.delayBuf, 0, this.delayBuf.length);
            this.copy = other.copy;
            this.batchSize = other.batchSize;
            this.invRatioQ16 = other.invRatioQ16;
            this.fsInKHz = other.fsInKHz;
            this.fsOutKHz = other.fsOutKHz;
            this.inputDelay = other.inputDelay;
        }

        private static int rateId(int r) {
            return ((r >> 12) - (r > 16000 ? 1 : 0) >> (r > 24000 ? 1 : 0)) - 1;
        }

        void init(int fsIn, int fsOut) {
            this.clear();
            this.inputDelay = DELAY_MATRIX_DEC[Resampler.rateId(fsIn)][Resampler.rateId(fsOut)];
            this.fsInKHz = fsIn / 1000;
            this.fsOutKHz = fsOut / 1000;
            this.batchSize = this.fsInKHz * 10;
            int up2x = 0;
            if (fsOut > fsIn) {
                up2x = 1;
            } else {
                this.copy = true;
            }
            this.invRatioQ16 = (fsIn << 14 + up2x) / fsOut << 2;
            while (Silk.smulww(this.invRatioQ16, fsOut) < fsIn << up2x) {
                ++this.invRatioQ16;
            }
        }

        void process(int[] out, int outOff, int[] in, int inOff, int inLen) {
            int nSamples = this.fsInKHz - this.inputDelay;
            System.arraycopy(in, inOff, this.delayBuf, this.inputDelay, nSamples);
            if (this.copy) {
                System.arraycopy(this.delayBuf, 0, out, outOff, this.fsInKHz);
                System.arraycopy(in, inOff + nSamples, out, outOff + this.fsOutKHz, inLen - this.fsInKHz);
            } else {
                this.iirFir(out, outOff, this.delayBuf, 0, this.fsInKHz);
                this.iirFir(out, outOff + this.fsOutKHz, in, inOff + nSamples, inLen - this.fsInKHz);
            }
            System.arraycopy(in, inOff + inLen - this.inputDelay, this.delayBuf, 0, this.inputDelay);
        }

        private void iirFir(int[] out, int outOff, int[] in, int inOff, int inLen) {
            int nSamplesIn;
            int[] buf = new int[2 * this.batchSize + 8];
            System.arraycopy(this.sFir, 0, buf, 0, 8);
            int inc = this.invRatioQ16;
            while (true) {
                nSamplesIn = Math.min(inLen, this.batchSize);
                this.up2Hq(buf, 8, in, inOff, nSamplesIn);
                int maxIndex = nSamplesIn << 17;
                for (int index = 0; index < maxIndex; index += inc) {
                    int t = Silk.smulwb(index & 0xFFFF, 12);
                    int p = index >> 16;
                    int[] fir = SilkTables.RESAMPLER_FRAC_FIR_12;
                    int r = Silk.smulbb(buf[p], fir[t * 4]);
                    r = Silk.smlabb(r, buf[p + 1], fir[t * 4 + 1]);
                    r = Silk.smlabb(r, buf[p + 2], fir[t * 4 + 2]);
                    r = Silk.smlabb(r, buf[p + 3], fir[t * 4 + 3]);
                    r = Silk.smlabb(r, buf[p + 4], fir[(11 - t) * 4 + 3]);
                    r = Silk.smlabb(r, buf[p + 5], fir[(11 - t) * 4 + 2]);
                    r = Silk.smlabb(r, buf[p + 6], fir[(11 - t) * 4 + 1]);
                    r = Silk.smlabb(r, buf[p + 7], fir[(11 - t) * 4]);
                    out[outOff++] = (short)Silk.sat16(Silk.rshiftRound(r, 15));
                }
                inOff += nSamplesIn;
                if ((inLen -= nSamplesIn) <= 0) break;
                System.arraycopy(buf, nSamplesIn << 1, buf, 0, 8);
            }
            System.arraycopy(buf, nSamplesIn << 1, this.sFir, 0, 8);
        }

        private void up2Hq(int[] out, int outOff, int[] in, int inOff, int len) {
            int[] s = this.sIir;
            int[] c0 = SilkTables.RESAMPLER_UP2_HQ_0;
            int[] c1 = SilkTables.RESAMPLER_UP2_HQ_1;
            for (int k = 0; k < len; ++k) {
                int in32 = in[inOff + k] << 10;
                int y = in32 - s[0];
                int x = Silk.smulwb(y, c0[0]);
                int out1 = s[0] + x;
                s[0] = in32 + x;
                y = out1 - s[1];
                x = Silk.smulwb(y, c0[1]);
                int out2 = s[1] + x;
                s[1] = out1 + x;
                y = out2 - s[2];
                x = Silk.smlawb(y, y, c0[2]);
                out1 = s[2] + x;
                s[2] = out2 + x;
                out[outOff + 2 * k] = (short)Silk.sat16(Silk.rshiftRound(out1, 10));
                y = in32 - s[3];
                x = Silk.smulwb(y, c1[0]);
                out1 = s[3] + x;
                s[3] = in32 + x;
                y = out1 - s[4];
                x = Silk.smulwb(y, c1[1]);
                out2 = s[4] + x;
                s[4] = out1 + x;
                y = out2 - s[5];
                x = Silk.smlawb(y, y, c1[2]);
                out1 = s[5] + x;
                s[5] = out2 + x;
                out[outOff + 2 * k + 1] = (short)Silk.sat16(Silk.rshiftRound(out1, 10));
            }
        }
    }
}

