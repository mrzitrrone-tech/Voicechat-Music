/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.youtube;

import dev.valkdz.cdisc.audio.source.youtube.SabrMessages;
import dev.valkdz.cdisc.audio.source.youtube.UmpReader;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

public final class SabrInputStream
extends InputStream {
    private static final int MAX_STALLS = 12;
    private static final int MAX_REDIRECTS = 5;
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30L);
    private final HttpClient http;
    private final SabrMessages.RequestState state;
    private final long durationMs;
    private final String userAgent;
    private final UnaryOperator<String> prepareUrl;
    private int backoffMs;
    private int protectionStatus = 1;
    private String url;
    private int requestNumber;
    private int stalls;
    private boolean finished;
    private final Deque<byte[]> pending = new ArrayDeque<byte[]>();
    private byte[] current;
    private int currentPos;

    public SabrInputStream(HttpClient http, String url, long durationMs, SabrMessages.RequestState state, String userAgent, UnaryOperator<String> prepareUrl) {
        this.http = http;
        this.prepareUrl = prepareUrl == null ? UnaryOperator.identity() : prepareUrl;
        this.url = (String)this.prepareUrl.apply(url);
        this.durationMs = durationMs;
        this.state = state;
        this.userAgent = userAgent;
    }

    @Override
    public int read() throws IOException {
        if (!this.ensureAvailable()) {
            return -1;
        }
        return this.current[this.currentPos++] & 0xFF;
    }

    @Override
    public int read(byte[] destination, int offset, int length) throws IOException {
        if (length == 0) {
            return 0;
        }
        if (!this.ensureAvailable()) {
            return -1;
        }
        int taken = Math.min(length, this.current.length - this.currentPos);
        System.arraycopy(this.current, this.currentPos, destination, offset, taken);
        this.currentPos += taken;
        return taken;
    }

    @Override
    public int available() {
        int total = this.current == null ? 0 : this.current.length - this.currentPos;
        for (byte[] chunk : this.pending) {
            total += chunk.length;
        }
        return total;
    }

    private boolean ensureAvailable() throws IOException {
        while (this.current == null || this.currentPos >= this.current.length) {
            if (!this.pending.isEmpty()) {
                this.current = this.pending.poll();
                this.currentPos = 0;
                continue;
            }
            if (this.finished) {
                return false;
            }
            this.fetch();
        }
        return true;
    }

    private void fetch() throws IOException {
        for (int redirects = 0; redirects <= 5; ++redirects) {
            byte[] body = this.post(SabrMessages.encodeRequest(this.state));
            Answer answer = new Answer();
            UmpReader.forEachPart(body, answer::part);
            if (answer.error != null) {
                throw new IOException("SABR refused the stream: " + String.valueOf(answer.error));
            }
            if (answer.blocked) {
                throw new IOException("SABR stream protection rejected this session; the po-token is missing, stale, or minted for another visitor id");
            }
            if (answer.redirectUrl == null || answer.received != 0) {
                if (answer.redirectUrl != null) {
                    this.url = (String)this.prepareUrl.apply(answer.redirectUrl);
                }
                if (answer.endOfTrack) {
                    this.finished = true;
                    return;
                }
                if (answer.received == 0) {
                    if (++this.stalls >= 12) {
                        this.finished = true;
                    }
                    return;
                }
                this.stalls = 0;
                if (this.durationMs > 0L && this.state.playerTimeMs >= this.durationMs) {
                    this.finished = true;
                }
                return;
            }
            this.url = (String)this.prepareUrl.apply(answer.redirectUrl);
        }
        throw new IOException("SABR redirected 5 times without sending audio");
    }

    public String truncation() {
        if (!this.notAttested()) {
            return null;
        }
        if (this.durationMs <= 0L || this.state.playerTimeMs >= this.durationMs - 1000L) {
            return null;
        }
        return "YouTube served only " + this.state.playerTimeMs / 1000L + "s of " + this.durationMs / 1000L + "s: the request was not attested (stream protection status 2), so it was answered with a sample. The visitor identity in use is no longer honoured for playback \u2014 a fresh one has to be earned by a browser, which is what youtube.po-token-backend.url is for.";
    }

    public boolean notAttested() {
        return this.protectionStatus == 2;
    }

    private void respectBackoff() throws IOException {
        if (this.backoffMs <= 0) {
            return;
        }
        int waiting = this.backoffMs;
        this.backoffMs = 0;
        try {
            Thread.sleep(waiting);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while waiting out a SABR backoff", e);
        }
    }

    private byte[] post(byte[] payload) throws IOException {
        HttpResponse<byte[]> response;
        this.respectBackoff();
        String target = this.url + (this.url.indexOf(63) < 0 ? "?" : "&") + "rn=" + this.requestNumber++;
        HttpRequest request = HttpRequest.newBuilder(URI.create(target)).timeout(REQUEST_TIMEOUT).header("content-type", "application/x-protobuf").header("accept", "application/vnd.yt-ump").header("accept-encoding", "identity").header("user-agent", this.userAgent).POST(HttpRequest.BodyPublishers.ofByteArray(payload)).build();
        try {
            response = this.http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while reading a SABR stream", e);
        }
        if (response.statusCode() != 200) {
            throw new IOException("SABR endpoint answered " + response.statusCode());
        }
        return response.body();
    }

    private final class Answer {
        private final Map<Integer, SabrMessages.MediaHeader> headers = new HashMap<Integer, SabrMessages.MediaHeader>();
        private final Set<Integer> unwanted = new HashSet<Integer>();
        private String redirectUrl;
        private SabrMessages.SabrError error;
        private boolean blocked;
        private boolean endOfTrack;
        private int received;

        private Answer() {
        }

        void part(int type, byte[] body, int offset, int length) {
            switch (type) {
                case 20: {
                    this.mediaHeader(body, offset, length);
                    break;
                }
                case 21: {
                    this.media(body, offset, length);
                    break;
                }
                case 22: {
                    this.mediaEnd(body, offset, length);
                    break;
                }
                case 35: {
                    this.nextRequestPolicy(body, offset, length);
                    break;
                }
                case 43: {
                    this.redirectUrl = SabrMessages.parseRedirectUrl(body, offset, length);
                    break;
                }
                case 57: {
                    this.contextUpdate(body, offset, length);
                    break;
                }
                case 44: {
                    this.error = SabrMessages.SabrError.parse(body, offset, length);
                    break;
                }
                case 62: {
                    this.endOfTrack = true;
                    break;
                }
                case 58: {
                    int status;
                    SabrInputStream.this.protectionStatus = status = SabrMessages.parseProtectionStatus(body, offset, length);
                    this.blocked = status == 3;
                    break;
                }
            }
        }

        private void mediaHeader(byte[] body, int offset, int length) {
            SabrMessages.MediaHeader header = SabrMessages.MediaHeader.parse(body, offset, length);
            if (header.itag() != SabrInputStream.this.state.format.itag()) {
                this.unwanted.add(header.headerId());
                return;
            }
            this.headers.put(header.headerId(), header);
            long reachedMs = header.startMs() + header.durationMs();
            if (reachedMs > SabrInputStream.this.state.playerTimeMs) {
                SabrInputStream.this.state.playerTimeMs = reachedMs;
            }
            if (header.sequenceNumber() > SabrInputStream.this.state.lastSegmentIndex) {
                SabrInputStream.this.state.lastSegmentIndex = header.sequenceNumber();
            }
        }

        private void media(byte[] body, int offset, int length) {
            if (length < 1) {
                return;
            }
            int headerId = body[offset] & 0xFF;
            if (this.unwanted.contains(headerId) || !this.headers.containsKey(headerId)) {
                return;
            }
            int payload = length - 1;
            if (payload == 0) {
                return;
            }
            byte[] chunk = new byte[payload];
            System.arraycopy(body, offset + 1, chunk, 0, payload);
            SabrInputStream.this.pending.add(chunk);
            this.received += payload;
        }

        private void mediaEnd(byte[] body, int offset, int length) {
            if (length < 1) {
                return;
            }
            int headerId = body[offset] & 0xFF;
            this.headers.remove(headerId);
            this.unwanted.remove(headerId);
        }

        private void nextRequestPolicy(byte[] body, int offset, int length) {
            SabrMessages.NextRequestPolicy policy = SabrMessages.NextRequestPolicy.parse(body, offset, length);
            if (policy.playbackCookie() != null) {
                SabrInputStream.this.state.playbackCookie = policy.playbackCookie();
            }
            if (policy.backoffMs() > 0) {
                SabrInputStream.this.backoffMs = policy.backoffMs();
            }
        }

        private void contextUpdate(byte[] body, int offset, int length) {
            SabrMessages.SabrContext update = SabrMessages.SabrContext.parse(body, offset, length);
            if (update.value() == null) {
                return;
            }
            SabrInputStream.this.state.contexts.removeIf(existing -> existing.type() == update.type());
            SabrInputStream.this.state.contexts.add(update);
        }
    }
}

