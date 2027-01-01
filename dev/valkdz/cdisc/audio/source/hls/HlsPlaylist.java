/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.hls;

import dev.valkdz.cdisc.audio.player.Http;
import dev.valkdz.cdisc.audio.source.hls.MpegTsAudio;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public final class HlsPlaylist {
    private static final Pattern ATTRIBUTE = Pattern.compile("([A-Z0-9-]+)=(\"([^\"]*)\"|[^,]*)");
    private static final int MAX_BODY = 0x2000000;
    private final List<Segment> segments;
    private final long durationMs;
    private final String mapUri;
    private final boolean ended;
    private final long targetDurationMs;
    private final Map<String, byte[]> keys;
    private final Http.Guard guard;
    private final String url;
    private final String[] headers;

    private HlsPlaylist(List<Segment> segments, long durationMs, String mapUri, boolean ended, long targetDurationMs, Map<String, byte[]> keys, Http.Guard guard, String url, String[] headers) {
        this.segments = segments;
        this.durationMs = durationMs;
        this.mapUri = mapUri;
        this.ended = ended;
        this.targetDurationMs = targetDurationMs;
        this.keys = keys;
        this.guard = guard;
        this.url = url;
        this.headers = headers;
    }

    public static HlsPlaylist fetch(String url, String ... headers) throws IOException {
        return HlsPlaylist.fetch(url, null, headers);
    }

    public static HlsPlaylist fetch(String url, Http.Guard guard, String ... headers) throws IOException {
        String chosen;
        String text = new String(HlsPlaylist.load(url, guard, headers), StandardCharsets.UTF_8);
        List<Variant> variants = HlsPlaylist.variants(text, url);
        String string = chosen = variants.isEmpty() ? url : variants.get(0).uri();
        if (!variants.isEmpty()) {
            text = new String(HlsPlaylist.load(chosen, guard, headers), StandardCharsets.UTF_8);
        }
        return HlsPlaylist.parse(text, chosen, new ConcurrentHashMap<String, byte[]>(), guard, headers);
    }

    public static HlsPlaylist fetchMedia(String url, Http.Guard guard, String ... headers) throws IOException {
        return HlsPlaylist.parse(new String(HlsPlaylist.load(url, guard, headers), StandardCharsets.UTF_8), url, new ConcurrentHashMap<String, byte[]>(), guard, headers);
    }

    HlsPlaylist refetch(String url) throws IOException {
        return HlsPlaylist.parse(new String(HlsPlaylist.load(url, this.guard, this.headers), StandardCharsets.UTF_8), url, this.keys, this.guard, this.headers);
    }

    private static byte[] load(String url, Http.Guard guard, String[] headers) throws IOException {
        HttpResponse<InputStream> response = Http.open(url, 0L, -1L, guard, headers);
        try (InputStream body = response.body();){
            Http.expectOk(response, url);
            byte[] data = body.readNBytes(0x2000001);
            if (data.length > 0x2000000) {
                throw new IOException("An HLS part is over 32 MB");
            }
            byte[] byArray = data;
            return byArray;
        }
    }

    public String url() {
        return this.url;
    }

    public static List<Variant> variants(String text, String url) {
        ArrayList<Variant> found = new ArrayList<Variant>();
        Map<String, String> pending = null;
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            if (line.startsWith("#EXT-X-STREAM-INF:")) {
                pending = HlsPlaylist.attributes(line.substring(18));
                continue;
            }
            if (pending == null || line.isEmpty() || line.startsWith("#")) continue;
            found.add(new Variant(URI.create(url).resolve(line).toString(), pending));
            pending = null;
        }
        return found;
    }

    static HlsPlaylist parse(String text, String baseUrl, Map<String, byte[]> keys, Http.Guard guard, String[] headers) throws IOException {
        URI base = URI.create(baseUrl);
        ArrayList<Segment> segments = new ArrayList<Segment>();
        long sequence = 0L;
        long at = 0L;
        double pending = -1.0;
        String title = null;
        Key key = null;
        String map = null;
        boolean ended = false;
        long target = 0L;
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("#EXT-X-MEDIA-SEQUENCE:")) {
                sequence = Long.parseLong(line.substring(22).trim());
                continue;
            }
            if (line.startsWith("#EXT-X-TARGETDURATION:")) {
                target = Math.round(Double.parseDouble(line.substring(22).trim()) * 1000.0);
                continue;
            }
            if (line.startsWith("#EXTINF:")) {
                String value = line.substring(8);
                int comma = value.indexOf(44);
                pending = Double.parseDouble((comma < 0 ? value : value.substring(0, comma)).trim());
                title = comma < 0 ? null : value.substring(comma + 1).trim();
                continue;
            }
            if (line.startsWith("#EXT-X-KEY:")) {
                key = HlsPlaylist.keyOf(HlsPlaylist.attributes(line.substring(11)), base);
                continue;
            }
            if (line.startsWith("#EXT-X-MAP:")) {
                String uri = HlsPlaylist.attributes(line.substring(11)).get("URI");
                if (uri == null || map != null) continue;
                map = base.resolve(uri).toString();
                continue;
            }
            if (line.startsWith("#EXT-X-ENDLIST")) {
                ended = true;
                continue;
            }
            if (line.startsWith("#")) continue;
            long length = Math.round(Math.max(pending, 0.0) * 1000.0);
            segments.add(new Segment(base.resolve(line).toString(), at, length, sequence++, key, title));
            at += length;
            pending = -1.0;
            title = null;
        }
        if (segments.isEmpty() && ended) {
            throw new IOException("The HLS playlist lists no segments");
        }
        return new HlsPlaylist(List.copyOf(segments), at, map, ended, target > 0L ? target : 2000L, keys, guard, baseUrl, headers);
    }

    private static Key keyOf(Map<String, String> attributes, URI base) throws IOException {
        String method = attributes.getOrDefault("METHOD", "NONE");
        if ("NONE".equals(method)) {
            return null;
        }
        if (!"AES-128".equals(method)) {
            throw new IOException("HLS encryption " + method + " is not supported");
        }
        String iv = attributes.get("IV");
        return new Key(base.resolve(attributes.get("URI")).toString(), iv == null ? null : HlsPlaylist.hex(iv));
    }

    public static Map<String, String> attributes(String list) {
        HashMap<String, String> found = new HashMap<String, String>();
        Matcher m = ATTRIBUTE.matcher(list);
        while (m.find()) {
            found.put(m.group(1), m.group(3) != null ? m.group(3) : m.group(2));
        }
        return found;
    }

    private static byte[] hex(String value) {
        Object digits = value.toLowerCase(Locale.ROOT).startsWith("0x") ? value.substring(2) : value;
        digits = "0".repeat(Math.max(0, 32 - ((String)digits).length())) + (String)digits;
        digits = ((String)digits).substring(((String)digits).length() - 32);
        byte[] out = new byte[16];
        for (int i = 0; i < 16; ++i) {
            out[i] = (byte)Integer.parseInt(((String)digits).substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    public List<Segment> segments() {
        return this.segments;
    }

    public long durationMs() {
        return this.durationMs;
    }

    public boolean ended() {
        return this.ended;
    }

    public long targetDurationMs() {
        return this.targetDurationMs;
    }

    public int indexAt(long positionMs) {
        for (int i = this.segments.size() - 1; i > 0; --i) {
            if (this.segments.get(i).startMs() > positionMs) continue;
            return i;
        }
        return 0;
    }

    public byte[] prefixFor(int from) throws IOException {
        if (this.mapUri != null) {
            return HlsPlaylist.load(this.mapUri, this.guard, this.headers);
        }
        if (from == 0 || this.segments.isEmpty()) {
            return new byte[0];
        }
        byte[] first = this.audioOf(0);
        return OggPages.isOgg(first) ? OggPages.headers(first) : new byte[]{};
    }

    public byte[] audioOf(int index) throws IOException {
        Segment segment = this.segments.get(index);
        byte[] body = HlsPlaylist.load(segment.uri(), this.guard, this.headers);
        if (segment.key() != null) {
            body = this.decrypt(segment, body);
        }
        return MpegTsAudio.isTransportStream(body) ? MpegTsAudio.audioOf(body) : body;
    }

    private byte[] decrypt(Segment segment, byte[] body) throws IOException {
        byte[] key = this.keys.get(segment.key().uri());
        if (key == null) {
            key = HlsPlaylist.load(segment.key().uri(), this.guard, this.headers);
            this.keys.put(segment.key().uri(), key);
        }
        byte[] iv = segment.key().iv() != null ? segment.key().iv() : ByteBuffer.allocate(16).putLong(8, segment.sequence()).array();
        try {
            Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(2, (java.security.Key)new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
            return cipher.doFinal(body);
        }
        catch (GeneralSecurityException e) {
            throw new IOException("Could not decrypt HLS segment " + segment.sequence(), e);
        }
    }

    public record Variant(String uri, Map<String, String> attributes) {
    }

    public record Key(String uri, byte[] iv) {
    }

    public record Segment(String uri, long startMs, long durationMs, long sequence, Key key, String title) {
    }

    static final class OggPages {
        private OggPages() {
        }

        static boolean isOgg(byte[] data) {
            return data.length >= 4 && data[0] == 79 && data[1] == 103 && data[2] == 103 && data[3] == 83;
        }

        static byte[] headers(byte[] data) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            int at = 0;
            while (at + 27 <= data.length && data[at] == 79 && data[at + 1] == 103) {
                long granule = ByteBuffer.wrap(data, at + 6, 8).order(ByteOrder.LITTLE_ENDIAN).getLong();
                int segments = data[at + 26] & 0xFF;
                if (at + 27 + segments > data.length) break;
                int size = 27 + segments;
                for (int i = 0; i < segments; ++i) {
                    size += data[at + 27 + i] & 0xFF;
                }
                if (granule != 0L || at + size > data.length) break;
                out.write(data, at, size);
                at += size;
            }
            return out.toByteArray();
        }
    }
}

