/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.player;

import dev.valkdz.cdisc.audio.media.MediaInput;
import dev.valkdz.cdisc.audio.player.Http;
import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.Callable;

public final class HttpStream
extends MediaInput {
    private static final long MAX_SKIP = 524288L;
    private static final int MAX_ATTEMPTS = 3;
    private static final int MAX_REFRESHES = 2;
    private String url;
    private final String[] headers;
    private final long chunkBytes;
    private final Callable<String> refresh;
    private Http.Guard guard;
    private Duration firstAnswer;
    private long length;
    private boolean ranged;
    private long position;
    private long chunkEnd = Long.MAX_VALUE;
    private InputStream content;
    private int refreshes;
    private String contentType;

    public HttpStream(String url, long length, String ... headers) {
        this(url, length, 0L, null, headers);
    }

    public HttpStream(String url, long length, long chunkBytes, Callable<String> refresh, String ... headers) {
        this.url = url;
        this.length = length;
        this.chunkBytes = chunkBytes;
        this.refresh = refresh;
        this.headers = headers;
        this.ranged = length > 0L;
    }

    public HttpStream guard(Http.Guard guard) {
        this.guard = guard;
        return this;
    }

    public HttpStream firstAnswerWithin(Duration timeout) {
        this.firstAnswer = timeout;
        return this;
    }

    public String contentType() throws IOException {
        if (this.content == null && this.contentType == null) {
            this.open();
        }
        return this.contentType;
    }

    @Override
    public long position() {
        return this.position;
    }

    @Override
    public long length() {
        if (this.length < 0L && this.content == null) {
            try {
                this.open();
            }
            catch (IOException iOException) {
                // empty catch block
            }
        }
        return this.length;
    }

    @Override
    public boolean canSeek() {
        this.length();
        return this.ranged && this.length > 0L;
    }

    @Override
    public void seek(long target) throws IOException {
        if (target == this.position) {
            return;
        }
        if (this.content != null && target > this.position && target - this.position <= 524288L && target < this.chunkEnd) {
            this.skipFully(target - this.position);
            return;
        }
        this.release();
        this.position = target;
    }

    @Override
    public int read(byte[] buffer, int offset, int count) throws IOException {
        if (count == 0) {
            return 0;
        }
        IOException last = null;
        for (int attempt = 0; attempt < 3; ++attempt) {
            if (this.length >= 0L && this.position >= this.length) {
                return -1;
            }
            try {
                int wanted;
                int taken;
                if (this.content == null) {
                    this.open();
                }
                if ((taken = this.content.read(buffer, offset, wanted = (int)Math.min((long)count, this.chunkEnd - this.position))) > 0) {
                    this.position += (long)taken;
                    if (this.position >= this.chunkEnd) {
                        this.release();
                    }
                    return taken;
                }
                if (this.length < 0L) {
                    return -1;
                }
                last = new IOException("The connection closed at byte " + this.position + " of " + this.length);
            }
            catch (IOException e) {
                last = e;
            }
            this.release();
            if (!this.ranged) break;
        }
        throw last;
    }

    private void open() throws IOException {
        boolean deadEnd;
        long end = this.chunkBytes > 0L && this.length > 0L ? Math.min(this.position + this.chunkBytes, this.length) - 1L : -1L;
        HttpResponse<InputStream> response = this.firstAnswer == null ? Http.open(this.url, this.position, end, this.guard, this.headers) : Http.open(this.url, this.position, end, this.guard, this.firstAnswer, this.headers);
        this.firstAnswer = null;
        int status = response.statusCode();
        boolean bl = deadEnd = status == 403 || status == 410 || status >= 300 && status < 400;
        if (deadEnd && this.refresh != null && this.refreshes < 2) {
            response.body().close();
            ++this.refreshes;
            this.url = this.fresh();
            this.open();
            return;
        }
        if (status == 416 && this.length > 0L && this.position >= this.length) {
            response.body().close();
            this.content = InputStream.nullInputStream();
            this.chunkEnd = Long.MAX_VALUE;
            return;
        }
        if (status != 206 && (status != 200 || this.position != 0L)) {
            response.body().close();
            String sentTo = HttpStream.redirectHost(response);
            throw new IOException("HTTP " + status + " for bytes " + this.position + "-" + String.valueOf(end >= 0L ? Long.valueOf(end) : "") + (String)(sentTo == null ? "" : ", sent to " + sentTo));
        }
        this.contentType = response.headers().firstValue("Content-Type").orElse(this.contentType);
        if (status == 206) {
            this.ranged = true;
            String range = response.headers().firstValue("Content-Range").orElse("");
            int slash = range.lastIndexOf(47);
            if (slash >= 0 && this.length < 0L) {
                try {
                    this.length = Long.parseLong(range.substring(slash + 1).trim());
                }
                catch (NumberFormatException numberFormatException) {
                    // empty catch block
                }
            }
            this.chunkEnd = end >= 0L ? end + 1L : Long.MAX_VALUE;
        } else {
            if (this.length < 0L) {
                this.length = response.headers().firstValueAsLong("Content-Length").orElse(-1L);
            }
            this.ranged = this.ranged || response.headers().firstValue("Accept-Ranges").map(v -> v.contains("bytes")).orElse(false) != false;
            this.chunkEnd = Long.MAX_VALUE;
        }
        this.content = response.body();
    }

    private static String redirectHost(HttpResponse<?> response) {
        String location = response.headers().firstValue("Location").orElse(null);
        if (location == null) {
            return null;
        }
        try {
            return response.uri().resolve(location).getHost();
        }
        catch (IllegalArgumentException e) {
            return null;
        }
    }

    private String fresh() throws IOException {
        try {
            return this.refresh.call();
        }
        catch (IOException e) {
            throw e;
        }
        catch (Exception e) {
            throw new IOException("Could not get a fresh address for the stream: " + e.getMessage(), e);
        }
    }

    private void release() {
        InputStream open = this.content;
        this.content = null;
        if (open == null) {
            return;
        }
        try {
            open.close();
        }
        catch (IOException iOException) {
            // empty catch block
        }
    }

    @Override
    public void close() {
        this.release();
    }
}

