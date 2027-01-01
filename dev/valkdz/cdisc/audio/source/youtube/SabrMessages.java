/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.youtube;

import dev.valkdz.cdisc.audio.source.youtube.Protobuf;
import java.util.ArrayList;
import java.util.List;

public final class SabrMessages {
    private static final int TRACK_TYPES_AUDIO_ONLY = 1;
    public static final int PROTECTION_STATUS_OK = 1;
    public static final int PROTECTION_STATUS_LIMITED = 2;
    public static final int PROTECTION_STATUS_BLOCKED = 3;

    private SabrMessages() {
    }

    static String parseRedirectUrl(byte[] body, int offset, int length) {
        Protobuf.Reader reader = new Protobuf.Reader(body, offset, length);
        while (reader.next()) {
            if (reader.field() != 1) continue;
            return reader.stringValue();
        }
        return null;
    }

    static int parseProtectionStatus(byte[] body, int offset, int length) {
        Protobuf.Reader reader = new Protobuf.Reader(body, offset, length);
        while (reader.next()) {
            if (reader.field() != 1) continue;
            return reader.intValue();
        }
        return 0;
    }

    public static byte[] encodeRequest(RequestState state) {
        Protobuf.Writer abrState = new Protobuf.Writer().varint(28, state.playerTimeMs).varint(34, 1L).float32(35, 1.0f).varint(40, 1L);
        Protobuf.Writer clientInfo = new Protobuf.Writer().varint(16, state.clientName).string(17, state.clientVersion).string(18, state.osName).string(19, state.osVersion);
        Protobuf.Writer streamerContext = new Protobuf.Writer().message(1, clientInfo).bytes(2, state.poToken).bytes(3, state.playbackCookie);
        for (SabrContext context : state.contexts) {
            streamerContext.message(5, context.write());
        }
        Protobuf.Writer request = new Protobuf.Writer().message(1, abrState).bytes(5, state.ustreamerConfig).message(16, state.format.write()).message(19, streamerContext);
        if (state.videoFormat != null) {
            request.message(17, state.videoFormat.write());
        }
        if (state.lastSegmentIndex >= 0) {
            request.message(2, state.format.write());
            request.message(3, SabrMessages.bufferedRange(state));
        }
        return request.toByteArray();
    }

    private static Protobuf.Writer bufferedRange(RequestState state) {
        return new Protobuf.Writer().message(1, state.format.write()).varint(2, 0L).varint(3, state.playerTimeMs).varint(4, 1L).varint(5, state.lastSegmentIndex);
    }

    public static final class RequestState {
        public byte[] ustreamerConfig;
        public byte[] poToken;
        public byte[] playbackCookie;
        public final List<SabrContext> contexts = new ArrayList<SabrContext>();
        public long playerTimeMs;
        public FormatId format;
        public FormatId videoFormat;
        public int lastSegmentIndex = -1;
        public int clientName;
        public String clientVersion;
        public String osName;
        public String osVersion;
    }

    public record SabrContext(int type, byte[] value, boolean sendByDefault) {
        static SabrContext parse(byte[] body, int offset, int length) {
            Protobuf.Reader reader = new Protobuf.Reader(body, offset, length);
            int type = 0;
            byte[] value = null;
            boolean sendByDefault = false;
            block5: while (reader.next()) {
                switch (reader.field()) {
                    case 1: {
                        type = reader.intValue();
                        continue block5;
                    }
                    case 3: {
                        value = reader.bytesValue();
                        continue block5;
                    }
                    case 4: {
                        sendByDefault = reader.boolValue();
                        continue block5;
                    }
                }
            }
            return new SabrContext(type, value, sendByDefault);
        }

        Protobuf.Writer write() {
            return new Protobuf.Writer().varint(1, this.type).bytes(2, this.value);
        }
    }

