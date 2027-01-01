/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source;

import dev.valkdz.cdisc.audio.media.Demuxer;
import dev.valkdz.cdisc.audio.media.Media;
import dev.valkdz.cdisc.audio.media.Tags;
import dev.valkdz.cdisc.audio.player.AudioItem;
import dev.valkdz.cdisc.audio.player.AudioSourceManager;
import dev.valkdz.cdisc.audio.player.AudioTrackInfo;
import dev.valkdz.cdisc.audio.player.Http;
import dev.valkdz.cdisc.audio.player.HttpAudioTrack;
import dev.valkdz.cdisc.audio.player.HttpStream;
import dev.valkdz.cdisc.audio.player.LoadException;
import dev.valkdz.cdisc.audio.source.hls.HlsLiveAudioTrack;
import dev.valkdz.cdisc.audio.source.hls.HlsPlaylist;
import dev.valkdz.cdisc.audio.source.hls.HlsVodAudioTrack;
import dev.valkdz.cdisc.util.SafeUrl;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

final class ScopedHttpAudioSourceManager
implements AudioSourceManager {
    static final String REFUSED = "Links into this server's own network are refused.";
    private static final int LIST_PROBE = 65536;
    static final Http.Guard PUBLIC_ONLY = target -> {
        String host = target.getHost();
        if (host != null && SafeUrl.judgeHost(host) == SafeUrl.Verdict.PRIVATE_ADDRESS) {
            throw new IOException("Links into this server's own network are refused. (" + host + ")");
        }
    };
    private final String[] allowedPrefixes;

    ScopedHttpAudioSourceManager(String ... allowedPrefixes) {
        this.allowedPrefixes = new String[allowedPrefixes.length];
        for (int i = 0; i < allowedPrefixes.length; ++i) {
            this.allowedPrefixes[i] = allowedPrefixes[i].toLowerCase(Locale.ROOT);
        }
    }

    @Override
    public String getSourceName() {
        return "http";
    }

    @Override
    public AudioItem loadItem(String identifier) {
        if (identifier == null || !this.allowed(identifier.toLowerCase(Locale.ROOT))) {
            return null;
        }
        if (SafeUrl.judge(identifier) == SafeUrl.Verdict.PRIVATE_ADDRESS) {
            throw new LoadException(REFUSED);
        }
        try {
            return this.probe(identifier, true);
        }
        catch (IOException e) {
            throw new LoadException("Could not read " + identifier + ": " + e.getMessage(), e);
        }
    }

    private AudioItem probe(String url, boolean mayFollowList) throws IOException {
        String type;
        String contentType;
        HttpStream stream;
        byte[] head;
        block38: {
            head = null;
            stream = new HttpStream(url, -1L, new String[0]).guard(PUBLIC_ONLY);
            try {
                AudioItem audioItem;
                block39: {
                    contentType = stream.contentType();
                    if (!ScopedHttpAudioSourceManager.plainAudio(contentType)) {
                        head = stream.readNBytes(65536);
                        break block38;
                    }
                    Demuxer demuxer2 = Media.open(stream, contentType);
                    try {
                        audioItem = this.track(url, contentType, demuxer2);
                        if (demuxer2 == null) break block39;
                    }
                    catch (Throwable throwable) {
                        try {
                            if (demuxer2 != null) {
                                try {
                                    demuxer2.close();
                                }
                                catch (Throwable throwable2) {
                                    throwable.addSuppressed(throwable2);
                                }
                            }
                            throw throwable;
                        }
                        catch (IOException demuxer2) {
                            // empty catch block
                            break block38;
                        }
                    }
                    demuxer2.close();
                }
                return audioItem;
            }
            finally {
                if (stream != null) {
                    stream.close();
                }
            }
        }
        if (head == null) {
            stream = new HttpStream(url, -1L, new String[0]).guard(PUBLIC_ONLY);
            try {
                head = stream.readNBytes(65536);
            }
            finally {
                if (stream != null) {
                    stream.close();
                }
            }
        }
        String text = new String(head, StandardCharsets.UTF_8).trim();
        String string = type = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
        if (text.startsWith("#EXTM3U") && text.contains("#EXT-X-")) {
            return this.hls(url);
        }
        if (mayFollowList && (type.contains("mpegurl") || type.contains("scpls") || text.startsWith("[playlist]") || text.startsWith("#EXTM3U"))) {
            String entry = ScopedHttpAudioSourceManager.firstEntry(text);
            if (entry == null) {
                return AudioItem.NONE;
            }
            PUBLIC_ONLY.check(URI.create(entry));
            return this.probe(entry, false);
        }
        try (HttpStream stream2 = new HttpStream(url, -1L, new String[0]).guard(PUBLIC_ONLY);){
            AudioItem audioItem;
            block41: {
                Demuxer demuxer = Media.open(stream2, contentType);
                try {
                    audioItem = this.track(url, contentType, demuxer);
                    if (demuxer == null) break block41;
                }
                catch (Throwable throwable) {
                    if (demuxer != null) {
                        try {
                            demuxer.close();
                        }
                        catch (Throwable throwable3) {
                            throwable.addSuppressed(throwable3);
                        }
                    }
                    throw throwable;
                }
                demuxer.close();
            }
            return audioItem;
        }
    }

    private AudioItem track(String url, String contentType, Demuxer demuxer) {
        long duration = demuxer.durationMs();
        boolean live = duration <= 0L;
        Tags tags = demuxer.tags();
        AudioTrackInfo info = new AudioTrackInfo(tags.title() != null ? tags.title() : "Unknown title", tags.artist() != null ? tags.artist() : "Unknown artist", live ? Long.MAX_VALUE : duration, url, live, url);
        return new HttpAudioTrack(info, this, url, contentType, -1L, null, PUBLIC_ONLY, new String[0]);
    }

    static boolean plainAudio(String contentType) {
        String type = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
        return (type.startsWith("audio/") || type.startsWith("video/") || type.startsWith("application/ogg")) && !type.contains("mpegurl") && !type.contains("scpls");
    }

    private AudioItem hls(String url) throws IOException {
        HlsPlaylist playlist = HlsPlaylist.fetch(url, PUBLIC_ONLY, new String[0]);
        if (!playlist.ended()) {
            return new HlsLiveAudioTrack(new AudioTrackInfo("Unknown title", "Unknown artist", Long.MAX_VALUE, url, true, url), this, url, PUBLIC_ONLY);
        }
        return new HlsVodAudioTrack(new AudioTrackInfo("Unknown title", "Unknown artist", playlist.durationMs(), url, false, url), this, url, null, PUBLIC_ONLY);
    }

    private static String firstEntry(String text) {
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            if (line.regionMatches(true, 0, "File", 0, 4) && line.contains("=")) {
                line = line.substring(line.indexOf(61) + 1).trim();
            }
            if (!line.startsWith("http://") && !line.startsWith("https://")) continue;
            return line;
        }
        return null;
    }

    private boolean allowed(String lower) {
        if (this.allowedPrefixes.length == 0) {
            return lower.startsWith("http://") || lower.startsWith("https://");
        }
        for (String prefix : this.allowedPrefixes) {
            if (!lower.startsWith(prefix)) continue;
            return true;
        }
        return false;
    }
}

