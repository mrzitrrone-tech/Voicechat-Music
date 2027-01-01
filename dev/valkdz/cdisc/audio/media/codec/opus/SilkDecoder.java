/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media.codec.opus;

import dev.valkdz.cdisc.audio.media.codec.opus.RangeDecoder;
import dev.valkdz.cdisc.audio.media.codec.opus.Silk;
import dev.valkdz.cdisc.audio.media.codec.opus.SilkChannel;
import dev.valkdz.cdisc.audio.media.codec.opus.SilkTables;
import java.util.Arrays;

final class SilkDecoder {
    private final SilkChannel[] channels = new SilkChannel[]{new SilkChannel(), new SilkChannel()};
    private final int[] predPrevQ13 = new int[2];
    private final int[] sMid = new int[2];
    private final int[] sSide = new int[2];
    private int nChannelsApi;
    private int nChannelsInternal;
    private int prevDecodeOnlyMiddle;

    SilkDecoder() {
        this.reset();
    }

    void reset() {
        for (SilkChannel channel : this.channels) {
            channel.reset();
        }
        Arrays.fill(this.predPrevQ13, 0);
        Arrays.fill(this.sMid, 0);
        Arrays.fill(this.sSide, 0);
        this.prevDecodeOnlyMiddle = 0;
    }

