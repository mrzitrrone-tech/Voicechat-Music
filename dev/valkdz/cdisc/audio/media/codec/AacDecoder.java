/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media.codec;

import dev.valkdz.cdisc.audio.media.AudioDecoder;
import dev.valkdz.cdisc.audio.media.Packet;
import dev.valkdz.cdisc.audio.media.codec.AacTables;
import dev.valkdz.cdisc.audio.media.codec.BitReader;
import dev.valkdz.cdisc.audio.media.codec.HuffmanTree;
import dev.valkdz.cdisc.audio.media.codec.Imdct;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class AacDecoder
implements AudioDecoder {
    public static final int[] SAMPLE_RATES;
    private static final int ONLY_LONG = 0;
    private static final int LONG_START = 1;
    private static final int EIGHT_SHORT = 2;
    private static final int LONG_STOP = 3;
    private static final int ZERO_HCB = 0;
    private static final int ESC_HCB = 11;
    private static final int NOISE_HCB = 13;
    private static final int INTENSITY_HCB2 = 14;
    private static final int INTENSITY_HCB = 15;
    private static final int SCE = 0;
    private static final int CPE = 1;
    private static final int CCE = 2;
    private static final int LFE = 3;
    private static final int DSE = 4;
    private static final int PCE = 5;
    private static final int FIL = 6;
    private static final int END = 7;
    private static final HuffmanTree SCALEFACTORS;
    private static final HuffmanTree[] SPECTRAL;
    private static final float[] POW43;
    private static final float[] GAIN;
    private static final float[][] SINE;
    private static final float[][] KBD;
    private final Config config;
    private final int outChannels;
    private final BitReader in = new BitReader();
    private final List<Channel> channels = new ArrayList<Channel>();
    private final Imdct longImdct = new Imdct(2048, 2.9802322387695312E-8);
    private final Imdct shortImdct = new Imdct(256, 2.384185791015625E-7);
    private final float[] buffer = new float[2048];
    private final float[] shortBuffer = new float[256];
    private int noiseState = 523124044;
    private final float[] lpc = new float[33];
    private final float[] parcor = new float[32];
    private final float[] lpcTmp = new float[33];
    private final float[] state = new float[32];

    public static Config parseConfig(byte[] asc) throws IOException {
        if (asc == null || asc.length < 2) {
            throw new IOException("The AAC stream carries no AudioSpecificConfig");
        }
        BitReader in = new BitReader(asc);
        int objectType = AacDecoder.objectType(in);
        int index = in.read(4);
        int rate = index == 15 ? in.read(24) : (index < SAMPLE_RATES.length ? SAMPLE_RATES[index] : 0);
        int channelConfig = in.read(4);
        boolean sbr = false;
        int extensionRate = 0;
        if (objectType == 5 || objectType == 29) {
            sbr = true;
            int extIndex = in.read(4);
            extensionRate = extIndex == 15 ? in.read(24) : (extIndex < SAMPLE_RATES.length ? SAMPLE_RATES[extIndex] : 0);
            objectType = AacDecoder.objectType(in);
        }
        if (objectType != 2 && objectType != 1) {
            throw new IOException("AAC object type " + objectType + " is not supported, only AAC-LC");
        }
        if (in.flag()) {
            throw new IOException("AAC with 960-sample frames is not supported");
        }
        if (rate <= 0) {
            throw new IOException("The AAC stream names no sample rate");
        }
        if (index == 15) {
            index = AacDecoder.nearestIndex(rate);
        }
        return new Config(objectType, index, rate, channelConfig, sbr, extensionRate);
    }

    private static int objectType(BitReader in) {
        int type = in.read(5);
        return type == 31 ? 32 + in.read(6) : type;
    }

    private static int nearestIndex(int rate) {
        int best = 0;
        for (int i = 1; i < SAMPLE_RATES.length; ++i) {
            if (Math.abs(SAMPLE_RATES[i] - rate) >= Math.abs(SAMPLE_RATES[best] - rate)) continue;
            best = i;
        }
        return best;
    }

    public static byte[] configFor(int objectType, int sampleRateIndex, int channelConfig) {
        int value = objectType << 11 | sampleRateIndex << 7 | channelConfig << 3;
        return new byte[]{(byte)(value >> 8), (byte)value};
    }

    public AacDecoder(byte[] asc) throws IOException {
        this.config = AacDecoder.parseConfig(asc);
        this.outChannels = this.config.outputChannels();
    }

    public Config config() {
        return this.config;
    }

    @Override
    public int sampleRate() {
        return this.config.sampleRate();
    }

    @Override
    public int channels() {
        return this.outChannels;
    }

    @Override
    public int maxSamples() {
        return 1024;
    }

    @Override
    public void reset() {
        for (Channel channel : this.channels) {
            channel.reset();
        }
    }

    @Override
    public int decode(Packet packet, float[][] out) throws IOException {
        int id;
        this.in.reset(packet.data(), packet.offset(), packet.length());
        int used = 0;
        ArrayList<Channel> frame = new ArrayList<Channel>(4);
        while (this.in.bitsLeft() >= 3L && (id = this.in.read(3)) != 7) {
            switch (id) {
                case 0: 
                case 3: {
                    this.in.read(4);
                    Channel channel = this.channel(used++, id);
                    this.decodeIcs(channel, false);
                    this.finish(channel);
                    frame.add(channel);
                    break;
                }
                case 1: {
                    this.in.read(4);
                    Channel left = this.channel(used++, 1);
                    Channel right = this.channel(used++, 1);
                    this.decodeCpe(left, right);
                    frame.add(left);
                    frame.add(right);
                    break;
                }
                case 2: {
                    throw new IOException("AAC coupling channels are not supported");
                }
                case 4: {
                    this.skipDataStream();
                    break;
                }
                case 5: {
                    this.skipProgramConfig();
                    break;
                }
                case 6: {
                    int count = this.in.read(4);
                    if (count == 15) {
                        count += this.in.read(8) - 1;
                    }
                    this.in.skip((long)count * 8L);
                    break;
                }
                default: {
                    throw new IOException("Unknown AAC element " + id);
                }
            }
            if (!this.in.overrun()) continue;
            throw new IOException("The AAC frame ended early");
        }
        if (frame.isEmpty()) {
            return 0;
        }
        this.mix(frame, out);
        return 1024;
    }

    private Channel channel(int index, int kind) {
        while (this.channels.size() <= index) {
            this.channels.add(new Channel());
        }
        Channel channel = this.channels.get(index);
        channel.kind = kind;
        return channel;
    }

    private void mix(List<Channel> frame, float[][] out) {
        if (frame.size() == 1 || this.outChannels == 1) {
            float[] mono = frame.get((int)0).spec;
            for (int c = 0; c < out.length; ++c) {
                System.arraycopy(mono, 0, out[c], 0, 1024);
            }
            return;
        }
        if (frame.size() == 2 && frame.get((int)0).kind == 1) {
            System.arraycopy(frame.get((int)0).spec, 0, out[0], 0, 1024);
            System.arraycopy(frame.get((int)1).spec, 0, out[1], 0, 1024);
            return;
        }
        Arrays.fill(out[0], 0, 1024, 0.0f);
        Arrays.fill(out[1], 0, 1024, 0.0f);
        double leftGain = 0.0;
        boolean firstPair = true;
        for (int i = 0; i < frame.size(); ++i) {
            Channel channel = frame.get(i);
            if (channel.kind == 3) continue;
            if (channel.kind == 1) {
                float gain = firstPair ? 1.0f : 0.7071f;
                firstPair = false;
                AacDecoder.add(out[0], channel.spec, gain);
                AacDecoder.add(out[1], frame.get((int)(++i)).spec, gain);
                leftGain += (double)gain;
                continue;
            }
            AacDecoder.add(out[0], channel.spec, 0.7071f);
            AacDecoder.add(out[1], channel.spec, 0.7071f);
            leftGain += (double)0.7071f;
        }
        float norm = leftGain > 1.0 ? (float)(1.0 / leftGain) : 1.0f;
        int i = 0;
        while (i < 1024) {
            float[] fArray = out[0];
            int n = i;
            fArray[n] = fArray[n] * norm;
            float[] fArray2 = out[1];
            int n2 = i++;
            fArray2[n2] = fArray2[n2] * norm;
        }
    }

    private static void add(float[] into, float[] from, float gain) {
        for (int i = 0; i < 1024; ++i) {
            int n = i;
            into[n] = into[n] + from[i] * gain;
        }
    }

    private void skipDataStream() {
        this.in.read(4);
        boolean align = this.in.flag();
        int count = this.in.read(8);
        if (count == 255) {
            count += this.in.read(8);
        }
        if (align) {
            this.in.byteAlign();
        }
        this.in.skip((long)count * 8L);
    }

    private void skipProgramConfig() {
        this.in.read(4);
        this.in.read(2);
        this.in.read(4);
        int front = this.in.read(4);
        int side = this.in.read(4);
        int back = this.in.read(4);
        int lfe = this.in.read(2);
        int assoc = this.in.read(3);
        int cc = this.in.read(4);
        if (this.in.flag()) {
            this.in.read(4);
        }
        if (this.in.flag()) {
            this.in.read(4);
        }
        if (this.in.flag()) {
            this.in.read(3);
        }
        this.in.skip((long)(front + side + back) * 5L + (long)lfe * 4L + (long)assoc * 4L + (long)cc * 5L);
        this.in.byteAlign();
        int comment = this.in.read(8);
        this.in.skip((long)comment * 8L);
    }

    private void readIcsInfo(Ics ics) throws IOException {
        this.in.read(1);
        ics.windowSequence = this.in.read(2);
        ics.windowShape = this.in.read(1);
        int sfi = this.config.sampleRateIndex();
        if (ics.windowSequence == 2) {
            ics.maxSfb = this.in.read(4);
            int grouping = this.in.read(7);
            ics.numWindows = 8;
            ics.numWindowGroups = 1;
            ics.groupLength[0] = 1;
            for (int i = 0; i < 7; ++i) {
                if ((grouping & 1 << 6 - i) != 0) {
                    int n = ics.numWindowGroups - 1;
                    ics.groupLength[n] = ics.groupLength[n] + 1;
                    continue;
                }
                ics.groupLength[ics.numWindowGroups++] = 1;
            }
            ics.swbOffset = AacTables.SWB_OFFSET_128[sfi];
            ics.numSwb = AacTables.NUM_SWB_128[sfi];
        } else {
            ics.maxSfb = this.in.read(6);
            ics.numWindows = 1;
            ics.numWindowGroups = 1;
            ics.groupLength[0] = 1;
            ics.swbOffset = AacTables.SWB_OFFSET_1024[sfi];
            ics.numSwb = AacTables.NUM_SWB_1024[sfi];
            if (this.in.flag()) {
                throw new IOException("AAC prediction is not supported");
            }
        }
        if (ics.maxSfb > ics.numSwb) {
            throw new IOException("AAC max_sfb " + ics.maxSfb + " is out of range");
        }
    }

    private void decodeCpe(Channel left, Channel right) throws IOException {
        boolean commonWindow = this.in.flag();
        int msMaskPresent = 0;
        boolean[][] msUsed = null;
        if (commonWindow) {
            this.readIcsInfo(left.ics);
            right.ics.copyInfo(left.ics);
            msMaskPresent = this.in.read(2);
            if (msMaskPresent == 1) {
                msUsed = new boolean[left.ics.numWindowGroups][left.ics.maxSfb];
                for (int g = 0; g < left.ics.numWindowGroups; ++g) {
                    for (int sfb = 0; sfb < left.ics.maxSfb; ++sfb) {
                        msUsed[g][sfb] = this.in.flag();
                    }
                }
            } else if (msMaskPresent == 3) {
                throw new IOException("Reserved AAC ms_mask_present");
            }
        }
        this.decodeIcs(left, commonWindow);
        this.decodeIcs(right, commonWindow);
        if (commonWindow) {
            this.noise(left, right, msMaskPresent, msUsed);
            if (msMaskPresent > 0) {
                AacDecoder.midSide(left, right, msMaskPresent, msUsed);
            }
            AacDecoder.intensity(left, right, msMaskPresent, msUsed);
        } else {
            this.noise(left, null, 0, null);
            this.noise(right, null, 0, null);
            AacDecoder.intensity(left, right, 0, null);
        }
        this.tnsAndFilter(left);
        this.tnsAndFilter(right);
    }

    private void finish(Channel channel) {
        this.noise(channel, null, 0, null);
        this.tnsAndFilter(channel);
    }

    private void decodeIcs(Channel channel, boolean commonWindow) throws IOException {
        Ics ics = channel.ics;
        int globalGain = this.in.read(8);
        if (!commonWindow) {
            this.readIcsInfo(ics);
        }
        this.readSections(ics);
        this.readScalefactors(ics, globalGain);
        boolean pulses = this.in.flag();
        int pulseCount = 0;
        int pulseStart = 0;
        int[] pulseOffset = null;
        int[] pulseAmp = null;
        if (pulses) {
            if (ics.windowSequence == 2) {
                throw new IOException("AAC pulse data in a short window");
            }
            pulseCount = this.in.read(2) + 1;
            pulseStart = this.in.read(6);
            pulseOffset = new int[pulseCount];
            pulseAmp = new int[pulseCount];
            for (int i = 0; i < pulseCount; ++i) {
                pulseOffset[i] = this.in.read(5);
                pulseAmp[i] = this.in.read(4);
            }
        }
        ics.tnsPresent = this.in.flag();
        if (ics.tnsPresent) {
            this.readTns(ics);
        }
        if (this.in.flag()) {
            throw new IOException("AAC gain control is not supported");
        }
        int[] quant = channel.quant;
        Arrays.fill(quant, 0);
        this.readSpectrum(ics, quant);
        if (pulses) {
            int k = ics.swbOffset[Math.min(pulseStart, ics.numSwb)];
            for (int i = 0; i < pulseCount && (k += pulseOffset[i]) < 1024; ++i) {
                int n = k;
                quant[n] = quant[n] + (quant[k] > 0 ? pulseAmp[i] : -pulseAmp[i]);
            }
        }
        this.dequantize(ics, quant, channel.spec);
    }

    private void readSections(Ics ics) throws IOException {
        int bits = ics.windowSequence == 2 ? 3 : 5;
        int escape = (1 << bits) - 1;
        for (int g = 0; g < ics.numWindowGroups; ++g) {
            int length;
            for (int k = 0; k < ics.maxSfb; k += length) {
                int increment;
                int cb = this.in.read(4);
                if (cb == 12) {
                    throw new IOException("Reserved AAC codebook");
                }
                length = 0;
                while ((increment = this.in.read(bits)) == escape) {
                    length += escape;
                    if (!this.in.overrun()) continue;
                    throw new IOException("The AAC section data ran out");
                }
                if (k + (length += increment) > ics.maxSfb) {
                    throw new IOException("An AAC section runs past max_sfb");
                }
                for (int sfb = k; sfb < k + length; ++sfb) {
                    ics.sfbCb[g][sfb] = cb;
                }
            }
        }
    }

    private void readScalefactors(Ics ics, int globalGain) throws IOException {
        int scale = globalGain;
        int noise = globalGain - 90;
        int position = 0;
        boolean firstNoise = true;
        for (int g = 0; g < ics.numWindowGroups; ++g) {
            for (int sfb = 0; sfb < ics.maxSfb; ++sfb) {
                int cb = ics.sfbCb[g][sfb];
                if (cb == 0) {
                    ics.sf[g][sfb] = 0;
                    continue;
                }
                if (cb == 15 || cb == 14) {
                    ics.sf[g][sfb] = position += this.sfDelta();
                    continue;
                }
                if (cb == 13) {
                    if (firstNoise) {
                        firstNoise = false;
                        noise += this.in.read(9) - 256;
                    } else {
                        noise += this.sfDelta();
                    }
                    ics.sf[g][sfb] = noise;
                    continue;
                }
                ics.sf[g][sfb] = scale += this.sfDelta();
            }
        }
    }

    private int sfDelta() throws IOException {
        int symbol = SCALEFACTORS.decode(this.in);
        if (symbol < 0) {
            throw new IOException("Bad AAC scalefactor code");
        }
        return symbol - 60;
    }

    private void readTns(Ics ics) {
        boolean shortWindow = ics.windowSequence == 2;
        for (int w = 0; w < ics.numWindows; ++w) {
            ics.nFilt[w] = this.in.read(shortWindow ? 1 : 2);
            if (ics.nFilt[w] == 0) continue;
            ics.coefRes[w] = this.in.read(1);
            for (int f = 0; f < ics.nFilt[w]; ++f) {
                int order;
                ics.tnsLength[w][f] = this.in.read(shortWindow ? 4 : 6);
                ics.tnsOrder[w][f] = order = this.in.read(shortWindow ? 3 : 5);
                if (order == 0) continue;
                ics.tnsDirection[w][f] = this.in.read(1);
                ics.tnsCompress[w][f] = this.in.read(1);
                int bits = ics.coefRes[w] + 3 - ics.tnsCompress[w][f];
                for (int i = 0; i < order; ++i) {
                    ics.tnsCoef[w][f][i] = this.in.read(bits);
                }
            }
        }
    }

    private void readSpectrum(Ics ics, int[] quant) throws IOException {
        int windowBase = 0;
        for (int g = 0; g < ics.numWindowGroups; ++g) {
            for (int sfb = 0; sfb < ics.maxSfb; ++sfb) {
                int cb = ics.sfbCb[g][sfb];
                if (cb == 0 || cb >= 13) continue;
                int start = ics.swbOffset[sfb];
                int end = ics.swbOffset[sfb + 1];
                for (int w = 0; w < ics.groupLength[g]; ++w) {
                    int base = (windowBase + w) * 128;
                    for (int k = start; k < end; k += this.readCodeword(cb, quant, base + k)) {
                    }
                }
            }
            windowBase += ics.groupLength[g];
        }
    }

    private int readCodeword(int cb, int[] quant, int at) throws IOException {
        boolean negZ;
        int index = SPECTRAL[cb].decode(this.in);
        if (index < 0) {
            throw new IOException("Bad AAC spectral code in book " + cb);
        }
        if (cb <= 4) {
            int w = index / 27;
            int x = index / 9 % 3;
            int y = index / 3 % 3;
            int z = index % 3;
            if (cb <= 2) {
                quant[at] = w - 1;
                quant[at + 1] = x - 1;
                quant[at + 2] = y - 1;
                quant[at + 3] = z - 1;
            } else {
                quant[at] = w;
                quant[at + 1] = x;
                quant[at + 2] = y;
                quant[at + 3] = z;
                for (int i = 0; i < 4; ++i) {
                    if (quant[at + i] == 0 || !this.in.flag()) continue;
                    quant[at + i] = -quant[at + i];
                }
            }
            return 4;
        }
        int mod = cb <= 6 ? 9 : (cb <= 8 ? 8 : (cb <= 10 ? 13 : 17));
        int y = index / mod;
        int z = index % mod;
        if (cb <= 6) {
            quant[at] = y - 4;
            quant[at + 1] = z - 4;
            return 2;
        }
        boolean negY = y != 0 && this.in.flag();
        boolean bl = negZ = z != 0 && this.in.flag();
        if (cb == 11) {
            if (y == 16) {
                y = this.escape();
            }
            if (z == 16) {
                z = this.escape();
            }
        }
        quant[at] = negY ? -y : y;
        quant[at + 1] = negZ ? -z : z;
        return 2;
    }

    private int escape() throws IOException {
        int n = 0;
        while (this.in.flag()) {
            if (++n <= 8) continue;
            throw new IOException("Bad AAC escape sequence");
        }
        return (1 << n + 4) + this.in.read(n + 4);
    }

    private void dequantize(Ics ics, int[] quant, float[] spec) {
        Arrays.fill(spec, 0.0f);
        int windowBase = 0;
        for (int g = 0; g < ics.numWindowGroups; ++g) {
            for (int sfb = 0; sfb < ics.maxSfb; ++sfb) {
                int cb = ics.sfbCb[g][sfb];
                if (cb == 0 || cb >= 13) continue;
                float gain = AacDecoder.gain(ics.sf[g][sfb] - 100);
                int start = ics.swbOffset[sfb];
                int end = ics.swbOffset[sfb + 1];
                for (int w = 0; w < ics.groupLength[g]; ++w) {
                    int base = (windowBase + w) * 128;
                    for (int k = start; k < end; ++k) {
                        int q = quant[base + k];
                        if (q == 0) continue;
                        float v = q > 0 ? POW43[Math.min(q, 8191)] : -POW43[Math.min(-q, 8191)];
                        spec[base + k] = v * gain;
                    }
                }
            }
            windowBase += ics.groupLength[g];
        }
    }

    private static float gain(int exponent) {
        int i = exponent + 256;
        return i >= 0 && i < GAIN.length ? GAIN[i] : (float)Math.pow(2.0, 0.25 * (double)exponent);
    }

    private int random() {
        this.noiseState = this.noiseState * 1664525 + 1013904223;
        return this.noiseState;
    }

    private void noise(Channel channel, Channel other, int msMaskPresent, boolean[][] msUsed) {
        Ics ics = channel.ics;
        int windowBase = 0;
        for (int g = 0; g < ics.numWindowGroups; ++g) {
            for (int sfb = 0; sfb < ics.maxSfb; ++sfb) {
                boolean there;
                boolean here = ics.sfbCb[g][sfb] == 13;
                boolean bl = there = other != null && other.ics.sfbCb[g][sfb] == 13;
                if (!here && !there) continue;
                boolean correlated = here && there && (msMaskPresent == 2 || msMaskPresent == 1 && msUsed[g][sfb]);
                int start = ics.swbOffset[sfb];
                int end = ics.swbOffset[sfb + 1];
                for (int w = 0; w < ics.groupLength[g]; ++w) {
                    int base = (windowBase + w) * 128;
                    if (here) {
                        this.fillNoise(channel.spec, base + start, end - start, ics.sf[g][sfb]);
                    }
                    if (!there) continue;
                    if (correlated) {
                        float scale = AacDecoder.noiseScale(channel.spec, base + start, end - start, other.ics.sf[g][sfb]);
                        for (int k = start; k < end; ++k) {
                            other.spec[base + k] = channel.spec[base + k] * scale;
                        }
                        continue;
                    }
                    this.fillNoise(other.spec, base + start, end - start, other.ics.sf[g][sfb]);
                }
            }
            windowBase += ics.groupLength[g];
        }
    }

    private void fillNoise(float[] spec, int at, int length, int energy) {
        double sum = 0.0;
        for (int i = 0; i < length; ++i) {
            float value;
            spec[at + i] = value = (float)this.random();
            sum += (double)value * (double)value;
        }
        float scale = (float)(Math.pow(2.0, 0.25 * (double)energy) / Math.sqrt(Math.max(sum, 1.0E-30)));
        for (int i = 0; i < length; ++i) {
            int n = at + i;
            spec[n] = spec[n] * scale;
        }
    }

    private static float noiseScale(float[] spec, int at, int length, int energy) {
        double sum = 0.0;
        for (int i = 0; i < length; ++i) {
            sum += (double)spec[at + i] * (double)spec[at + i];
        }
        return (float)(Math.pow(2.0, 0.25 * (double)energy) / Math.sqrt(Math.max(sum, 1.0E-30)));
    }

    private static void midSide(Channel left, Channel right, int msMaskPresent, boolean[][] msUsed) {
        Ics ics = left.ics;
        int windowBase = 0;
        for (int g = 0; g < ics.numWindowGroups; ++g) {
            for (int sfb = 0; sfb < ics.maxSfb; ++sfb) {
                int cbRight;
                if (msMaskPresent == 1 && !msUsed[g][sfb] || (cbRight = right.ics.sfbCb[g][sfb]) == 15 || cbRight == 14 || ics.sfbCb[g][sfb] == 13 || cbRight == 13) continue;
                int start = ics.swbOffset[sfb];
                int end = ics.swbOffset[sfb + 1];
                for (int w = 0; w < ics.groupLength[g]; ++w) {
                    int base = (windowBase + w) * 128;
                    for (int k = start; k < end; ++k) {
                        float m = left.spec[base + k];
                        float s = right.spec[base + k];
                        left.spec[base + k] = m + s;
                        right.spec[base + k] = m - s;
                    }
                }
            }
            windowBase += ics.groupLength[g];
        }
    }

    private static void intensity(Channel left, Channel right, int msMaskPresent, boolean[][] msUsed) {
        Ics ics = right.ics;
        int windowBase = 0;
        for (int g = 0; g < ics.numWindowGroups; ++g) {
            for (int sfb = 0; sfb < ics.maxSfb; ++sfb) {
                float sign;
                int cb = ics.sfbCb[g][sfb];
                if (cb != 15 && cb != 14) continue;
                float f = sign = cb == 15 ? 1.0f : -1.0f;
                if (msMaskPresent == 1 && msUsed[g][sfb]) {
                    sign = -sign;
                }
                float scale = sign * (float)Math.pow(0.5, 0.25 * (double)ics.sf[g][sfb]);
                int start = ics.swbOffset[sfb];
                int end = ics.swbOffset[sfb + 1];
                for (int w = 0; w < ics.groupLength[g]; ++w) {
                    int base = (windowBase + w) * 128;
                    for (int k = start; k < end; ++k) {
                        right.spec[base + k] = left.spec[base + k] * scale;
                    }
                }
            }
            windowBase += ics.groupLength[g];
        }
    }

    private void tns(Channel channel) {
        Ics ics = channel.ics;
        boolean shortWindow = ics.windowSequence == 2;
        int sfi = this.config.sampleRateIndex();
        int maxBands = shortWindow ? AacTables.TNS_MAX_BANDS_128[sfi] : AacTables.TNS_MAX_BANDS_1024[sfi];
        int limit = Math.min(maxBands, ics.maxSfb);
        for (int w = 0; w < ics.numWindows; ++w) {
            int bottom = ics.numSwb;
            for (int f = 0; f < ics.nFilt[w]; ++f) {
                int top = bottom;
                bottom = Math.max(top - ics.tnsLength[w][f], 0);
                int order = ics.tnsOrder[w][f];
                if (order == 0) continue;
                int resBits = ics.coefRes[w] + 3;
                int bits = resBits - ics.tnsCompress[w][f];
                double iqfac = ((double)(1 << resBits - 1) - 0.5) / 1.5707963267948966;
                double iqfacM = ((double)(1 << resBits - 1) + 0.5) / 1.5707963267948966;
                for (int i = 0; i < order; ++i) {
                    int value = ics.tnsCoef[w][f][i];
                    if ((value & 1 << bits - 1) != 0) {
                        value -= 1 << bits;
                    }
                    this.parcor[i] = (float)Math.sin((double)value / (value >= 0 ? iqfac : iqfacM));
                }
                this.lpc[0] = 1.0f;
                for (int m = 1; m <= order; ++m) {
                    int i;
                    for (i = 1; i < m; ++i) {
                        this.lpcTmp[i] = this.lpc[i] + this.parcor[m - 1] * this.lpc[m - i];
                    }
                    for (i = 1; i < m; ++i) {
                        this.lpc[i] = this.lpcTmp[i];
                    }
                    this.lpc[m] = this.parcor[m - 1];
                }
                int start = ics.swbOffset[Math.min(bottom, limit)];
                int end = ics.swbOffset[Math.min(top, limit)];
                int size = end - start;
                if (size <= 0) continue;
                int inc = 1;
                int at = w * 128 + start;
                if (ics.tnsDirection[w][f] != 0) {
                    inc = -1;
                    at = w * 128 + end - 1;
                }
                Arrays.fill(this.state, 0, order, 0.0f);
                float[] spec = channel.spec;
                int m = 0;
                while (m < size) {
                    int j;
                    float y = spec[at];
                    for (j = 0; j < order; ++j) {
                        y -= this.lpc[j + 1] * this.state[j];
                    }
                    for (j = order - 1; j > 0; --j) {
                        this.state[j] = this.state[j - 1];
                    }
                    this.state[0] = y;
                    spec[at] = y;
                    ++m;
                    at += inc;
                }
            }
        }
    }

    private void tnsAndFilter(Channel channel) {
        if (channel.ics.tnsPresent) {
            this.tns(channel);
        }
        this.filterbank(channel);
    }

    private void filterbank(Channel channel) {
        int i;
        Ics ics = channel.ics;
        float[] spec = channel.spec;
        float[] overlap = channel.overlap;
        float[] longPrev = channel.prevShape == 1 ? KBD[0] : SINE[0];
        float[] longCur = ics.windowShape == 1 ? KBD[0] : SINE[0];
        float[] shortPrev = channel.prevShape == 1 ? KBD[1] : SINE[1];
        float[] shortCur = ics.windowShape == 1 ? KBD[1] : SINE[1];
        float[] z = this.buffer;
        if (ics.windowSequence == 2) {
            Arrays.fill(z, 0.0f);
            for (int w = 0; w < 8; ++w) {
                int i2;
                this.shortImdct.transform(spec, w * 128, this.shortBuffer, 0);
                float[] rising = w == 0 ? shortPrev : shortCur;
                int at = 448 + w * 128;
                for (i2 = 0; i2 < 128; ++i2) {
                    int n = at + i2;
                    z[n] = z[n] + this.shortBuffer[i2] * rising[i2];
                }
                for (i2 = 128; i2 < 256; ++i2) {
                    int n = at + i2;
                    z[n] = z[n] + this.shortBuffer[i2] * shortCur[i2];
                }
            }
        } else {
            this.longImdct.transform(spec, 0, z, 0);
            if (ics.windowSequence == 3) {
                for (i = 0; i < 448; ++i) {
                    z[i] = 0.0f;
                }
                for (i = 448; i < 576; ++i) {
                    int n = i;
                    z[n] = z[n] * shortPrev[i - 448];
                }
            } else {
                for (i = 0; i < 1024; ++i) {
                    int n = i;
                    z[n] = z[n] * longPrev[i];
                }
            }
            if (ics.windowSequence == 1) {
                for (i = 1472; i < 1600; ++i) {
                    int n = i;
                    z[n] = z[n] * shortCur[i - 1472 + 128];
                }
                for (i = 1600; i < 2048; ++i) {
                    z[i] = 0.0f;
                }
            } else {
                for (i = 1024; i < 2048; ++i) {
                    int n = i;
                    z[n] = z[n] * longCur[i];
                }
            }
        }
        for (i = 0; i < 1024; ++i) {
            spec[i] = z[i] + overlap[i];
        }
        System.arraycopy(z, 1024, overlap, 0, 1024);
        channel.prevShape = ics.windowShape;
    }

    private static float[] sine(int n) {
        float[] window = new float[n];
        for (int i = 0; i < n; ++i) {
            window[i] = (float)Math.sin(Math.PI / (double)n * ((double)i + 0.5));
        }
        return window;
    }

    private static float[] kbd(int n, double alpha) {
        int half = n / 2;
        double[] kaiser = new double[half + 1];
        double sum = 0.0;
        for (int j = 0; j <= half; ++j) {
            double x = ((double)j - (double)n / 4.0) / ((double)n / 4.0);
            kaiser[j] = AacDecoder.bessel(Math.PI * alpha * Math.sqrt(Math.max(0.0, 1.0 - x * x)));
            sum += kaiser[j];
        }
        float[] window = new float[n];
        double running = 0.0;
        for (int i = 0; i < half; ++i) {
            window[i] = (float)Math.sqrt((running += kaiser[i]) / sum);
            window[n - 1 - i] = window[i];
        }
        return window;
    }

    private static double bessel(double x) {
        double sum = 1.0;
        double term = 1.0;
        for (int k = 1; k < 50 && !((term *= x / (double)(2 * k) * (x / (double)(2 * k))) < (sum += term) * 1.0E-12); ++k) {
        }
        return sum;
    }

    static {
        int i;
        SAMPLE_RATES = new int[]{96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350};
        SCALEFACTORS = new HuffmanTree(AacTables.SCALEFACTOR_CODES, AacTables.SCALEFACTOR_BITS);
        SPECTRAL = new HuffmanTree[12];
        POW43 = new float[8192];
        GAIN = new float[512];
        SINE = new float[][]{AacDecoder.sine(2048), AacDecoder.sine(256)};
        KBD = new float[][]{AacDecoder.kbd(2048, 4.0), AacDecoder.kbd(256, 6.0)};
        for (i = 1; i <= 11; ++i) {
            AacDecoder.SPECTRAL[i] = new HuffmanTree(AacTables.SPECTRAL_CODES[i - 1], AacTables.SPECTRAL_BITS[i - 1]);
        }
        for (i = 0; i < POW43.length; ++i) {
            AacDecoder.POW43[i] = (float)Math.pow(i, 1.3333333333333333);
        }
        for (i = 0; i < GAIN.length; ++i) {
            AacDecoder.GAIN[i] = (float)Math.pow(2.0, 0.25 * (double)(i - 256));
        }
    }

    public record Config(int objectType, int sampleRateIndex, int sampleRate, int channelConfig, boolean sbr, int extensionSampleRate) {
        public int outputChannels() {
            return this.channelConfig == 1 ? 1 : 2;
        }
    }

    private static final class Channel {
        final float[] overlap = new float[1024];
        final float[] spec = new float[1024];
        final int[] quant = new int[1024];
        final Ics ics = new Ics();
        int prevShape;
        int kind;

        private Channel() {
        }

        void reset() {
            Arrays.fill(this.overlap, 0.0f);
            this.prevShape = 0;
        }
    }

    private static final class Ics {
        int windowSequence;
        int windowShape;
        int maxSfb;
        int numWindows;
        int numWindowGroups;
        final int[] groupLength = new int[8];
        int[] swbOffset;
        int numSwb;
        final int[][] sfbCb = new int[8][64];
        final int[][] sf = new int[8][64];
        boolean tnsPresent;
        final int[] nFilt = new int[8];
        final int[] coefRes = new int[8];
        final int[][] tnsLength = new int[8][4];
        final int[][] tnsOrder = new int[8][4];
        final int[][] tnsDirection = new int[8][4];
        final int[][] tnsCompress = new int[8][4];
        final int[][][] tnsCoef = new int[8][4][32];

        private Ics() {
        }

        void copyInfo(Ics from) {
            this.windowSequence = from.windowSequence;
            this.windowShape = from.windowShape;
            this.maxSfb = from.maxSfb;
            this.numWindows = from.numWindows;
            this.numWindowGroups = from.numWindowGroups;
            System.arraycopy(from.groupLength, 0, this.groupLength, 0, 8);
            this.swbOffset = from.swbOffset;
            this.numSwb = from.numSwb;
        }
    }
}

