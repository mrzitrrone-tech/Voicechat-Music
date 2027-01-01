/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media.codec.opus;

final class RangeDecoder {
    static final int BITRES = 3;
    private static final int SYM_BITS = 8;
    private static final int CODE_BITS = 32;
    private static final long SYM_MAX = 255L;
    private static final long CODE_TOP = 0x80000000L;
    private static final long CODE_BOT = 0x800000L;
    private static final int CODE_EXTRA = 7;
    private static final int WINDOW_SIZE = 32;
    private static final int UINT_BITS = 8;
    private static final int LAPLACE_MINP = 1;
    private static final int LAPLACE_NMIN = 16;
    private static final long[] CORRECTION = new long[]{35733L, 38967L, 42495L, 46340L, 50535L, 55109L, 60097L, 65535L};
    byte[] buf;
    int base;
    int storage;
    int endOffs;
    long endWindow;
    int nendBits;
    int nbitsTotal;
    int offs;
    long rng;
    long val;
    long ext;
    int rem;
    boolean error;

    RangeDecoder() {
    }

    void init(byte[] data, int offset, int length) {
        this.buf = data;
        this.base = offset;
        this.storage = length;
        this.endOffs = 0;
        this.endWindow = 0L;
        this.nendBits = 0;
        this.nbitsTotal = 9;
        this.offs = 0;
        this.rng = 128L;
        this.rem = this.readByte();
        this.val = this.rng - 1L - (long)(this.rem >> 1);
        this.error = false;
        this.normalize();
    }

    private int readByte() {
        return this.offs < this.storage ? this.buf[this.base + this.offs++] & 0xFF : 0;
    }

    private int readByteFromEnd() {
        return this.endOffs < this.storage ? this.buf[this.base + this.storage - ++this.endOffs] & 0xFF : 0;
    }

    private void normalize() {
        while (this.rng <= 0x800000L) {
            this.nbitsTotal += 8;
            this.rng = this.rng << 8 & 0xFFFFFFFFL;
            int sym = this.rem;
            this.rem = this.readByte();
            sym = (sym << 8 | this.rem) >> 1;
            this.val = (this.val << 8) + (0xFFL & (long)(~sym)) & Integer.MAX_VALUE;
        }
    }

    int decode(int ft) {
        this.ext = this.rng / (long)ft;
        long s = this.val / this.ext;
        return (int)((long)ft - Math.min(s + 1L, (long)ft));
    }

    int decodeBin(int bits) {
        this.ext = this.rng >>> bits;
        long s = this.val / this.ext;
        return (int)((1L << bits) - Math.min(s + 1L, 1L << bits));
    }

    void update(int fl, int fh, int ft) {
        long s = this.ext * (long)(ft - fh) & 0xFFFFFFFFL;
        this.val -= s;
        this.rng = fl > 0 ? this.ext * (long)(fh - fl) & 0xFFFFFFFFL : this.rng - s;
        this.normalize();
    }

    boolean bitLogp(int logp) {
        boolean ret;
        long d = this.val;
        long r = this.rng;
        long s = r >>> logp;
        boolean bl = ret = d < s;
        if (!ret) {
            this.val = d - s;
        }
        this.rng = ret ? s : r - s;
        this.normalize();
        return ret;
    }

    int icdf(int[] icdf, int offset, int ftb) {
        long t;
        long s = this.rng;
        long d = this.val;
        long r = s >>> ftb;
        int ret = -1;
        do {
            t = s;
        } while (d < (s = r * (long)icdf[offset + ++ret]));
        this.val = d - s;
        this.rng = t - s;
        this.normalize();
        return ret;
    }

    int icdf(int[] icdf, int ftb) {
        return this.icdf(icdf, 0, ftb);
    }

    long uint(long ft) {
        int ftb;
        if ((ftb = RangeDecoder.ilog(--ft)) > 8) {
            int f = (int)(ft >>> (ftb -= 8)) + 1;
            int s = this.decode(f);
            this.update(s, s + 1, f);
            long t = (long)s << ftb | (long)this.bits(ftb);
            if (t <= ft) {
                return t;
            }
            this.error = true;
            return ft;
        }
        int s = this.decode((int)(++ft));
        this.update(s, s + 1, (int)ft);
        return s;
    }

    int bits(int count) {
        long window = this.endWindow;
        int available = this.nendBits;
        if (available < count) {
            do {
                window |= (long)this.readByteFromEnd() << available;
            } while ((available += 8) <= 24);
        }
        int ret = (int)(window & (1L << count) - 1L);
        this.endWindow = window >>>= count;
        this.nendBits = available -= count;
        this.nbitsTotal += count;
        return ret;
    }

    int tell() {
        return this.nbitsTotal - RangeDecoder.ilog(this.rng);
    }

    int tellFrac() {
        int b;
        long nbits = (long)this.nbitsTotal << 3;
        int l = RangeDecoder.ilog(this.rng);
        long r = this.rng >>> l - 16;
        if (r > CORRECTION[b = (int)((r >>> 12) - 8L)]) {
            ++b;
        }
        l = (l << 3) + b;
        return (int)(nbits - (long)l);
    }

    int laplace(int fs, int decay) {
        int val = 0;
        int fm = this.decodeBin(15);
        int fl = 0;
        if (fm >= fs) {
            ++val;
            fl = fs;
            fs = RangeDecoder.freq1(fs, decay) + 1;
            while (fs > 1 && fm >= fl + 2 * fs) {
                fl += (fs *= 2);
                fs = (fs - 2) * decay >> 15;
                ++fs;
                ++val;
            }
            if (fs <= 1) {
                int di = fm - fl >> 1;
                val += di;
                fl += 2 * di * 1;
            }
            if (fm < fl + fs) {
                val = -val;
            } else {
                fl += fs;
            }
        }
        this.update(fl, Math.min(fl + fs, 32768), 32768);
        return val;
    }

    private static int freq1(int fs0, int decay) {
        int ft = 32736 - fs0;
        return (int)((long)ft * (long)(16384 - decay) >> 15);
    }

    static int ilog(long value) {
        return value == 0L ? 0 : 64 - Long.numberOfLeadingZeros(value);
    }
}

