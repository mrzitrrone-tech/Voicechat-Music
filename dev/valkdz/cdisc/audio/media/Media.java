/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.media;

import dev.valkdz.cdisc.audio.media.AudioDecoder;
import dev.valkdz.cdisc.audio.media.Codec;
import dev.valkdz.cdisc.audio.media.Demuxer;
import dev.valkdz.cdisc.audio.media.MediaInput;
import dev.valkdz.cdisc.audio.media.TrackFormat;
import dev.valkdz.cdisc.audio.media.codec.AacDecoder;
import dev.valkdz.cdisc.audio.media.codec.FlacDecoder;
import dev.valkdz.cdisc.audio.media.codec.Mp3Decoder;
import dev.valkdz.cdisc.audio.media.codec.PcmDecoder;
import dev.valkdz.cdisc.audio.media.codec.VorbisDecoder;
import dev.valkdz.cdisc.audio.media.codec.opus.OpusDecoder;
import dev.valkdz.cdisc.audio.media.container.AdtsReader;
import dev.valkdz.cdisc.audio.media.container.FlacReader;
import dev.valkdz.cdisc.audio.media.container.MatroskaReader;
import dev.valkdz.cdisc.audio.media.container.Mp3Reader;
import dev.valkdz.cdisc.audio.media.container.Mp4Reader;
import dev.valkdz.cdisc.audio.media.container.OggReader;
import dev.valkdz.cdisc.audio.media.container.WavReader;
import java.io.IOException;
import java.util.Locale;

public final class Media {
    private static final int PROBE = 4096;

    private Media() {
    }

    public static Demuxer open(MediaInput input, String mimeType) throws IOException {
        int got;
        int read;
        long start = input.position();
        byte[] head = new byte[4096];
        for (got = 0; got < 4096 && (read = input.read(head, got, 4096 - got)) >= 0; got += read) {
        }
        Replay replay = new Replay(head, got, input, start);
        Container container = Media.detect(head, got);
        if (container == Container.UNKNOWN) {
            container = Media.fromMime(mimeType);
        }
        if (container == Container.UNKNOWN) {
            container = Media.guess(head, got);
        }
        return switch (container.ordinal()) {
            default -> throw new IncompatibleClassChangeError();
            case 0 -> new Mp4Reader(replay);
            case 1 -> new MatroskaReader(replay);
            case 2 -> new OggReader(replay);
            case 3 -> new FlacReader(replay);
            case 4 -> new WavReader(replay);
            case 6 -> new AdtsReader(replay);
            case 5 -> new Mp3Reader(replay);
            case 7 -> throw new IOException("The stream is in no format we recognise" + (String)(mimeType == null ? "" : " (" + mimeType + ")"));
        };
    }

    public static Container detect(byte[] h, int length) {
        if (length < 12) {
            return Container.UNKNOWN;
        }
        if (Media.is(h, 0, "fLaC")) {
            return Container.FLAC;
        }
        if (Media.is(h, 0, "OggS")) {
            return Container.OGG;
        }
        if ((h[0] & 0xFF) == 26 && (h[1] & 0xFF) == 69 && (h[2] & 0xFF) == 223 && (h[3] & 0xFF) == 163) {
            return Container.MATROSKA;
        }
        if ((Media.is(h, 0, "RIFF") || Media.is(h, 0, "RF64")) && Media.is(h, 8, "WAVE")) {
            return Container.WAV;
        }
        if (Media.is(h, 0, "FORM") && (Media.is(h, 8, "AIFF") || Media.is(h, 8, "AIFC"))) {
            return Container.WAV;
        }
        if (Media.is(h, 4, "ftyp") || Media.is(h, 4, "moov") || Media.is(h, 4, "styp") || Media.is(h, 4, "sidx") || Media.is(h, 4, "moof") || Media.is(h, 4, "free") || Media.is(h, 4, "wide") || Media.is(h, 4, "skip") || Media.is(h, 4, "mdat") && length > 16) {
            return Container.MP4;
        }
        int at = Media.id3End(h, length);
        if (at + 4 > length) {
            return Container.UNKNOWN;
        }
        if (Media.is(h, at, "fLaC")) {
            return Container.FLAC;
        }
        return Media.scan(h, length, at, true);
    }

    private static Container guess(byte[] h, int length) {
        int at = Media.id3End(h, length);
        if (at > 0 && at + 4 > length) {
            return Container.MP3;
        }
        return Media.scan(h, length, at, false);
    }

    private static int id3End(byte[] h, int length) {
        if (length < 10 || !Media.is(h, 0, "ID3")) {
            return 0;
        }
        int size = (h[6] & 0x7F) << 21 | (h[7] & 0x7F) << 14 | (h[8] & 0x7F) << 7 | h[9] & 0x7F;
        return 10 + size + ((h[5] & 0x10) != 0 ? 10 : 0);
    }