    public record FormatId(int itag, long lastModified, String xtags) {
        Protobuf.Writer write() {
            Protobuf.Writer writer = new Protobuf.Writer().varint(1, this.itag);
            if (this.lastModified != 0L) {
                writer.varint(2, this.lastModified);
            }
            if (this.xtags != null && !this.xtags.isEmpty()) {
                writer.string(3, this.xtags);
            }
            return writer;
        }

        static FormatId read(Protobuf.Reader reader) {
            int itag = 0;
            long lastModified = 0L;
            String xtags = null;
            block5: while (reader.next()) {
                switch (reader.field()) {
                    case 1: {
                        itag = reader.intValue();
                        continue block5;
                    }
                    case 2: {
                        lastModified = reader.longValue();
                        continue block5;
                    }
                    case 3: {
                        xtags = reader.stringValue();
                        continue block5;
                    }
                }
            }
            return new FormatId(itag, lastModified, xtags);
        }
    }

    public record SabrError(String type, int code) {
        static SabrError parse(byte[] body, int offset, int length) {
            Protobuf.Reader reader = new Protobuf.Reader(body, offset, length);
            String type = null;
            int code = 0;
            block4: while (reader.next()) {
                switch (reader.field()) {
                    case 1: {
                        type = reader.stringValue();
                        continue block4;
                    }
                    case 2: {
                        code = reader.intValue();
                        continue block4;
                    }
                }
            }
            return new SabrError(type, code);
        }

        @Override
        public String toString() {
            return (this.type == null ? "unknown" : this.type) + " (code " + this.code + ")";
        }
    }

    public record NextRequestPolicy(int backoffMs, byte[] playbackCookie) {
        static NextRequestPolicy parse(byte[] body, int offset, int length) {
            Protobuf.Reader reader = new Protobuf.Reader(body, offset, length);
            int backoffMs = 0;
            byte[] cookie = null;
            block4: while (reader.next()) {
                switch (reader.field()) {
                    case 4: {
                        backoffMs = reader.intValue();
                        continue block4;
                    }
                    case 7: {
                        cookie = reader.bytesValue();
                        continue block4;
                    }
                }
            }
            return new NextRequestPolicy(backoffMs, cookie);
        }
    }

    public record MediaHeader(int headerId, int itag, long lastModified, int sequenceNumber, long startMs, long durationMs, long contentLength, boolean initSegment) {
        static MediaHeader parse(byte[] body, int offset, int length) {
            Protobuf.Reader reader = new Protobuf.Reader(body, offset, length);
            int headerId = 0;
            int itag = 0;
            long lastModified = 0L;
            int sequenceNumber = 0;
            long startMs = 0L;
            long durationMs = 0L;
            long contentLength = 0L;
            boolean initSegment = false;
            block11: while (reader.next()) {
                switch (reader.field()) {
                    case 1: {
                        headerId = reader.intValue();
                        continue block11;
                    }
                    case 3: {
                        itag = reader.intValue();
                        continue block11;
                    }
                    case 4: {
                        lastModified = reader.longValue();
                        continue block11;
                    }
                    case 8: {
                        initSegment = reader.boolValue();
                        continue block11;
                    }
                    case 9: {
                        sequenceNumber = reader.intValue();
                        continue block11;
                    }
                    case 11: {
                        startMs = reader.longValue();
                        continue block11;
                    }
                    case 12: {
                        durationMs = reader.longValue();
                        continue block11;
                    }
                    case 13: {
                        FormatId id = FormatId.read(reader.messageValue());
                        if (itag == 0) {
                            itag = id.itag();
                        }
                        if (lastModified != 0L) continue block11;
                        lastModified = id.lastModified();
                        continue block11;
                    }
                    case 14: {
                        contentLength = reader.longValue();
                        continue block11;
                    }
                }
            }
            return new MediaHeader(headerId, itag, lastModified, sequenceNumber, startMs, durationMs, contentLength, initSegment);
        }
    }
}

