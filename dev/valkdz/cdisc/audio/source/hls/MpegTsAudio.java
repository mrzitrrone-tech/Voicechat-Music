/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.hls;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

final class MpegTsAudio {
    private static final int PACKET = 188;

    private MpegTsAudio() {
    }

    static boolean isTransportStream(byte[] data) {
        return data.length >= 188 && data[0] == 71 && (data.length < 376 || data[188] == 71);
    }

    static byte[] audioOf(byte[] ts) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(ts.length);
        int pmtPid = -1;
        int audioPid = -1;
        int otherType = -1;
        int at = 0;
        while (at + 188 <= ts.length) {
            block7: {
                int end;
                int payload;
                block10: {
                    int pid;
                    boolean unitStart;
                    block9: {
                        block8: {
                            if (ts[at] != 71) {
                                throw new IOException("Not an MPEG-TS segment");
                            }
                            unitStart = (ts[at + 1] & 0x40) != 0;
                            pid = (ts[at + 1] & 0x1F) << 8 | ts[at + 2] & 0xFF;
                            int adaptation = ts[at + 3] >> 4 & 3;
                            if ((adaptation & 1) == 0 || (payload = at + 4 + (adaptation == 3 ? 1 + (ts[at + 4] & 0xFF) : 0)) >= (end = at + 188)) break block7;
                            if (pid != 0 || !unitStart) break block8;
                            pmtPid = MpegTsAudio.programMapOf(ts, payload, end);
                            break block7;
                        }
                        if (pid != pmtPid || !unitStart || audioPid >= 0) break block9;
                        int[] found = MpegTsAudio.audioStreamOf(ts, payload, end);
                        audioPid = found[0];
                        otherType = found[1];
                        break block7;
                    }
                    if (pid != audioPid) break block7;
                    if (!unitStart) break block10;
                    if (payload + 9 > end) break block7;
                    payload += 9 + (ts[payload + 8] & 0xFF);
                }
                if (payload < end) {
                    out.write(ts, payload, end - payload);
                }
            }
            at += 188;
        }
        if (audioPid < 0 && otherType >= 0) {
            throw new IOException(String.format("HLS audio of stream type 0x%02x is not supported", otherType));
        }
        return out.toByteArray();
    }

    private static int programMapOf(byte[] ts, int payload, int end) {
        int table = payload + 1 + (ts[payload] & 0xFF);
        int sectionEnd = Math.min(end, table + 3 + MpegTsAudio.sectionLength(ts, table) - 4);
        int at = table + 8;
        while (at + 4 <= sectionEnd) {
            int program = (ts[at] & 0xFF) << 8 | ts[at + 1] & 0xFF;
            if (program != 0) {
                return (ts[at + 2] & 0x1F) << 8 | ts[at + 3] & 0xFF;
            }
            at += 4;
        }
        return -1;
    }

    private static int[] audioStreamOf(byte[] ts, int payload, int end) {
        int table = payload + 1 + (ts[payload] & 0xFF);
        int sectionEnd = Math.min(end, table + 3 + MpegTsAudio.sectionLength(ts, table) - 4);
        int infoLength = (ts[table + 10] & 0xF) << 8 | ts[table + 11] & 0xFF;
        int other = -1;
        int at = table + 12 + infoLength;
        while (at + 5 <= sectionEnd) {
            int type = ts[at] & 0xFF;
            int pid = (ts[at + 1] & 0x1F) << 8 | ts[at + 2] & 0xFF;
            if (type == 3 || type == 4 || type == 15) {
                return new int[]{pid, type};
            }
            if (other < 0) {
                other = type;
            }
            at += 5 + ((ts[at + 3] & 0xF) << 8 | ts[at + 4] & 0xFF);
        }
        return new int[]{-1, other};
    }

    private static int sectionLength(byte[] ts, int table) {
        return (ts[table + 1] & 0xF) << 8 | ts[table + 2] & 0xFF;
    }
}