    private static Container scan(byte[] h, int length, int from, boolean confirm) {
        int i = from;
        while (i + 4 <= length) {
            if ((h[i] & 0xFF) == 255 && (h[i + 1] & 0xE0) == 224) {
                if ((h[i + 1] & 6) == 0) {
                    if ((h[i + 1] & 0xF0) == 240) {
                        int next;
                        if (!confirm) {
                            return Container.ADTS;
                        }
                        if (i + 6 <= length && (next = i + ((h[i + 3] & 3) << 11 | (h[i + 4] & 0xFF) << 3 | (h[i + 5] & 0xE0) >> 5)) > i + 7 && next + 2 <= length && (h[next] & 0xFF) == 255 && (h[next + 1] & 0xF6) == 240) {
                            return Container.ADTS;
                        }
                    }
                } else {
                    int[] header = Media.mp3Header(h, i);
                    if (Mp3Decoder.hdrValid(header)) {
                        int next;
                        if (!confirm) {
                            return Container.MP3;
                        }
                        int size = Mp3Decoder.frameBytes(header, 0);
                        if (size != 0 && (next = i + size + Mp3Decoder.padding(header)) + 4 <= length && Mp3Decoder.hdrCompare(header, Media.mp3Header(h, next))) {
                            return Container.MP3;
                        }
                    }
                }
            }
            ++i;
        }
        return Container.UNKNOWN;
    }

    private static int[] mp3Header(byte[] h, int at) {
        return new int[]{h[at] & 0xFF, h[at + 1] & 0xFF, h[at + 2] & 0xFF, h[at + 3] & 0xFF};
    }

    private static Container fromMime(String mimeType) {
        if (mimeType == null) {
            return Container.UNKNOWN;
        }
        String m = mimeType.toLowerCase(Locale.ROOT);
        if (m.contains("mp4") || m.contains("m4a")) {
            return Container.MP4;
        }
        if (m.contains("webm") || m.contains("matroska")) {
            return Container.MATROSKA;
        }
        if (m.contains("ogg") || m.contains("opus")) {
            return Container.OGG;
        }
        if (m.contains("flac")) {
            return Container.FLAC;
        }
        if (m.contains("wav")) {
            return Container.WAV;
        }
        if (m.contains("aac")) {
            return Container.ADTS;
        }
        if (m.contains("mpeg") || m.contains("mp3")) {
            return Container.MP3;
        }
        return Container.UNKNOWN;
    }

    private static boolean is(byte[] h, int at, String text) {
        if (at + text.length() > h.length) {
            return false;
        }
        for (int i = 0; i < text.length(); ++i) {
            if (h[at + i] == text.charAt(i)) continue;
            return false;
        }
        return true;
    }

    public static AudioDecoder decoder(TrackFormat format) throws IOException {
        return switch (format.codec()) {
            default -> throw new IncompatibleClassChangeError();
            case Codec.MP3 -> new Mp3Decoder(format.sampleRate(), format.channels());
            case Codec.AAC -> new AacDecoder(format.config());
            case Codec.FLAC -> new FlacDecoder(format.config());
            case Codec.PCM -> new PcmDecoder(format);
            case Codec.VORBIS -> new VorbisDecoder(format.headers());
            case Codec.OPUS -> new OpusDecoder(format.config());
        };
    }

    private static final class Replay
    extends MediaInput {
        private final byte[] head;
        private final int headLength;
        private final MediaInput rest;
        private final long start;
        private int at;
        private boolean restMoved;

        Replay(byte[] head, int headLength, MediaInput rest, long start) {
            this.head = head;
            this.headLength = headLength;
            this.rest = rest;
            this.start = start;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (length == 0) {
                return 0;
            }
            if (this.at < this.headLength) {
                int taken = Math.min(length, this.headLength - this.at);
                System.arraycopy(this.head, this.at, buffer, offset, taken);
                this.at += taken;
                return taken;
            }
            if (this.restMoved) {
                this.rest.seek(this.start + (long)this.headLength);
                this.restMoved = false;
            }
            return this.rest.read(buffer, offset, length);
        }

        @Override
        public boolean canSeek() {
            return this.rest.canSeek();
        }

        @Override
        public void seek(long target) throws IOException {
            if (target >= this.start && target < this.start + (long)this.headLength) {
                if (this.at >= this.headLength) {
                    this.restMoved = this.rest.position() != this.start + (long)this.headLength;
                }
                this.at = (int)(target - this.start);
                return;
            }
            this.at = this.headLength;
            this.rest.seek(target);
            this.restMoved = false;
        }

        @Override
        public long position() {
            return this.at < this.headLength ? this.start + (long)this.at : this.rest.position();
        }

        @Override
        public long length() {
            return this.rest.length();
        }

        @Override
        public void close() throws IOException {
            this.rest.close();
        }
    }

    public static enum Container {
        MP4,
        MATROSKA,
        OGG,
        FLAC,
        WAV,
        MP3,
        ADTS,
        UNKNOWN;

    }
}

