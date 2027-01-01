/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media.codec;

import dev.valkdz.cdisc.audio.media.AudioDecoder;
import dev.valkdz.cdisc.audio.media.Packet;
import dev.valkdz.cdisc.audio.media.codec.BitSource;
import dev.valkdz.cdisc.audio.media.codec.HuffmanTree;
import dev.valkdz.cdisc.audio.media.codec.Imdct;
import dev.valkdz.cdisc.audio.media.codec.VorbisTables;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

public final class VorbisDecoder
implements AudioDecoder {
    private static final float[] INVERSE_DB = VorbisTables.INVERSE_DB;
    private static final int[] FLOOR1_RANGE = new int[]{256, 128, 86, 64};
    private final int channels;
    private final int outChannels;
    private final int sampleRate;
    private final int[] blocksize = new int[2];
    private final Codebook[] codebooks;
    private final Floor1[] floors;
    private final Residue[] residues;
    private final Mapping[] mappings;
    private final Mode[] modes;
    private final Imdct[] imdct = new Imdct[2];
    private final float[][][] windows = new float[2][][];
    private final Bits in = new Bits();
    private final float[][] block;
    private final float[][] previous;
    private int previousN;
    private final int[][] finalY;
    private final boolean[] zero;
    private final boolean[] reallyZero;

    public VorbisDecoder(List<byte[]> headers) throws IOException {
        int i;
        if (headers.size() < 3) {
            throw new IOException("Vorbis needs three header packets");
        }
        byte[] id = headers.get(0);
        Bits h = new Bits().reset(id, 0, id.length);
        if (h.read(8) != 1) {
            throw new IOException("Bad Vorbis identification header");
        }
        h.skipBytes(6);
        if (h.read(32) != 0) {
            throw new IOException("Unsupported Vorbis version");
        }
        this.channels = h.read(8);
        this.sampleRate = h.read(32);
        h.read(32);
        h.read(32);
        h.read(32);
        this.blocksize[0] = 1 << h.read(4);
        this.blocksize[1] = 1 << h.read(4);
        if (this.channels < 1 || this.sampleRate <= 0 || this.blocksize[0] < 64 || this.blocksize[1] < this.blocksize[0] || this.blocksize[1] > 8192) {
            throw new IOException("Bad Vorbis identification header");
        }
        this.outChannels = Math.min(this.channels, 2);
        byte[] setup = headers.get(2);
        Bits s = new Bits().reset(setup, 0, setup.length);
        if (s.read(8) != 5) {
            throw new IOException("Bad Vorbis setup header");
        }
        s.skipBytes(6);
        this.codebooks = new Codebook[s.read(8) + 1];
        for (int i2 = 0; i2 < this.codebooks.length; ++i2) {
            this.codebooks[i2] = new Codebook(s);
        }
        int times = s.read(6) + 1;
        for (i = 0; i < times; ++i) {
            if (s.read(16) == 0) continue;
            throw new IOException("Bad Vorbis time domain transform");
        }
        this.floors = new Floor1[s.read(6) + 1];
        for (i = 0; i < this.floors.length; ++i) {
            int type = s.read(16);
            if (type != 1) {
                throw new IOException("Vorbis floor type " + type + " is not supported");
            }
            this.floors[i] = new Floor1(s);
        }
        this.residues = new Residue[s.read(6) + 1];
        for (i = 0; i < this.residues.length; ++i) {
            this.residues[i] = new Residue(s);
        }
        this.mappings = new Mapping[s.read(6) + 1];
        for (i = 0; i < this.mappings.length; ++i) {
            this.mappings[i] = new Mapping(s, this.channels);
        }
        this.modes = new Mode[s.read(6) + 1];
        for (i = 0; i < this.modes.length; ++i) {
            Mode mode = new Mode();
            mode.blockflag = s.read(1);
            s.read(16);
            s.read(16);
            mode.mapping = s.read(8);
            if (mode.mapping >= this.mappings.length) {
                throw new IOException("Bad Vorbis mode");
            }
            this.modes[i] = mode;
        }
        if (s.exhausted()) {
            throw new IOException("The Vorbis setup header is truncated");
        }
        for (int b = 0; b < 2; ++b) {
            this.imdct[b] = new Imdct(this.blocksize[b], 1.0);
        }
        this.windows[0] = new float[][]{VorbisDecoder.window(this.blocksize[0] / 2)};
        this.windows[1] = new float[][]{VorbisDecoder.window(this.blocksize[0] / 2), VorbisDecoder.window(this.blocksize[1] / 2)};
        this.block = new float[this.channels][this.blocksize[1]];
        this.previous = new float[this.channels][this.blocksize[1]];
        this.finalY = new int[this.channels][];
        for (int c = 0; c < this.channels; ++c) {
            int most = 2;
            for (Floor1 floor : this.floors) {
                most = Math.max(most, floor.values);
            }
            this.finalY[c] = new int[most];
        }
        this.zero = new boolean[this.channels];
        this.reallyZero = new boolean[this.channels];
    }

    private static float[] window(int half) {
        float[] w = new float[half];
        for (int i = 0; i < half; ++i) {
            double x = Math.sin(((double)i + 0.5) / (double)half * Math.PI / 2.0);
            w[i] = (float)Math.sin(1.5707963267948966 * x * x);
        }
        return w;
    }

    @Override
    public int sampleRate() {
        return this.sampleRate;
    }

    @Override
    public int channels() {
        return this.outChannels;
    }

    @Override
    public int maxSamples() {
        return this.blocksize[1];
    }

    @Override
    public void reset() {
        this.previousN = 0;
    }

    @Override
    public int decode(Packet packet, float[][] out) throws IOException {
        int rightEnd;
        int rightStart;
        int leftEnd;
        int leftStart;
        int i;
        int c;
        this.in.reset(packet.data(), packet.offset(), packet.length());
        if (packet.length() == 0 || this.in.read(1) != 0) {
            return 0;
        }
        Mode mode = this.modes[this.in.read(VorbisDecoder.ilog(this.modes.length - 1))];
        int n = this.blocksize[mode.blockflag];
        int n2 = n / 2;
        boolean prevLong = true;
        boolean nextLong = true;
        if (mode.blockflag == 1) {
            prevLong = this.in.read(1) == 1;
            nextLong = this.in.read(1) == 1;
        }
        Mapping map = this.mappings[mode.mapping];
        for (c = 0; c < this.channels; ++c) {
            Floor1 floor = this.floors[map.submapFloor[map.mux[c]]];
            this.zero[c] = !floor.decode(this.in, this.codebooks, this.finalY[c]);
        }
        System.arraycopy(this.zero, 0, this.reallyZero, 0, this.channels);
        for (i = 0; i < map.couplingSteps; ++i) {
            if (this.zero[map.magnitude[i]] && this.zero[map.angle[i]]) continue;
            this.zero[map.magnitude[i]] = false;
            this.zero[map.angle[i]] = false;
        }
        for (int sub = 0; sub < map.submaps; ++sub) {
            int count = 0;
            for (int c2 = 0; c2 < this.channels; ++c2) {
                if (map.mux[c2] != sub) continue;
                ++count;
            }
            float[][] buffers = new float[count][];
            boolean[] skip = new boolean[count];
            int k = 0;
            for (int c3 = 0; c3 < this.channels; ++c3) {
                if (map.mux[c3] != sub) continue;
                buffers[k] = this.block[c3];
                skip[k] = this.zero[c3];
                ++k;
            }
            this.residues[map.submapResidue[sub]].decode(this.in, this.codebooks, buffers, skip, n2);
        }
        for (i = map.couplingSteps - 1; i >= 0; --i) {
            float[] m = this.block[map.magnitude[i]];
            float[] a = this.block[map.angle[i]];
            for (int j = 0; j < n2; ++j) {
                float a2;
                float m2;
                float mv = m[j];
                float av = a[j];
                if (mv > 0.0f) {
                    if (av > 0.0f) {
                        m2 = mv;
                        a2 = mv - av;
                    } else {
                        a2 = mv;
                        m2 = mv + av;
                    }
                } else if (av > 0.0f) {
                    m2 = mv;
                    a2 = mv + av;
                } else {
                    a2 = mv;
                    m2 = mv - av;
                }
                m[j] = m2;
                a[j] = a2;
            }
        }
        for (c = 0; c < this.channels; ++c) {
            float[] buffer = this.block[c];
            if (this.reallyZero[c]) {
                Arrays.fill(buffer, 0, n2, 0.0f);
                continue;
            }
            this.floors[map.submapFloor[map.mux[c]]].apply(buffer, this.finalY[c], n2);
        }
        if (mode.blockflag == 1 && !prevLong) {
            leftStart = n / 4 - this.blocksize[0] / 4;
            leftEnd = n / 4 + this.blocksize[0] / 4;
        } else {
            leftStart = 0;
            leftEnd = n2;
        }
        if (mode.blockflag == 1 && !nextLong) {
            rightStart = n * 3 / 4 - this.blocksize[0] / 4;
            rightEnd = n * 3 / 4 + this.blocksize[0] / 4;
        } else {
            rightStart = n2;
            rightEnd = n;
        }
        float[] leftWindow = leftEnd - leftStart == this.blocksize[0] / 2 ? this.windows[1][0] : this.windows[1][1];
        float[] rightWindow = rightEnd - rightStart == this.blocksize[0] / 2 ? this.windows[1][0] : this.windows[1][1];
        float[] spectrum = new float[n2];
        for (int c4 = 0; c4 < this.channels; ++c4) {
            int i2;
            System.arraycopy(this.block[c4], 0, spectrum, 0, n2);
            this.imdct[mode.blockflag].transform(spectrum, 0, this.block[c4], 0);
            float[] b = this.block[c4];
            for (i2 = 0; i2 < leftStart; ++i2) {
                b[i2] = 0.0f;
            }
            for (i2 = leftStart; i2 < leftEnd; ++i2) {
                int n3 = i2;
                b[n3] = b[n3] * leftWindow[i2 - leftStart];
            }
            for (i2 = rightStart; i2 < rightEnd; ++i2) {
                int n4 = i2;
                b[n4] = b[n4] * rightWindow[rightEnd - 1 - i2];
            }
            for (i2 = rightEnd; i2 < n; ++i2) {
                b[i2] = 0.0f;
            }
        }
        int produced = 0;
        if (this.previousN > 0) {
            int length = this.previousN / 4 + n / 4;
            int curStart = n / 4 - this.previousN / 4;
            produced = Math.min(length, out[0].length);
            for (int k = 0; k < produced; ++k) {
                float right;
                int j = curStart + k;
                int p = this.previousN / 2 + k;
                float left = this.mix(0, j, p);
                float f = right = this.channels > 1 ? this.mix(1, j, p) : left;
                if (this.channels > 2) {
                    float extra = 0.0f;
                    for (int c5 = 2; c5 < this.channels; ++c5) {
                        extra += this.mix(c5, j, p) * 0.7071f;
                    }
                    left = (left + extra) * 0.5f;
                    right = (right + extra) * 0.5f;
                }
                out[0][k] = left;
                if (out.length <= 1) continue;
                out[1][k] = this.outChannels == 1 ? left : right;
            }
        }
        for (int c6 = 0; c6 < this.channels; ++c6) {
            System.arraycopy(this.block[c6], 0, this.previous[c6], 0, n);
        }
        this.previousN = n;
        return produced;
    }

    private float mix(int c, int j, int p) {
        float v = 0.0f;
        if (j >= 0 && j < this.blocksize[1]) {
            v += this.block[c][j];
        }
        if (p < this.previousN) {
            v += this.previous[c][p];
        }
        return v;
    }

    static int ilog(int value) {
        return value <= 0 ? 0 : 32 - Integer.numberOfLeadingZeros(value);
    }

    static float float32Unpack(int x) {
        int mantissa = x & 0x1FFFFF;
        int sign = x & Integer.MIN_VALUE;
        int exponent = (x & 0x7FE00000) >>> 21;
        double value = sign != 0 ? (double)(-mantissa) : (double)mantissa;
        return (float)(value * Math.pow(2.0, exponent - 788));
    }

    static final class Bits
    implements BitSource {
        private byte[] data;
        private int at;
        private int end;
        private int bit;
        private boolean exhausted;

        Bits() {
        }

        Bits reset(byte[] data, int offset, int length) {
            this.data = data;
            this.at = offset;
            this.end = offset + length;
            this.bit = 0;
            this.exhausted = false;
            return this;
        }

        @Override
        public int bit() {
            if (this.at >= this.end) {
                this.exhausted = true;
                return 0;
            }
            int value = this.data[this.at] >> this.bit & 1;
            if (++this.bit == 8) {
                this.bit = 0;
                ++this.at;
            }
            return value;
        }

        int read(int count) {
            int value = 0;
            for (int i = 0; i < count; ++i) {
                value |= this.bit() << i;
            }
            return value;
        }

        void skipBytes(int count) {
            this.at += count;
        }

        boolean exhausted() {
            return this.exhausted;
        }
    }

    private static final class Codebook {
        final int dimensions;
        final int entries;
        final HuffmanTree tree;
        final int single;
        final float[] vectors;

        Codebook(Bits s) throws IOException {
            if (s.read(24) != 5653314) {
                throw new IOException("Bad Vorbis codebook sync");
            }
            this.dimensions = s.read(16);
            this.entries = s.read(24);
            int[] lengths = new int[this.entries];
            if (s.read(1) == 0) {
                boolean sparse = s.read(1) == 1;
                for (int i = 0; i < this.entries; ++i) {
                    if (sparse && s.read(1) != 1) continue;
                    lengths[i] = s.read(5) + 1;
                }
            } else {
                int current = 0;
                int length = s.read(5) + 1;
                while (current < this.entries) {
                    int number = s.read(VorbisDecoder.ilog(this.entries - current));
                    if (current + number > this.entries || length > 32) {
                        throw new IOException("Bad Vorbis codebook lengths");
                    }
                    for (int i = 0; i < number; ++i) {
                        lengths[current + i] = length;
                    }
                    current += number;
                    ++length;
                }
            }
            int used = 0;
            int last = -1;
            for (int i = 0; i < this.entries; ++i) {
                if (lengths[i] <= 0) continue;
                ++used;
                last = i;
            }
            this.single = used == 1 ? last : -1;
            this.tree = used > 1 ? new HuffmanTree(Codebook.codewords(lengths), lengths) : null;
            int lookup = s.read(4);
            if (lookup == 1 || lookup == 2) {
                float min = VorbisDecoder.float32Unpack(s.read(32));
                float delta = VorbisDecoder.float32Unpack(s.read(32));
                int valueBits = s.read(4) + 1;
                boolean sequence = s.read(1) == 1;
                int values = lookup == 1 ? Codebook.lookup1(this.entries, this.dimensions) : this.entries * this.dimensions;
                int[] multiplicands = new int[values];
                for (int i = 0; i < values; ++i) {
                    multiplicands[i] = s.read(valueBits);
                }
                this.vectors = new float[this.entries * this.dimensions];
                for (int e = 0; e < this.entries; ++e) {
                    float lastValue = 0.0f;
                    int divisor = 1;
                    for (int d = 0; d < this.dimensions; ++d) {
                        float v;
                        int offset = lookup == 1 ? e / divisor % values : e * this.dimensions + d;
                        this.vectors[e * this.dimensions + d] = v = (float)multiplicands[offset] * delta + min + lastValue;
                        if (sequence) {
                            lastValue = v;
                        }
                        if (lookup != 1) continue;
                        divisor *= values;
                    }
                }
            } else if (lookup == 0) {
                this.vectors = null;
            } else {
                throw new IOException("Bad Vorbis codebook lookup type " + lookup);
            }
        }

        private static int lookup1(int entries, int dimensions) {
            int r = (int)Math.floor(Math.exp(Math.log(entries) / (double)dimensions));
            while (Math.pow(r + 1, dimensions) <= (double)entries) {
                ++r;
            }
            while (r > 0 && Math.pow(r, dimensions) > (double)entries) {
                --r;
            }
            return r;
        }

        private static int[] codewords(int[] lengths) throws IOException {
            int i;
            int k;
            int[] codes = new int[lengths.length];
            long[] available = new long[33];
            for (k = 0; k < lengths.length && lengths[k] == 0; ++k) {
            }
            if (k == lengths.length) {
                return codes;
            }
            codes[k] = 0;
            for (i = 1; i <= lengths[k]; ++i) {
                available[i] = 1L << 32 - i;
            }
            for (i = k + 1; i < lengths.length; ++i) {
                int z = lengths[i];
                if (z == 0) continue;
                while (z > 0 && available[z] == 0L) {
                    --z;
                }
                if (z == 0) {
                    throw new IOException("A Vorbis codebook is overspecified");
                }
                long res = available[z];
                available[z] = 0L;
                codes[i] = (int)(res >>> 32 - lengths[i]);
                for (int y = lengths[i]; y > z; --y) {
                    available[y] = res + (1L << 32 - y);
                }
            }
            return codes;
        }

        int decode(Bits in) {
            if (this.single >= 0) {
                in.bit();
                return in.exhausted() ? -1 : this.single;
            }
            if (this.tree == null) {
                return -1;
            }
            int entry = this.tree.decode(in);
            return in.exhausted() ? -1 : entry;
        }
    }

    private static final class Floor1 {
        final int partitions;
        final int[] partitionClass;
        final int[] classDimensions = new int[16];
        final int[] classSubclasses = new int[16];
        final int[] classMasterbooks = new int[16];
        final int[][] subclassBooks = new int[16][8];
        final int multiplier;
        final int[] x;
        final int values;
        final int[] sorted;
        final int[] low;
        final int[] high;

        Floor1(Bits s) throws IOException {
            int i;
            this.partitions = s.read(5);
            this.partitionClass = new int[this.partitions];
            int maxClass = -1;
            for (int i2 = 0; i2 < this.partitions; ++i2) {
                this.partitionClass[i2] = s.read(4);
                maxClass = Math.max(maxClass, this.partitionClass[i2]);
            }
            for (int c = 0; c <= maxClass; ++c) {
                this.classDimensions[c] = s.read(3) + 1;
                this.classSubclasses[c] = s.read(2);
                if (this.classSubclasses[c] != 0) {
                    this.classMasterbooks[c] = s.read(8);
                }
                for (int j = 0; j < 1 << this.classSubclasses[c]; ++j) {
                    this.subclassBooks[c][j] = s.read(8) - 1;
                }
            }
            this.multiplier = s.read(2) + 1;
            int rangeBits = s.read(4);
            int[] list = new int[4098];
            int count = 2;
            list[0] = 0;
            list[1] = 1 << rangeBits;
            for (int i3 = 0; i3 < this.partitions; ++i3) {
                int dims = this.classDimensions[this.partitionClass[i3]];
                for (int j = 0; j < dims; ++j) {
                    list[count++] = s.read(rangeBits);
                }
            }
            this.x = Arrays.copyOf(list, count);
            this.values = count;
            if (this.values > 65) {
                throw new IOException("A Vorbis floor lists too many points");
            }
            Integer[] order = new Integer[this.values];
            for (i = 0; i < this.values; ++i) {
                order[i] = i;
            }
            Arrays.sort(order, (a, b) -> Integer.compare(this.x[a], this.x[b]));
            this.sorted = new int[this.values];
            for (i = 0; i < this.values; ++i) {
                this.sorted[i] = order[i];
            }
            this.low = new int[this.values];
            this.high = new int[this.values];
            for (i = 2; i < this.values; ++i) {
                int lo = 0;
                int hi = 1;
                int loX = -1;
                int hiX = Integer.MAX_VALUE;
                for (int j = 0; j < i; ++j) {
                    if (this.x[j] > loX && this.x[j] < this.x[i]) {
                        loX = this.x[j];
                        lo = j;
                    }
                    if (this.x[j] >= hiX || this.x[j] <= this.x[i]) continue;
                    hiX = this.x[j];
                    hi = j;
                }
                this.low[i] = lo;
                this.high[i] = hi;
            }
        }

        boolean decode(Bits in, Codebook[] books, int[] y) {
            int i;
            if (in.read(1) == 0) {
                return false;
            }
            int range = FLOOR1_RANGE[this.multiplier - 1];
            int bits = VorbisDecoder.ilog(range - 1);
            y[0] = in.read(bits);
            y[1] = in.read(bits);
            int offset = 2;
            for (int i2 = 0; i2 < this.partitions; ++i2) {
                int c = this.partitionClass[i2];
                int dims = this.classDimensions[c];
                int cbits = this.classSubclasses[c];
                int csub = (1 << cbits) - 1;
                int cval = 0;
                if (cbits > 0 && (cval = books[this.classMasterbooks[c]].decode(in)) < 0) {
                    return false;
                }
                for (int k = 0; k < dims; ++k) {
                    int book = this.subclassBooks[c][cval & csub];
                    cval >>= cbits;
                    if (book >= 0) {
                        int v = books[book].decode(in);
                        if (v < 0) {
                            return false;
                        }
                        y[offset++] = v;
                        continue;
                    }
                    y[offset++] = 0;
                }
            }
            if (in.exhausted()) {
                return false;
            }
            boolean[] step2 = new boolean[this.values];
            step2[0] = true;
            step2[1] = true;
            for (i = 2; i < this.values; ++i) {
                int lo = this.low[i];
                int hi = this.high[i];
                int predicted = Floor1.predict(this.x[i], this.x[lo], this.x[hi], y[lo], y[hi]);
                int val = y[i];
                int highroom = range - predicted;
                int lowroom = predicted;
                int room = (highroom < lowroom ? highroom : lowroom) * 2;
                if (val != 0) {
                    step2[lo] = true;
                    step2[hi] = true;
                    step2[i] = true;
                    if (val >= room) {
                        y[i] = highroom > lowroom ? val - lowroom + predicted : predicted - val + highroom - 1;
                        continue;
                    }
                    y[i] = (val & 1) != 0 ? predicted - (val + 1 >> 1) : predicted + (val >> 1);
                    continue;
                }
                y[i] = predicted;
            }
            for (i = 0; i < this.values; ++i) {
                if (step2[i]) continue;
                y[i] = -1;
            }
            return true;
        }

        void apply(float[] target, int[] y, int n2) {
            int lx = 0;
            int ly = y[0] * this.multiplier;
            for (int q = 1; q < this.values; ++q) {
                int j = this.sorted[q];
                if (y[j] < 0) continue;
                int hy = y[j] * this.multiplier;
                int hx = this.x[j];
                if (lx != hx) {
                    Floor1.line(target, lx, ly, hx, hy, n2);
                }
                lx = hx;
                ly = hy;
            }
            int j = lx;
            while (j < n2) {
                int n = j++;
                target[n] = target[n] * INVERSE_DB[ly & 0xFF];
            }
        }

        private static int predict(int px, int x0, int x1, int y0, int y1) {
            int dy = y1 - y0;
            int adx = x1 - x0;
            int err = Math.abs(dy) * (px - x0);
            int off = err / adx;
            return dy < 0 ? y0 - off : y0 + off;
        }

        private static void line(float[] out, int x0, int y0, int x1, int y1, int n) {
            int dy = y1 - y0;
            int adx = x1 - x0;
            int ady = Math.abs(dy);
            int base = dy / adx;
            int sy = dy < 0 ? base - 1 : base + 1;
            int x = x0;
            int y = y0;
            int err = 0;
            ady -= Math.abs(base) * adx;
            if (x1 > n) {
                x1 = n;
            }
            if (x < x1) {
                int n2 = x++;
                out[n2] = out[n2] * INVERSE_DB[y & 0xFF];
                while (x < x1) {
                    if ((err += ady) >= adx) {
                        err -= adx;
                        y += sy;
                    } else {
                        y += base;
                    }
                    int n3 = x++;
                    out[n3] = out[n3] * INVERSE_DB[y & 0xFF];
                }
            }
        }
    }

    private static final class Residue {
        final int type;
        final int begin;
        final int end;
        final int partitionSize;
        final int classifications;
        final int classbook;
        final int[][] books;

        Residue(Bits s) throws IOException {
            int i;
            this.type = s.read(16);
            if (this.type > 2) {
                throw new IOException("Bad Vorbis residue type " + this.type);
            }
            this.begin = s.read(24);
            this.end = s.read(24);
            this.partitionSize = s.read(24) + 1;
            this.classifications = s.read(6) + 1;
            this.classbook = s.read(8);
            int[] cascade = new int[this.classifications];
            for (i = 0; i < this.classifications; ++i) {
                int lowBits = s.read(3);
                int highBits = s.read(1) == 1 ? s.read(5) : 0;
                cascade[i] = highBits * 8 + lowBits;
            }
            this.books = new int[this.classifications][8];
            for (i = 0; i < this.classifications; ++i) {
                for (int j = 0; j < 8; ++j) {
                    this.books[i][j] = (cascade[i] & 1 << j) != 0 ? s.read(8) : -1;
                }
            }
        }

        void decode(Bits in, Codebook[] codebooks, float[][] buffers, boolean[] skip, int n2) {
            int ch = buffers.length;
            for (int c = 0; c < ch; ++c) {
                if (skip[c]) continue;
                Arrays.fill(buffers[c], 0, n2, 0.0f);
            }
            if (this.type == 2 && ch > 1) {
                boolean any = false;
                for (boolean s : skip) {
                    any |= !s;
                }
                if (!any) {
                    return;
                }
                float[] interleaved = new float[n2 * ch];
                this.decodePartitions(in, codebooks, new float[][]{interleaved}, new boolean[]{false}, n2 * ch, 1);
                for (int c = 0; c < ch; ++c) {
                    if (skip[c]) continue;
                    float[] target = buffers[c];
                    for (int j = 0; j < n2; ++j) {
                        target[j] = interleaved[j * ch + c];
                    }
                }
                return;
            }
            this.decodePartitions(in, codebooks, buffers, skip, n2, this.type == 0 ? 0 : 1);
        }

        private void decodePartitions(Bits in, Codebook[] codebooks, float[][] buffers, boolean[] skip, int size, int format) {
            int ch = buffers.length;
            int limitBegin = Math.min(this.begin, size);
            int limitEnd = Math.min(this.end, size);
            int partitions = (limitEnd - limitBegin) / this.partitionSize;
            if (partitions <= 0) {
                return;
            }
            Codebook classBook = codebooks[this.classbook];
            int perWord = classBook.dimensions;
            int[][] classes = new int[ch][partitions + perWord];
            for (int pass = 0; pass < 8; ++pass) {
                int count = 0;
                while (count < partitions) {
                    if (pass == 0) {
                        for (int c = 0; c < ch; ++c) {
                            if (skip[c]) continue;
                            int temp = classBook.decode(in);
                            if (temp < 0) {
                                return;
                            }
                            for (int i = perWord - 1; i >= 0; --i) {
                                classes[c][i + count] = temp % this.classifications;
                                temp /= this.classifications;
                            }
                        }
                    }
                    for (int i = 0; i < perWord && count < partitions; ++i, ++count) {
                        for (int c = 0; c < ch; ++c) {
                            int offset;
                            int book;
                            if (skip[c] || (book = this.books[classes[c][count]][pass]) < 0) continue;
                            Codebook vq = codebooks[book];
                            if (vq.vectors == null || this.decodeVector(in, vq, buffers[c], offset = limitBegin + count * this.partitionSize, format)) continue;
                            return;
                        }
                    }
                }
            }
        }

        private boolean decodeVector(Bits in, Codebook book, float[] target, int offset, int format) {
            int dim = book.dimensions;
            if (format == 0) {
                int step = this.partitionSize / dim;
                for (int j = 0; j < step; ++j) {
                    int entry = book.decode(in);
                    if (entry < 0) {
                        return false;
                    }
                    for (int k = 0; k < dim; ++k) {
                        int n = offset + j + k * step;
                        target[n] = target[n] + book.vectors[entry * dim + k];
                    }
                }
            } else {
                int i = 0;
                while (i < this.partitionSize) {
                    int entry = book.decode(in);
                    if (entry < 0) {
                        return false;
                    }
                    for (int k = 0; k < dim && i < this.partitionSize; ++k) {
                        int n = offset + i++;
                        target[n] = target[n] + book.vectors[entry * dim + k];
                    }
                }
            }
            return true;
        }
    }

    private static final class Mapping {
        final int submaps;
        final int couplingSteps;
        final int[] magnitude;
        final int[] angle;
        final int[] mux;
        final int[] submapFloor;
        final int[] submapResidue;

        Mapping(Bits s, int channels) throws IOException {
            if (s.read(16) != 0) {
                throw new IOException("Bad Vorbis mapping type");
            }
            int n = this.submaps = s.read(1) == 1 ? s.read(4) + 1 : 1;
            if (s.read(1) == 1) {
                this.couplingSteps = s.read(8) + 1;
                this.magnitude = new int[this.couplingSteps];
                this.angle = new int[this.couplingSteps];
                int bits = VorbisDecoder.ilog(channels - 1);
                for (int i = 0; i < this.couplingSteps; ++i) {
                    this.magnitude[i] = s.read(bits);
                    this.angle[i] = s.read(bits);
                    if (this.magnitude[i] < channels && this.angle[i] < channels && this.magnitude[i] != this.angle[i]) continue;
                    throw new IOException("Bad Vorbis channel coupling");
                }
            } else {
                this.couplingSteps = 0;
                this.magnitude = new int[0];
                this.angle = new int[0];
            }
            if (s.read(2) != 0) {
                throw new IOException("Bad Vorbis mapping reserved bits");
            }
            this.mux = new int[channels];
            if (this.submaps > 1) {
                for (int c = 0; c < channels; ++c) {
                    this.mux[c] = s.read(4);
                    if (this.mux[c] < this.submaps) continue;
                    throw new IOException("Bad Vorbis channel mux");
                }
            }
            this.submapFloor = new int[this.submaps];
            this.submapResidue = new int[this.submaps];
            for (int i = 0; i < this.submaps; ++i) {
                s.read(8);
                this.submapFloor[i] = s.read(8);
                this.submapResidue[i] = s.read(8);
            }
        }
    }

    private static final class Mode {
        int blockflag;
        int mapping;

        private Mode() {
        }
    }
}

