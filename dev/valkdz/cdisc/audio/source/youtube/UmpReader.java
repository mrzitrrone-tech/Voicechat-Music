/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.youtube;

public final class UmpReader {
    public static final int MEDIA_HEADER = 20;
    public static final int MEDIA = 21;
    public static final int MEDIA_END = 22;
    public static final int NEXT_REQUEST_POLICY = 35;
    public static final int FORMAT_INITIALIZATION_METADATA = 42;
    public static final int SABR_REDIRECT = 43;
    public static final int SABR_ERROR = 44;
    public static final int SABR_CONTEXT_UPDATE = 57;
    public static final int STREAM_PROTECTION_STATUS = 58;
    public static final int END_OF_TRACK = 62;

    private UmpReader() {
    }

    public static void forEachPart(byte[] body, PartHandler handler) {
        long size;
        for (int pos = 0; pos < body.length; pos += (int)size) {
            long type = UmpReader.readVarint(body, pos);
            if ((pos += UmpReader.widthOf(body[pos] & 0xFF)) >= body.length) {
                throw new IllegalArgumentException("UMP part type with no size after it");
            }
            size = UmpReader.readVarint(body, pos);
            pos += UmpReader.widthOf(body[pos] & 0xFF);
            if (size < 0L || (long)pos + size > (long)body.length) {
                throw new IllegalArgumentException("UMP part " + type + " claims " + size + " bytes, " + (body.length - pos) + " left");
            }
            handler.accept((int)type, body, pos, (int)size);
        }
    }

    static int widthOf(int firstByte) {
        if (firstByte < 128) {
            return 1;
        }
        if (firstByte < 192) {
            return 2;
        }
        if (firstByte < 224) {
            return 3;
        }
        if (firstByte < 240) {
            return 4;
        }
        return 5;
    }

    static long readVarint(byte[] data, int offset) {
        int first = UmpReader.byteAt(data, offset);
        int width = UmpReader.widthOf(first);
        if (offset + width > data.length) {
            throw new IllegalArgumentException("Truncated UMP varint");
        }
        return switch (width) {
            case 1 -> first;
            case 2 -> (long)(first & 0x3F) + 64L * (long)UmpReader.byteAt(data, offset + 1);
            case 3 -> (long)(first & 0x1F) + 32L * ((long)UmpReader.byteAt(data, offset + 1) + 256L * (long)UmpReader.byteAt(data, offset + 2));
            case 4 -> (long)(first & 0xF) + 16L * ((long)UmpReader.byteAt(data, offset + 1) + 256L * ((long)UmpReader.byteAt(data, offset + 2) + 256L * (long)UmpReader.byteAt(data, offset + 3)));
            default -> ((long)UmpReader.byteAt(data, offset + 1) | (long)UmpReader.byteAt(data, offset + 2) << 8 | (long)UmpReader.byteAt(data, offset + 3) << 16 | (long)UmpReader.byteAt(data, offset + 4) << 24) & 0xFFFFFFFFL;
        };
    }

    private static int byteAt(byte[] data, int offset) {
        if (offset >= data.length) {
            throw new IllegalArgumentException("Truncated UMP varint");
        }
        return data[offset] & 0xFF;
    }

    @FunctionalInterface
    public static interface PartHandler {
        public void accept(int var1, byte[] var2, int var3, int var4);
    }
}

