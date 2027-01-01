/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media.codec.opus;

import dev.valkdz.cdisc.audio.media.codec.opus.CeltMode;
import dev.valkdz.cdisc.audio.media.codec.opus.RangeDecoder;
import java.util.Objects;

final class Rate {
    static final int MAX_FINE_BITS = 8;
    static final int FINE_OFFSET = 21;
    static final int QTHETA_OFFSET = 4;
    static final int QTHETA_OFFSET_TWOPHASE = 16;
    static final int LOG_MAX_PSEUDO = 6;
    private static final int ALLOC_STEPS = 6;
    private static final int BITRES = 3;
    private static final int[] LOG2_FRAC_TABLE = new int[]{0, 8, 13, 16, 19, 21, 23, 24, 26, 27, 28, 29, 30, 31, 32, 32, 33, 34, 34, 35, 36, 36, 37, 37};

    private Rate() {
    }

    static int getPulses(int i) {
        return i < 8 ? i : 8 + (i & 7) << (i >> 3) - 1;
    }

    static int bits2pulses(CeltMode m, int band, int lm, int bits) {
        int[] nArray = m.cacheIndex;
        Objects.requireNonNull(m);
        int cache = nArray[++lm * 21 + band];
        int lo = 0;
        int hi = m.cacheBits[cache];
        --bits;
        for (int i = 0; i < 6; ++i) {
            int mid = lo + hi + 1 >> 1;
            if (m.cacheBits[cache + mid] >= bits) {
                hi = mid;
                continue;
            }
            lo = mid;
        }
        int low = lo == 0 ? -1 : m.cacheBits[cache + lo];
        return bits - low <= m.cacheBits[cache + hi] - bits ? lo : hi;
    }

    static int pulses2bits(CeltMode m, int band, int lm, int pulses) {
        int[] nArray = m.cacheIndex;
        Objects.requireNonNull(m);
        int cache = nArray[++lm * 21 + band];
        return pulses == 0 ? 0 : m.cacheBits[cache + pulses] + 1;
    }

    static void compute(CeltMode m, int start, int end, int[] offsets, int[] cap, int allocTrim, int total, int[] pulses, int[] ebits, int[] finePriority, int c, int lm, RangeDecoder ec, Allocation out) {
        total = Math.max(total, 0);
        Objects.requireNonNull(m);
        int len = 21;
        int skipStart = start;
        int skipRsv = total >= 8 ? 8 : 0;
        total -= skipRsv;
        int intensityRsv = 0;
        int dualStereoRsv = 0;
        if (c == 2) {
            intensityRsv = LOG2_FRAC_TABLE[end - start];
            if (intensityRsv > total) {
                intensityRsv = 0;
            } else {
                dualStereoRsv = (total -= intensityRsv) >= 8 ? 8 : 0;
                total -= dualStereoRsv;
            }
        }
        int[] bits1 = new int[len];
        int[] bits2 = new int[len];
        int[] thresh = new int[len];
        int[] trimOffset = new int[len];
        for (int j = start; j < end; ++j) {
            int width = m.eBands[j + 1] - m.eBands[j];
            thresh[j] = Math.max(c << 3, 3 * width << lm << 3 >> 4);
            trimOffset[j] = c * width * (allocTrim - 5 - lm) * (end - j - 1) * (1 << lm + 3) >> 6;
            if (width << lm != 1) continue;
            int n = j;
            trimOffset[n] = trimOffset[n] - (c << 3);
        }
        int lo = 1;
        int hi = m.nbAllocVectors - 1;
        do {
            boolean done = false;
            int psum = 0;
            int mid = lo + hi >> 1;
            int j = end;
            while (j-- > start) {
                int n = m.eBands[j + 1] - m.eBands[j];
                int bitsj = c * n * m.allocVectors[mid * len + j] << lm >> 2;
                if (bitsj > 0) {
                    bitsj = Math.max(0, bitsj + trimOffset[j]);
                }
                if ((bitsj += offsets[j]) >= thresh[j] || done) {
                    done = true;
                    psum += Math.min(bitsj, cap[j]);
                    continue;
                }
                if (bitsj < c << 3) continue;
                psum += c << 3;
            }
            if (psum > total) {
                hi = mid - 1;
                continue;
            }
            lo = mid + 1;
        } while (lo <= hi);
        hi = lo--;
        for (int j = start; j < end; ++j) {
            int bits2j;
            int n = m.eBands[j + 1] - m.eBands[j];
            int bits1j = c * n * m.allocVectors[lo * len + j] << lm >> 2;
            int n2 = bits2j = hi >= m.nbAllocVectors ? cap[j] : c * n * m.allocVectors[hi * len + j] << lm >> 2;
            if (bits1j > 0) {
                bits1j = Math.max(0, bits1j + trimOffset[j]);
            }
            if (bits2j > 0) {
                bits2j = Math.max(0, bits2j + trimOffset[j]);
            }
            if (lo > 0) {
                bits1j += offsets[j];
            }
            bits2j += offsets[j];
            if (offsets[j] > 0) {
                skipStart = j;
            }
            bits2j = Math.max(0, bits2j - bits1j);
            bits1[j] = bits1j;
            bits2[j] = bits2j;
        }
        Rate.interpBits2Pulses(m, start, end, skipStart, bits1, bits2, thresh, cap, total, skipRsv, intensityRsv, dualStereoRsv, pulses, ebits, finePriority, c, lm, ec, out);
    }

