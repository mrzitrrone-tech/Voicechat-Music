/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.player;

import dev.valkdz.cdisc.util.Json;
import dev.valkdz.cdisc.util.NetProxy;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

public final class Http {
    public static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private static final Duration TIMEOUT = Duration.ofSeconds(20L);
    private static final int MAX_REDIRECTS = 8;
    private static final HttpClient CLIENT = NetProxy.apply(HttpClient.newBuilder()).followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(10L)).build();
    private static final HttpClient NO_REDIRECTS = NetProxy.apply(HttpClient.newBuilder()).followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(10L)).build();

    private Http() {
    }

    public static HttpClient client() {
        return CLIENT;
    }

    public static HttpRequest.Builder request(String url, String ... headers) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url)).timeout(TIMEOUT).header("User-Agent", USER_AGENT);
        int i = 0;
        while (i + 1 < headers.length) {
            builder.setHeader(headers[i], headers[i + 1]);
            i += 2;
        }
        return builder;
    }

    public static HttpResponse<byte[]> send(HttpRequest request) throws IOException {
        return Http.send(CLIENT, request, HttpResponse.BodyHandlers.ofByteArray());
    }

    static <T> HttpResponse<T> send(HttpClient client, HttpRequest request, HttpResponse.BodyHandler<T> handler) throws IOException {
        HttpResponse<T> response;
        String proxy = NetProxy.address();
        try {
            response = Http.exchange(client, request, handler);
        }
        catch (IOException e) {
            if (proxy == null || Thread.currentThread().isInterrupted()) {
                throw e;
            }
            NetProxy.checkAfterFailure(request.uri().getHost());
            String message = e.getMessage();
            throw new IOException((message == null || message.isBlank() ? e.getClass().getName() : message) + " (through the proxy at " + proxy + ")", e);
        }
        if (response.body() == null) {
            if (proxy != null) {
                NetProxy.checkAfterFailure(request.uri().getHost());
            }
            throw Http.tunnelRefused(request.uri(), response.statusCode());
        }
        return response;
    }

    private static <T> HttpResponse<T> exchange(HttpClient client, HttpRequest request, HttpResponse.BodyHandler<T> handler) throws IOException {
        try {
            return client.send(request, handler);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while waiting for " + request.uri().getHost(), e);
        }
    }

    private static IOException tunnelRefused(URI uri, int status) {
        String proxy = NetProxy.address();
        String hint = status == 407 && proxy != null ? " Check the proxy login in tokens.yml." : "";
        return new IOException((String)(proxy == null ? "The local IP-version relay" : "The proxy at " + proxy) + " refused to open a tunnel to " + uri.getHost() + ": HTTP " + status + "." + hint);
    }

    public static HttpResponse<byte[]> get(String url, String ... headers) throws IOException {
        return Http.send(Http.request(url, headers).GET().build());
    }

    public static HttpResponse<String> post(String url, String body, String ... headers) throws IOException {
        HttpRequest request = Http.request(url, headers).POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build();
        return Http.send(CLIENT, request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    public static byte[] bytes(String url, String ... headers) throws IOException {
        HttpResponse<byte[]> response = Http.send(Http.request(url, headers).GET().build());
        Http.expectOk(response, url);
        return response.body();
    }

    public static String text(String url, String ... headers) throws IOException {
        return new String(Http.bytes(url, headers), StandardCharsets.UTF_8);
    }

    public static Json json(String url, String ... headers) throws IOException {
        return Json.parse(Http.text(url, headers));
    }

    public static String redirectOf(String url, String ... headers) throws IOException {
        HttpResponse<Void> response = Http.exchange(NO_REDIRECTS, Http.request(url, headers).GET().build(), HttpResponse.BodyHandlers.discarding());
        int status = response.statusCode();
        if (status >= 300 && status < 400) {
            String location = response.headers().firstValue("Location").orElse(null);
            return location == null ? null : URI.create(url).resolve(location).toString();
        }
        return null;
    }

    public static HttpResponse<InputStream> open(String url, long from, long to, String ... headers) throws IOException {
        return Http.open(url, from, to, null, headers);
    }

    public static HttpResponse<InputStream> open(String url, long from, long to, Guard guard, String ... headers) throws IOException {
        return Http.open(url, from, to, guard, TIMEOUT, headers);
    }

    public static HttpResponse<InputStream> open(String url, long from, long to, Guard guard, Duration timeout, String ... headers) throws IOException {
        URI target = URI.create(url);
        int hop = 0;
        while (true) {
            if (guard != null) {
                guard.check(target);
            }
            HttpRequest.Builder builder = HttpRequest.newBuilder(target).header("User-Agent", USER_AGENT).timeout(timeout);
            int i = 0;
            while (i + 1 < headers.length) {
                builder.setHeader(headers[i], headers[i + 1]);
                i += 2;
            }
            if (from > 0L || to >= 0L) {
                builder.header("Range", "bytes=" + from + "-" + (to >= 0L ? String.valueOf(to) : ""));
            }
            HttpResponse<InputStream> response = Http.send(guard == null ? CLIENT : NO_REDIRECTS, builder.GET().build(), HttpResponse.BodyHandlers.ofInputStream());
            int status = response.statusCode();
            String location = response.headers().firstValue("Location").orElse(null);
            if (guard == null || status < 300 || status >= 400 || location == null) {
                return response;
            }
            response.body().close();
            if (hop >= 8) {
                throw new IOException("Too many redirects from " + url);
            }
            target = target.resolve(location);
            ++hop;
        }
    }

    public static void expectOk(HttpResponse<?> response, String what) throws IOException {
        int status = response.statusCode();
        if (status < 200 || status >= 300) {
            throw new IOException("HTTP " + status + " from " + URI.create(response.request().uri().toString()).getHost() + (String)(what == null ? "" : " for " + Http.shorten(what)));
        }
    }

    private static String shorten(String url) {
        int query = url.indexOf(63);
        return query < 0 ? url : url.substring(0, query);
    }

    public static interface Guard {
        public void check(URI var1) throws IOException;
    }
}

