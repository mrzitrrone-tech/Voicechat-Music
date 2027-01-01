/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.youtube;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

public final class Protobuf {
    static final int WIRE_VARINT = 0;
    static final int WIRE_FIXED64 = 1;
    static final int WIRE_BYTES = 2;
    static final int WIRE_FIXED32 = 5;

    private Protobuf() {
    }

    public static final class Reader {
        private final byte[] data;
        private final int end;
        private int pos;
        private int field;
        private int wireType;
        private long varint;
        private int chunkStart;
        private int chunkLength;

        public Reader(byte[] data) {
            this(data, 0, data.length);
        }

        public Reader(byte[] data, int offset, int length) {
            this.data = data;
            this.pos = offset;
            this.end = offset + length;
        }

        public boolean next() {
            if (this.pos >= this.end) {
                return false;
            }
            long tag = this.readVarint();
            this.field = (int)(tag >>> 3);
            this.wireType = (int)(tag & 7L);
            switch (this.wireType) {
                case 0: {
                    this.varint = this.readVarint();
                    break;
                }
                case 1: {
                    this.varint = this.readFixed(8);
                    break;
                }
                case 5: {
                    this.varint = this.readFixed(4);
                    break;
                }
                case 2: {
                    this.chunkLength = (int)this.readVarint();
                    this.chunkStart = this.pos;
                    if (this.chunkLength < 0 || this.pos + this.chunkLength > this.end) {
                        throw new IllegalArgumentException("Length-delimited field runs past the message");
                    }
                    this.pos += this.chunkLength;
                    break;
                }
                default: {
                    throw new IllegalArgumentException("Unknown protobuf wire type " + this.wireType);
                }
            }
            return true;
        }

        public int field() {
            return this.field;
        }

        public long longValue() {
            return this.varint;
        }

        public int intValue() {
            return (int)this.varint;
        }

        public boolean boolValue() {
            return this.varint != 0L;
        }

        public byte[] bytesValue() {
            byte[] copy = new byte[this.chunkLength];
            System.arraycopy(this.data, this.chunkStart, copy, 0, this.chunkLength);
            return copy;
        }

        public String stringValue() {
            return new String(this.data, this.chunkStart, this.chunkLength, StandardCharsets.UTF_8);
        }

        public Reader messageValue() {
            return new Reader(this.data, this.chunkStart, this.chunkLength);
        }

        private long readVarint() {
            long result = 0L;
            int shift = 0;
            do {
                if (this.pos >= this.end) {
                    throw new IllegalArgumentException("Truncated varint");
                }
                int b = this.data[this.pos++] & 0xFF;
                result |= (long)(b & 0x7F) << shift;
                if ((b & 0x80) != 0) continue;
                return result;
            } while ((shift += 7) <= 63);
            throw new IllegalArgumentException("Varint longer than 64 bits");
        }

        private long readFixed(int width) {
            if (this.pos + width > this.end) {
                throw new IllegalArgumentException("Truncated fixed-width field");
            }
            long result = 0L;
            for (int i = 0; i < width; ++i) {
                result |= (long)(this.data[this.pos++] & 0xFF) << 8 * i;
            }
            return result;
        }
    }

    public static final class Writer {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        public Writer varint(int field, long value) {
            this.tag(field, 0);
            this.writeVarint(value);
            return this;
        }

        public Writer bool(int field, boolean value) {
            return this.varint(field, value ? 1L : 0L);
        }

        public Writer float32(int field, float value) {
            this.tag(field, 5);
            int bits = Float.floatToIntBits(value);
            for (int i = 0; i < 4; ++i) {
                this.out.write(bits >>> 8 * i & 0xFF);
            }
            return this;
        }

        public Writer bytes(int field, byte[] value) {
            if (value == null) {
                return this;
            }
            this.tag(field, 2);
            this.writeVarint(value.length);
            this.out.write(value, 0, value.length);
            return this;
        }

        public Writer string(int field, String value) {
            if (value == null) {
                return this;
            }
            return this.bytes(field, value.getBytes(StandardCharsets.UTF_8));
        }

        public Writer message(int field, Writer value) {
            if (value == null) {
                return this;
            }
            return this.bytes(field, value.toByteArray());
        }

        public byte[] toByteArray() {
            return this.out.toByteArray();
        }

        private void tag(int field, int wireType) {
            this.writeVarint((long)field << 3 | (long)wireType);
        }

        private void writeVarint(long value) {
            long remaining = value;
            while ((remaining & 0xFFFFFFFFFFFFFF80L) != 0L) {
                this.out.write((int)(remaining & 0x7FL | 0x80L));
                remaining >>>= 7;
            }
            this.out.write((int)remaining);
        }
    }
}

