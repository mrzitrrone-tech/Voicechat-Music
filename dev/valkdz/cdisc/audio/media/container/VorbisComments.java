/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media.container;

import dev.valkdz.cdisc.audio.media.Tags;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

final class VorbisComments {
    private VorbisComments() {
    }

    static Tags parse(byte[] data, int offset) {
        try {
            int length;
            int at = offset;
            long vendor = VorbisComments.le32(data, at);
            long count = VorbisComments.le32(data, at += 4 + (int)vendor);
            at += 4;
            String title = null;
            String artist = null;
            for (long i = 0L; i < count && at + 4 <= data.length && (length = (int)VorbisComments.le32(data, at)) >= 0 && (at += 4) + length <= data.length; ++i) {
                String entry = new String(data, at, length, StandardCharsets.UTF_8);
                at += length;
                int eq = entry.indexOf(61);
                if (eq <= 0) continue;
                String key = entry.substring(0, eq).toUpperCase(Locale.ROOT);
                String value = entry.substring(eq + 1);
                if (key.equals("TITLE") && title == null) {
                    title = value;
                }
                if (!key.equals("ARTIST") || artist != null) continue;
                artist = value;
            }
            return new Tags(Tags.clean(title), Tags.clean(artist));
        }
        catch (RuntimeException e) {
            return Tags.NONE;
        }
    }

    private static long le32(byte[] data, int at) {
        return (long)data[at] & 0xFFL | ((long)data[at + 1] & 0xFFL) << 8 | ((long)data[at + 2] & 0xFFL) << 16 | ((long)data[at + 3] & 0xFFL) << 24;
    }
}