    private static void interpBits2Pulses(CeltMode m, int start, int end, int skipStart, int[] bits1, int[] bits2, int[] thresh, int[] cap, int total, int skipRsv, int intensityRsv, int dualStereoRsv, int[] bits, int[] ebits, int[] finePriority, int c, int lm, RangeDecoder ec, Allocation out) {
        int j;
        int j2;
        int psum;
        int allocFloor = c << 3;
        int stereo = c > 1 ? 1 : 0;
        int logM = lm << 3;
        int lo = 0;
        int hi = 64;
        for (int i = 0; i < 6; ++i) {
            int mid = lo + hi >> 1;
            psum = 0;
            boolean done = false;
            int j3 = end;
            while (j3-- > start) {
                int tmp = bits1[j3] + (mid * bits2[j3] >> 6);
                if (tmp >= thresh[j3] || done) {
                    done = true;
                    psum += Math.min(tmp, cap[j3]);
                    continue;
                }
                if (tmp < allocFloor) continue;
                psum += allocFloor;
            }
            if (psum > total) {
                hi = mid;
                continue;
            }
            lo = mid;
        }
        psum = 0;
        boolean done = false;
        int j4 = end;
        while (j4-- > start) {
            int tmp = bits1[j4] + (lo * bits2[j4] >> 6);
            if (tmp < thresh[j4] && !done) {
                tmp = tmp >= allocFloor ? allocFloor : 0;
            } else {
                done = true;
            }
            bits[j4] = tmp = Math.min(tmp, cap[j4]);
            psum += tmp;
        }
        int codedBands = end;
        while (true) {
            int rem;
            int bandWidth;
            int j5;
            if ((j5 = codedBands - 1) <= skipStart) {
                total += skipRsv;
                break;
            }
            int left = total - psum;
            int percoeff = Integer.divideUnsigned(left, m.eBands[codedBands] - m.eBands[start]);
            int bandBits = bits[j5] + percoeff * (bandWidth = m.eBands[codedBands] - m.eBands[j5]) + (rem = Math.max((left -= (m.eBands[codedBands] - m.eBands[start]) * percoeff) - (m.eBands[j5] - m.eBands[start]), 0));
            if (bandBits >= Math.max(thresh[j5], allocFloor + 8)) {
                if (ec.bitLogp(1)) break;
                psum += 8;
                bandBits -= 8;
            }
            psum -= bits[j5] + intensityRsv;
            if (intensityRsv > 0) {
                intensityRsv = LOG2_FRAC_TABLE[j5 - start];
            }
            psum += intensityRsv;
            if (bandBits >= allocFloor) {
                psum += allocFloor;
                bits[j5] = allocFloor;
            } else {
                bits[j5] = 0;
            }
            --codedBands;
        }
        out.intensity = intensityRsv > 0 ? start + (int)ec.uint(codedBands + 1 - start) : 0;
        if (out.intensity <= start) {
            total += dualStereoRsv;
            dualStereoRsv = 0;
        }
        out.dualStereo = dualStereoRsv > 0 && ec.bitLogp(1) ? 1 : 0;
        int left = total - psum;
        int percoeff = Integer.divideUnsigned(left, m.eBands[codedBands] - m.eBands[start]);
        left -= (m.eBands[codedBands] - m.eBands[start]) * percoeff;
        for (j2 = start; j2 < codedBands; ++j2) {
            int n = j2;
            bits[n] = bits[n] + percoeff * (m.eBands[j2 + 1] - m.eBands[j2]);
        }
        j2 = start;
        while (j2 < codedBands) {
            int tmp = Math.min(left, m.eBands[j2 + 1] - m.eBands[j2]);
            int n = j2++;
            bits[n] = bits[n] + tmp;
            left -= tmp;
        }
        int balance = 0;
        for (j = start; j < codedBands; ++j) {
            int excess;
            int n0 = m.eBands[j + 1] - m.eBands[j];
            int n = n0 << lm;
            int bit = bits[j] + balance;
            if (n > 1) {
                excess = Math.max(bit - cap[j], 0);
                bits[j] = bit - excess;
                int den = c * n + (c == 2 && n > 2 && out.dualStereo == 0 && j < out.intensity ? 1 : 0);
                int nclogn = den * (m.logN[j] + logM);
                int offset = (nclogn >> 1) - den * 21;
                if (n == 2) {
                    offset += den << 3 >> 2;
                }
                if (bits[j] + offset < den * 2 << 3) {
                    offset += nclogn >> 2;
                } else if (bits[j] + offset < den * 3 << 3) {
                    offset += nclogn >> 3;
                }
                ebits[j] = Math.max(0, bits[j] + offset + (den << 2));
                ebits[j] = Integer.divideUnsigned(ebits[j], den) >> 3;
                if (c * ebits[j] > bits[j] >> 3) {
                    ebits[j] = bits[j] >> stereo >> 3;
                }
                ebits[j] = Math.min(ebits[j], 8);
                finePriority[j] = ebits[j] * (den << 3) >= bits[j] + offset ? 1 : 0;
                int n2 = j;
                bits[n2] = bits[n2] - (c * ebits[j] << 3);
            } else {
                excess = Math.max(0, bit - (c << 3));
                bits[j] = bit - excess;
                ebits[j] = 0;
                finePriority[j] = 1;
            }
            if (excess > 0) {
                int extraFine = Math.min(excess >> stereo + 3, 8 - ebits[j]);
                int n3 = j;
                ebits[n3] = ebits[n3] + extraFine;
                int extraBits = extraFine * c << 3;
                finePriority[j] = extraBits >= excess - balance ? 1 : 0;
                excess -= extraBits;
            }
            balance = excess;
        }
        out.balance = balance;
        while (j < end) {
            ebits[j] = bits[j] >> stereo >> 3;
            bits[j] = 0;
            finePriority[j] = ebits[j] < 1 ? 1 : 0;
            ++j;
        }
        out.codedBands = codedBands;
    }

    static final class Allocation {
        int codedBands;
        int intensity;
        int dualStereo;
        int balance;

        Allocation() {
        }
    }
}