    int decode(Control control, int lostFlag, boolean newPacket, RangeDecoder dec, short[] out, int outOff, int[] frameSize) {
        int i;
        int n;
        boolean stereoToMono;
        int decodeOnlyMiddle = 0;
        int[] msPredQ13 = new int[2];
        SilkChannel[] ch = this.channels;
        if (newPacket) {
            for (int n2 = 0; n2 < control.nChannelsInternal; ++n2) {
                ch[n2].nFramesDecoded = 0;
            }
        }
        if (control.nChannelsInternal > this.nChannelsInternal) {
            ch[1].reset();
        }
        boolean bl = stereoToMono = control.nChannelsInternal == 1 && this.nChannelsInternal == 2 && control.internalSampleRate == 1000 * ch[0].fsKHz;
        if (ch[0].nFramesDecoded == 0) {
            for (n = 0; n < control.nChannelsInternal; ++n) {
                switch (control.payloadSizeMs) {
                    case 0: 
                    case 10: {
                        ch[n].nFramesPerPacket = 1;
                        ch[n].nbSubfr = 2;
                        break;
                    }
                    case 20: {
                        ch[n].nFramesPerPacket = 1;
                        ch[n].nbSubfr = 4;
                        break;
                    }
                    case 40: {
                        ch[n].nFramesPerPacket = 2;
                        ch[n].nbSubfr = 4;
                        break;
                    }
                    case 60: {
                        ch[n].nFramesPerPacket = 3;
                        ch[n].nbSubfr = 4;
                        break;
                    }
                    default: {
                        return -203;
                    }
                }
                int fsKHzDec = (control.internalSampleRate >> 10) + 1;
                if (fsKHzDec != 8 && fsKHzDec != 12 && fsKHzDec != 16) {
                    return -200;
                }
                ch[n].setFs(fsKHzDec, control.apiSampleRate);
            }
        }
        if (control.nChannelsApi == 2 && control.nChannelsInternal == 2 && (this.nChannelsApi == 1 || this.nChannelsInternal == 1)) {
            Arrays.fill(this.predPrevQ13, 0);
            Arrays.fill(this.sSide, 0);
            ch[1].resampler.copyFrom(ch[0].resampler);
        }
        this.nChannelsApi = control.nChannelsApi;
        this.nChannelsInternal = control.nChannelsInternal;
        if (lostFlag != 1 && ch[0].nFramesDecoded == 0) {
            for (n = 0; n < control.nChannelsInternal; ++n) {
                for (int i2 = 0; i2 < ch[n].nFramesPerPacket; ++i2) {
                    ch[n].vadFlags[i2] = dec.bitLogp(1) ? 1 : 0;
                }
                ch[n].lbrrFlag = dec.bitLogp(1) ? 1 : 0;
            }
            for (n = 0; n < control.nChannelsInternal; ++n) {
                Arrays.fill(ch[n].lbrrFlags, 0);
                if (ch[n].lbrrFlag == 0) continue;
                if (ch[n].nFramesPerPacket == 1) {
                    ch[n].lbrrFlags[0] = 1;
                    continue;
                }
                int[] icdf = ch[n].nFramesPerPacket == 2 ? SilkTables.LBRR_FLAGS_2_I_CDF : SilkTables.LBRR_FLAGS_3_I_CDF;
                int symbol = dec.icdf(icdf, 8) + 1;
                for (int i3 = 0; i3 < ch[n].nFramesPerPacket; ++i3) {
                    ch[n].lbrrFlags[i3] = symbol >> i3 & 1;
                }
            }
            if (lostFlag == 0) {
                for (int i4 = 0; i4 < ch[0].nFramesPerPacket; ++i4) {
                    for (int n3 = 0; n3 < control.nChannelsInternal; ++n3) {
                        if (ch[n3].lbrrFlags[i4] == 0) continue;
                        int[] pulses = new int[320];
                        if (control.nChannelsInternal == 2 && n3 == 0) {
                            Silk.stereoDecodePred(dec, msPredQ13);
                            if (ch[1].lbrrFlags[i4] == 0) {
                                decodeOnlyMiddle = dec.icdf(SilkTables.STEREO_ONLY_CODE_MID_I_CDF, 8);
                            }
                        }
                        int condCoding = i4 > 0 && ch[n3].lbrrFlags[i4 - 1] != 0 ? 2 : 0;
                        ch[n3].decodeIndices(dec, i4, true, condCoding);
                        Silk.decodePulses(dec, pulses, ch[n3].signalType, ch[n3].quantOffsetType, ch[n3].frameLength);
                    }
                }
            }
        }
        if (control.nChannelsInternal == 2) {
            if (lostFlag == 0 || lostFlag == 2 && ch[0].lbrrFlags[ch[0].nFramesDecoded] == 1) {
                Silk.stereoDecodePred(dec, msPredQ13);
                decodeOnlyMiddle = lostFlag == 0 && ch[1].vadFlags[ch[0].nFramesDecoded] == 0 || lostFlag == 2 && ch[1].lbrrFlags[ch[0].nFramesDecoded] == 0 ? dec.icdf(SilkTables.STEREO_ONLY_CODE_MID_I_CDF, 8) : 0;
            } else {
                msPredQ13[0] = this.predPrevQ13[0];
                msPredQ13[1] = this.predPrevQ13[1];
            }
        }
        if (control.nChannelsInternal == 2 && decodeOnlyMiddle == 0 && this.prevDecodeOnlyMiddle == 1) {
            Arrays.fill(ch[1].outBuf, 0);
            Arrays.fill(ch[1].sLpcQ14Buf, 0);
            ch[1].lagPrev = 100;
            ch[1].lastGainIndex = 10;
            ch[1].prevSignalType = 0;
            ch[1].firstFrameAfterReset = true;
        }
        int frameLength = ch[0].frameLength;
        int[][] tmp = new int[2][frameLength + 2];
        boolean hasSide = lostFlag == 0 ? decodeOnlyMiddle == 0 : this.prevDecodeOnlyMiddle == 0 || control.nChannelsInternal == 2 && lostFlag == 2 && ch[1].lbrrFlags[ch[1].nFramesDecoded] == 1;
        int nSamplesOutDec = 0;
        for (int n4 = 0; n4 < control.nChannelsInternal; ++n4) {
            if (n4 == 0 || hasSide) {
                int frameIndex = ch[0].nFramesDecoded - n4;
                int condCoding = frameIndex <= 0 ? 0 : (lostFlag == 2 ? (ch[n4].lbrrFlags[frameIndex - 1] != 0 ? 2 : 0) : (n4 > 0 && this.prevDecodeOnlyMiddle != 0 ? 1 : 2));
                nSamplesOutDec = ch[n4].decodeFrame(dec, tmp[n4], 2, lostFlag, condCoding);
            } else {
                Arrays.fill(tmp[n4], 2, 2 + nSamplesOutDec, 0);
            }
            ++ch[n4].nFramesDecoded;
        }
        if (control.nChannelsApi == 2 && control.nChannelsInternal == 2) {
            this.msToLr(tmp[0], tmp[1], msPredQ13, ch[0].fsKHz, nSamplesOutDec);
        } else {
            tmp[0][0] = this.sMid[0];
            tmp[0][1] = this.sMid[1];
            this.sMid[0] = tmp[0][nSamplesOutDec];
            this.sMid[1] = tmp[0][nSamplesOutDec + 1];
        }
        int nSamplesOut = nSamplesOutDec * control.apiSampleRate / Silk.smulbb(ch[0].fsKHz, 1000);
        int[] resampled = new int[nSamplesOut];
        int apiChannels = control.nChannelsApi;
        for (int n5 = 0; n5 < Math.min(control.nChannelsApi, control.nChannelsInternal); ++n5) {
            ch[n5].resampler.process(resampled, 0, tmp[n5], 1, nSamplesOutDec);
            for (int i5 = 0; i5 < nSamplesOut; ++i5) {
                out[outOff + n5 + apiChannels * i5] = (short)resampled[i5];
            }
        }
        if (control.nChannelsApi == 2 && control.nChannelsInternal == 1) {
            if (stereoToMono) {
                ch[1].resampler.process(resampled, 0, tmp[0], 1, nSamplesOutDec);
                for (i = 0; i < nSamplesOut; ++i) {
                    out[outOff + 1 + 2 * i] = (short)resampled[i];
                }
            } else {
                for (i = 0; i < nSamplesOut; ++i) {
                    out[outOff + 1 + 2 * i] = out[outOff + 2 * i];
                }
            }
        }
        if (lostFlag == 1) {
            for (i = 0; i < this.nChannelsInternal; ++i) {
                ch[i].lastGainIndex = 10;
            }
        } else {
            this.prevDecodeOnlyMiddle = decodeOnlyMiddle;
        }
        frameSize[0] = nSamplesOut;
        return 0;
    }

