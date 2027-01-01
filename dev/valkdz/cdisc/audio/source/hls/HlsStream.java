/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.hls;

import dev.valkdz.cdisc.audio.media.MediaInput;
import dev.valkdz.cdisc.audio.player.Http;
import dev.valkdz.cdisc.audio.source.hls.HlsPlaylist;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.Callable;

public final class HlsStream
extends MediaInput {
    private static final int LIVE_LEAD_SEGMENTS = 3;
    private static final int MAX_MISSES = 10;
    private final Callable<String> playlistUrl;
    private HlsPlaylist playlist;
    private String url;
    private int next;
    private long lastSequence = -1L;
    private InputStream current;
    private long position;
    private volatile boolean closed;

    public HlsStream(HlsPlaylist playlist, int from) throws IOException {
        this.playlist = playlist;
        this.playlistUrl = null;
        this.next = from;
        this.current = new ByteArrayInputStream(playlist.prefixFor(from));
    }

    public static HlsStream live(String url, Callable<String> refresh, Http.Guard guard, String ... headers) throws IOException {
        HlsPlaylist playlist = HlsPlaylist.fetchMedia(url, guard, headers);
        return new HlsStream(playlist, url, refresh);
    }

    private HlsStream(HlsPlaylist playlist, String url, Callable<String> refresh) throws IOException {
        this.playlist = playlist;
        this.url = url;
        this.playlistUrl = refresh;
        this.next = Math.max(0, playlist.segments().size() - 3);
        this.current = new ByteArrayInputStream(playlist.prefixFor(0));
    }

    @Override
    public long position() {
        return this.position;
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
        if (length == 0) {
            return 0;
        }
        while (!this.closed) {
            int read = this.current.read(buffer, offset, length);
            if (read > 0) {
                this.position += (long)read;
                return read;
            }
            byte[] segment = this.nextSegment();
            if (segment == null) {
                return -1;
            }
            this.current = new ByteArrayInputStream(segment);
        }
        return -1;
    }

    private byte[] nextSegment() throws IOException {
        if (this.url == null) {
            return this.next < this.playlist.segments().size() ? this.playlist.audioOf(this.next++) : null;
        }
        int misses = 0;
        while (!this.closed) {
            while (this.next < this.playlist.segments().size()) {
                HlsPlaylist.Segment segment = this.playlist.segments().get(this.next++);
                if (segment.sequence() <= this.lastSequence || HlsStream.isAdvert(segment)) continue;
                this.lastSequence = segment.sequence();
                return this.playlist.audioOf(this.next - 1);
            }
            if (this.playlist.ended()) {
                return null;
            }
            this.sleep(Math.max(500L, this.playlist.targetDurationMs() / 2L));
            try {
                this.playlist = this.playlist.refetch(this.url);
                misses = 0;
            }
            catch (IOException e) {
                if (++misses > 10) {
                    throw e;
                }
                this.url = this.fresh(e);
            }
            this.next = 0;
        }
        return null;
    }

    private static boolean isAdvert(HlsPlaylist.Segment segment) {
        return segment.title() != null && segment.title().contains("Amazon");
    }

    private String fresh(IOException failure) throws IOException {
        if (this.playlistUrl == null) {
            return this.url;
        }
        try {
            String fresh = this.playlistUrl.call();
            return fresh == null ? this.url : fresh;
        }
        catch (Exception e) {
            failure.addSuppressed(e);
            throw failure;
        }
    }

    private void sleep(long ms) throws IOException {
        try {
            Thread.sleep(ms);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while waiting for the live stream", e);
        }
    }

    @Override
    public void close() {
        this.closed = true;
    }
}

