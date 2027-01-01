/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media.codec;

import dev.valkdz.cdisc.audio.media.codec.BitSource;
import java.util.Arrays;

final class HuffmanTree {
    private int[] left = new int[64];
    private int[] right = new int[64];
    private int count = 1;

    HuffmanTree(int[] codes, int[] bits) {
        for (int i = 0; i < codes.length; ++i) {
            if (bits[i] <= 0) continue;
            this.add(codes[i], bits[i], i);
        }
    }

    private void add(int code, int length, int symbol) {
        int node = 0;
        for (int b = length - 1; b >= 0; --b) {
            boolean one;
            boolean bl = one = (code >>> b & 1) != 0;
            if (b == 0) {
                (one ? this.right : this.left)[node] = -1 - symbol;
                return;
            }
            if ((one ? this.right : this.left)[node] <= 0) {
                if (this.count == this.left.length) {
                    this.left = Arrays.copyOf(this.left, this.count * 2);
                    this.right = Arrays.copyOf(this.right, this.count * 2);
                }
                (one ? this.right : this.left)[node] = this.count++;
            }
            node = (one ? this.right : this.left)[node];
        }
    }

    int decode(BitSource in) {
        int node = 0;
        for (int depth = 0; depth < 32; ++depth) {
            int next;
            int n = next = in.bit() != 0 ? this.right[node] : this.left[node];
            if (next < 0) {
                return -1 - next;
            }
            if (next == 0) {
                return -1;
            }
            node = next;
        }
        return -1;
    }
}