    private void msToLr(int[] x1, int[] x2, int[] predQ13, int fsKHz, int frameLength) {
        int sum;
        int n;
        x1[0] = this.sMid[0];
        x1[1] = this.sMid[1];
        x2[0] = this.sSide[0];
        x2[1] = this.sSide[1];
        this.sMid[0] = x1[frameLength];
        this.sMid[1] = x1[frameLength + 1];
        this.sSide[0] = x2[frameLength];
        this.sSide[1] = x2[frameLength + 1];
        int pred0 = this.predPrevQ13[0];
        int pred1 = this.predPrevQ13[1];
        int denomQ16 = 65536 / (8 * fsKHz);
        int delta0 = Silk.rshiftRound(Silk.smulbb(predQ13[0] - this.predPrevQ13[0], denomQ16), 16);
        int delta1 = Silk.rshiftRound(Silk.smulbb(predQ13[1] - this.predPrevQ13[1], denomQ16), 16);
        for (n = 0; n < 8 * fsKHz; ++n) {
            sum = x1[n] + x1[n + 2] + (x1[n + 1] << 1) << 9;
            sum = Silk.smlawb(x2[n + 1] << 8, sum, pred0 += delta0);
            sum = Silk.smlawb(sum, x1[n + 1] << 11, pred1 += delta1);
            x2[n + 1] = (short)Silk.sat16(Silk.rshiftRound(sum, 8));
        }
        pred0 = predQ13[0];
        pred1 = predQ13[1];
        while (n < frameLength) {
            sum = x1[n] + x1[n + 2] + (x1[n + 1] << 1) << 9;
            sum = Silk.smlawb(x2[n + 1] << 8, sum, pred0);
            sum = Silk.smlawb(sum, x1[n + 1] << 11, pred1);
            x2[n + 1] = (short)Silk.sat16(Silk.rshiftRound(sum, 8));
            ++n;
        }
        this.predPrevQ13[0] = predQ13[0];
        this.predPrevQ13[1] = predQ13[1];
        for (n = 0; n < frameLength; ++n) {
            sum = x1[n + 1] + x2[n + 1];
            int diff = x1[n + 1] - x2[n + 1];
            x1[n + 1] = (short)Silk.sat16(sum);
            x2[n + 1] = (short)Silk.sat16(diff);
        }
    }

    static final class Control {
        int nChannelsApi;
        int nChannelsInternal;
        int apiSampleRate;
        int internalSampleRate;
        int payloadSizeMs;

        Control() {
        }
    }
}

