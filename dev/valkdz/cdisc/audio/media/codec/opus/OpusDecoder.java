/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media.codec.opus;

import dev.valkdz.cdisc.audio.media.AudioDecoder;
import dev.valkdz.cdisc.audio.media.Packet;
import dev.valkdz.cdisc.audio.media.codec.opus.CeltDecoder;
import dev.valkdz.cdisc.audio.media.codec.opus.CeltMode;
import dev.valkdz.cdisc.audio.media.codec.opus.RangeDecoder;
import dev.valkdz.cdisc.audio.media.codec.opus.SilkDecoder;
import java.io.IOException;
import java.util.Arrays;

public final class OpusDecoder
implements AudioDecoder {
    private static final int FS = 48000;
    static final int MODE_SILK_ONLY = 1000;
    static final int MODE_HYBRID = 1001;
    static final int MODE_CELT_ONLY = 1002;
    static final int BANDWIDTH_NARROWBAND = 1101;
    static final int BANDWIDTH_MEDIUMBAND = 1102;
    static final int BANDWIDTH_WIDEBAND = 1103;
    static final int BANDWIDTH_SUPERWIDEBAND = 1104;
    static final int BANDWIDTH_FULLBAND = 1105;
    private static final int MAX_FRAME = 5760;
    private final int channels;
    private final CeltDecoder celt;
    private final SilkDecoder silk;
    private final SilkDecoder.Control control = new SilkDecoder.Control();
    private final int decodeGain;
    private final RangeDecoder dec = new RangeDecoder();
    private int streamChannels;
    private int bandwidth;
    private int mode;
    private int prevMode;
    private int frameSize;
    private boolean prevRedundancy;
    private final float[] pcm = new float[11520];
    private final short[] size = new short[48];

    public OpusDecoder(byte[] head) throws IOException {
        if (head == null || head.length < 19) {
            throw new IOException("Opus needs an OpusHead");
        }
        int count = head[9] & 0xFF;
        int family = head[18] & 0xFF;
        if (family != 0 && (family != 1 || count > 2 || head.length < 21 || (head[19] & 0xFF) != 1)) {
            throw new IOException("Multistream Opus (mapping family " + family + ", " + count + " channels) is not supported");
        }
        if (count < 1 || count > 2) {
            throw new IOException("Opus with " + count + " channels is not supported");
        }
        this.channels = count;
        this.decodeGain = (short)(head[16] & 0xFF | head[17] << 8);
        this.celt = new CeltDecoder(count);
        this.silk = new SilkDecoder();
        this.control.apiSampleRate = 48000;
        this.control.nChannelsApi = count;
        this.reset();
    }

    @Override
    public int sampleRate() {
        return 48000;
    }

    @Override
    public int channels() {
        return this.channels;
    }

    @Override
    public int maxSamples() {
        return 5760;
    }

    @Override
    public void reset() {
        this.streamChannels = this.channels;
        this.bandwidth = 0;
        this.mode = 0;
        this.prevMode = 0;
        this.prevRedundancy = false;
        this.frameSize = 120;
        this.silk.reset();
        this.celt.reset();
    }

    @Override
    public int decode(Packet packet, float[][] out) throws IOException {
        int samples = this.decodeNative(packet.data(), packet.offset(), packet.length(), this.pcm, 5760);
        if (samples < 0) {
            throw new IOException("Corrupt Opus packet (" + samples + ")");
        }
        for (int c = 0; c < out.length; ++c) {
            int from = Math.min(c, this.channels - 1);
            float[] row = out[c];
            for (int i = 0; i < samples; ++i) {
                row[i] = this.pcm[i * this.channels + from];
            }
        }
        return samples;
    }

    private static int packetMode(int toc) {
        if ((toc & 0x80) != 0) {
            return 1002;
        }
        if ((toc & 0x60) == 96) {
            return 1001;
        }
        return 1000;
    }

    private static int packetBandwidth(int toc) {
        if ((toc & 0x80) != 0) {
            int bw = 1102 + (toc >> 5 & 3);
            return bw == 1102 ? 1101 : bw;
        }
        if ((toc & 0x60) == 96) {
            return (toc & 0x10) != 0 ? 1105 : 1104;
        }
        return 1101 + (toc >> 5 & 3);
    }

    static int samplesPerFrame(int toc, int fs) {
        if ((toc & 0x80) != 0) {
            int a = toc >> 3 & 3;
            return (fs << a) / 400;
        }
        if ((toc & 0x60) == 96) {
            return (toc & 8) != 0 ? fs / 50 : fs / 100;
        }
        int a = toc >> 3 & 3;
        return a == 3 ? fs * 60 / 1000 : (fs << a) / 100;
    }

    private static int parseSize(byte[] data, int at, int len, short[] size, int index) {
        if (len < 1) {
            size[index] = -1;
            return -1;
        }
        int b0 = data[at] & 0xFF;
        if (b0 < 252) {
            size[index] = (short)b0;
            return 1;
        }
        if (len < 2) {
            size[index] = -1;
            return -1;
        }
        size[index] = (short)(4 * (data[at + 1] & 0xFF) + b0);
        return 2;
    }

    private int parsePacket(byte[] data, int at, int len, int[] offsetOut) {
        int count;
        if (len == 0) {
            return -4;
        }
        int framesize = OpusDecoder.samplesPerFrame(data[at] & 0xFF, 48000);
        int toc = data[at++] & 0xFF;
        int lastSize = --len;
        switch (toc & 3) {
            case 0: {
                count = 1;
                break;
            }
            case 1: {
                count = 2;
                if ((len & 1) != 0) {
                    return -4;
                }
                lastSize = len / 2;
                this.size[0] = (short)lastSize;
                break;
            }
            case 2: {
                count = 2;
                int bytes = OpusDecoder.parseSize(data, at, len, this.size, 0);
                if (this.size[0] < 0 || this.size[0] > (len -= bytes)) {
                    return -4;
                }
                at += bytes;
                lastSize = len - this.size[0];
                break;
            }
            default: {
                int i;
                boolean cbr;
                int ch;
                if (len < 1) {
                    return -4;
                }
                if ((count = (ch = data[at++] & 0xFF) & 0x3F) <= 0 || framesize * count > 5760) {
                    return -4;
                }
                --len;
                if ((ch & 0x40) != 0) {
                    int p;
                    do {
                        if (len <= 0) {
                            return -4;
                        }
                        p = data[at++] & 0xFF;
                        --len;
                        int tmp = p == 255 ? 254 : p;
                        len -= tmp;
                    } while (p == 255);
                }
                if (len < 0) {
                    return -4;
                }
                boolean bl = cbr = (ch & 0x80) == 0;
                if (!cbr) {
                    lastSize = len;
                    for (i = 0; i < count - 1; ++i) {
                        int bytes = OpusDecoder.parseSize(data, at, len, this.size, i);
                        if (this.size[i] < 0 || this.size[i] > (len -= bytes)) {
                            return -4;
                        }
                        at += bytes;
                        lastSize -= bytes + this.size[i];
                    }
                    if (lastSize >= 0) break;
                    return -4;
                }
                lastSize = len / count;
                if (lastSize * count != len) {
                    return -4;
                }
                for (i = 0; i < count - 1; ++i) {
                    this.size[i] = (short)lastSize;
                }
            }
        }
        if (lastSize > 1275) {
            return -4;
        }
        this.size[count - 1] = (short)lastSize;
        offsetOut[0] = at;
        return count;
    }

    private int decodeNative(byte[] data, int offset, int len, float[] out, int frameSizeLimit) {
        if (len == 0 || data == null) {
            int ret;
            int count = 0;
            do {
                if ((ret = this.decodeFrame(null, 0, 0, out, count * this.channels, frameSizeLimit - count)) >= 0) continue;
                return ret;
            } while ((count += ret) < frameSizeLimit);
            return count;
        }
        int toc = data[offset] & 0xFF;
        int packetMode = OpusDecoder.packetMode(toc);
        int packetBandwidth = OpusDecoder.packetBandwidth(toc);
        int packetFrameSize = OpusDecoder.samplesPerFrame(toc, 48000);
        int packetStreamChannels = (toc & 4) != 0 ? 2 : 1;
        int[] payload = new int[1];
        int count = this.parsePacket(data, offset, len, payload);
        if (count < 0) {
            return count;
        }
        if (count * packetFrameSize > frameSizeLimit) {
            return -2;
        }
        this.mode = packetMode;
        this.bandwidth = packetBandwidth;
        this.frameSize = packetFrameSize;
        this.streamChannels = packetStreamChannels;
        int at = payload[0];
        int samples = 0;
        for (int i = 0; i < count; ++i) {
            int ret = this.decodeFrame(data, at, this.size[i], out, samples * this.channels, frameSizeLimit - samples);
            if (ret < 0) {
                return ret;
            }
            at += this.size[i];
            samples += ret;
        }
        return samples;
    }

    private static void smoothFade(float[] in1, int i1, float[] in2, int i2, float[] out, int o, int overlap, int channels, float[] window) {
        for (int c = 0; c < channels; ++c) {
            for (int i = 0; i < overlap; ++i) {
                float w = window[i] * window[i];
                out[o + i * channels + c] = w * in2[i2 + i * channels + c] + (1.0f - w) * in1[i1 + i * channels + c];
            }
        }
    }

    private int decodeFrame(byte[] data, int at, int len, float[] out, int outOff, int frameSizeArg) {
        int i;
        int bandwidthLocal;
        int modeLocal;
        int audiosize;
        int f20 = 960;
        int f10 = f20 >> 1;
        int f5 = f10 >> 1;
        int f25 = f5 >> 1;
        if (frameSizeArg < f25) {
            return -2;
        }
        int frameSizeLocal = Math.min(frameSizeArg, 5760);
        if (len <= 1) {
            data = null;
            frameSizeLocal = Math.min(frameSizeLocal, this.frameSize);
        }
        if (data != null) {
            audiosize = this.frameSize;
            modeLocal = this.mode;
            bandwidthLocal = this.bandwidth;
            this.dec.init(data, at, len);
        } else {
            audiosize = frameSizeLocal;
            modeLocal = this.prevRedundancy ? 1002 : this.prevMode;
            bandwidthLocal = 0;
            if (modeLocal == 0) {
                Arrays.fill(out, outOff, outOff + audiosize * this.channels, 0.0f);
                return audiosize;
            }
            if (audiosize > f20) {
                int ret;
                int done = 0;
                do {
                    if ((ret = this.decodeFrame(null, 0, 0, out, outOff + done * this.channels, Math.min(audiosize, f20))) < 0) {
                        return ret;
                    }
                    done += ret;
                } while ((audiosize -= ret) > 0);
                return frameSizeLocal;
            }
            if (audiosize < f20) {
                if (audiosize > f10) {
                    audiosize = f10;
                } else if (modeLocal != 1000 && audiosize > f5 && audiosize < f10) {
                    audiosize = f5;
                }
            }
        }
        boolean transition = false;
        float[] pcmTransition = null;
        if (data != null && this.prevMode > 0 && (modeLocal == 1002 && this.prevMode != 1002 && !this.prevRedundancy || modeLocal != 1002 && this.prevMode == 1002)) {
            transition = true;
        }
        if (transition && modeLocal == 1002) {
            pcmTransition = new float[f5 * this.channels];
            this.decodeFrame(null, 0, 0, pcmTransition, 0, Math.min(f5, audiosize));
        }
        if (audiosize > frameSizeLocal) {
            return -1;
        }
        frameSizeLocal = audiosize;
        short[] pcmSilk = null;
        if (modeLocal != 1002) {
            pcmSilk = new short[Math.max(f10, frameSizeLocal) * this.channels];
            if (this.prevMode == 1002) {
                this.silk.reset();
            }
            this.control.payloadSizeMs = Math.max(10, 1000 * audiosize / 48000);
            if (data != null) {
                this.control.nChannelsInternal = this.streamChannels;
                this.control.internalSampleRate = modeLocal == 1000 ? (bandwidthLocal == 1101 ? 8000 : (bandwidthLocal == 1102 ? 12000 : 16000)) : 16000;
            }
            int lostFlag = data == null ? 1 : 0;
            int decoded = 0;
            int[] silkFrameSize = new int[1];
            do {
                boolean firstFrame;
                int ret;
                if ((ret = this.silk.decode(this.control, lostFlag, firstFrame = decoded == 0, this.dec, pcmSilk, decoded * this.channels, silkFrameSize)) == 0) continue;
                if (lostFlag != 0) {
                    silkFrameSize[0] = frameSizeLocal;
                    Arrays.fill(pcmSilk, decoded * this.channels, decoded * this.channels + frameSizeLocal * this.channels, (short)0);
                    continue;
                }
                return -3;
            } while ((decoded += silkFrameSize[0]) < frameSizeLocal);
        }
        int startBand = 0;
        boolean redundancy = false;
        int redundancyBytes = 0;
        boolean celtToSilk = false;
        if (modeLocal != 1002 && data != null && this.dec.tell() + 17 + 20 * (modeLocal == 1001 ? 1 : 0) <= 8 * len) {
            boolean bl = redundancy = modeLocal != 1001 || this.dec.bitLogp(12);
            if (redundancy) {
                celtToSilk = this.dec.bitLogp(1);
                int n = redundancyBytes = modeLocal == 1001 ? (int)this.dec.uint(256L) + 2 : len - (this.dec.tell() + 7 >> 3);
                if ((len -= redundancyBytes) * 8 < this.dec.tell()) {
                    len = 0;
                    redundancyBytes = 0;
                    redundancy = false;
                }
                this.dec.storage -= redundancyBytes;
            }
        }
        if (modeLocal != 1002) {
            startBand = 17;
        }
        if (redundancy) {
            transition = false;
        }
        if (transition && modeLocal != 1002) {
            pcmTransition = new float[f5 * this.channels];
            this.decodeFrame(null, 0, 0, pcmTransition, 0, Math.min(f5, audiosize));
        }
        if (bandwidthLocal != 0) {
            int endband;
            this.celt.end = endband = (switch (bandwidthLocal) {
                case 1101 -> 13;
                case 1102, 1103 -> 17;
                case 1104 -> 19;
                default -> 21;
            });
        }
        this.celt.streamChannels = this.streamChannels;
        float[] redundantAudio = redundancy ? new float[f5 * this.channels] : null;
        int redundantRng = 0;
        if (redundancy && celtToSilk) {
            this.celt.start = 0;
            this.celt.decode(data, at + len, redundancyBytes, redundantAudio, 0, f5, null);
            redundantRng = this.celt.rng;
        }
        this.celt.start = startBand;
        int celtRet = 0;
        if (modeLocal != 1000) {
            int celtFrameSize = Math.min(f20, frameSizeLocal);
            if (modeLocal != this.prevMode && this.prevMode > 0 && !this.prevRedundancy) {
                this.celt.reset();
            }
            celtRet = this.celt.decode(data, at, len, out, outOff, celtFrameSize, this.dec);
        } else {
            Arrays.fill(out, outOff, outOff + frameSizeLocal * this.channels, 0.0f);
            if (!(this.prevMode != 1001 || redundancy && celtToSilk && this.prevRedundancy)) {
                this.celt.start = 0;
                byte[] silence = new byte[]{-1, -1};
                this.celt.decode(silence, 0, 2, out, outOff, f25, null);
            }
        }
        if (modeLocal != 1002) {
            for (int i2 = 0; i2 < frameSizeLocal * this.channels; ++i2) {
                out[outOff + i2] = out[outOff + i2] + 3.0517578E-5f * (float)pcmSilk[i2];
            }
        }
        float[] window = CeltMode.MODE.window;
        if (redundancy && !celtToSilk) {
            this.celt.reset();
            this.celt.start = 0;
            this.celt.decode(data, at + len, redundancyBytes, redundantAudio, 0, f5, null);
            redundantRng = this.celt.rng;
            OpusDecoder.smoothFade(out, outOff + this.channels * (frameSizeLocal - f25), redundantAudio, this.channels * f25, out, outOff + this.channels * (frameSizeLocal - f25), f25, this.channels, window);
        }
        if (redundancy && celtToSilk && (this.prevMode != 1000 || this.prevRedundancy)) {
            for (int c = 0; c < this.channels; ++c) {
                for (i = 0; i < f25; ++i) {
                    out[outOff + this.channels * i + c] = redundantAudio[this.channels * i + c];
                }
            }
            OpusDecoder.smoothFade(redundantAudio, this.channels * f25, out, outOff + this.channels * f25, out, outOff + this.channels * f25, f25, this.channels, window);
        }
        if (transition) {
            if (audiosize >= f5) {
                System.arraycopy(pcmTransition, 0, out, outOff, this.channels * f25);
                OpusDecoder.smoothFade(pcmTransition, this.channels * f25, out, outOff + this.channels * f25, out, outOff + this.channels * f25, f25, this.channels, window);
            } else {
                OpusDecoder.smoothFade(pcmTransition, 0, out, outOff, out, outOff, f25, this.channels, window);
            }
        }
        if (this.decodeGain != 0) {
            float gain = (float)Math.exp(0.6931471805599453 * (double)(6.488141E-4f * (float)this.decodeGain));
            for (i = 0; i < frameSizeLocal * this.channels; ++i) {
                int n = outOff + i;
                out[n] = out[n] * gain;
            }
        }
        this.prevMode = modeLocal;
        this.prevRedundancy = redundancy && !celtToSilk;
        return celtRet < 0 ? celtRet : audiosize;
    }
}

