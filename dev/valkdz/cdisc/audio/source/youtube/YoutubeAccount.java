/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.youtube;

import dev.valkdz.cdisc.audio.player.Http;
import dev.valkdz.cdisc.audio.source.DeviceCode;
import dev.valkdz.cdisc.audio.source.youtube.InnerTubePlayer;
import dev.valkdz.cdisc.util.Json;
import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class YoutubeAccount {
    private static final String TV_PAGE = "https://www.youtube.com/tv";
    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    private static final String DEVICE_URL = "https://oauth2.googleapis.com/device/code";
    private static final String SCOPES = "http://gdata.youtube.com https://www.googleapis.com/auth/youtube";
    private static final String FORM = "application/x-www-form-urlencoded";
    private static final String COBALT_UA = "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/25.lts.30.1034943-gold (unlike Gecko), Unknown_TV_Unknown_0/Unknown (Unknown, Unknown)";
    static final int VARIANTS = 2;
    private static final String COBALT_VARIANT_UA = "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version";
    private static final String TIZEN_UA = "Mozilla/5.0 (SMART-TV; Linux; Tizen 2.4.0) AppleWebKit/538.1 (KHTML, like Gecko) Version/2.4.0 TV Safari/538.1";
    private static final Pattern BUNDLE = Pattern.compile("src\\s*=\\s*['\"](/s/_/kabuki/_/js/[^'\"]+m=base)['\"]");
    private static final Pattern CLIENT = Pattern.compile("clientId:\"([^\"]+)\",[^\"]*?:\"([^\"]+)\"");
    private static final Pattern VERSION = Pattern.compile("\"INNERTUBE_CLIENT_VERSION\":\"\\d+\\.(\\d{8})");
    private static final long PAGE_TTL_MS = 21600000L;
    private static final long RENEW_AHEAD_MS = 600000L;
    private static final String FALLBACK_DATE = "20261014";
    private volatile String refreshToken;
    private volatile boolean signedOut;
    private String clientId;
    private String clientSecret;
    private String bundle;
    private String versionDate;
    private long pageUntil;
    private String accessToken;
    private long accessUntil;
    private final AtomicBoolean renewing = new AtomicBoolean();

    synchronized String versionClaimed() {
        return "5." + (this.versionDate == null ? FALLBACK_DATE : this.versionDate);
    }

    static String variantName(int variant) {
        return variant == 0 ? "cobalt" : "tizen";
    }

    public synchronized void useToken(String token) {
        String wanted = YoutubeAccount.blankToNull(token);
        if (Objects.equals(wanted, this.refreshToken)) {
            return;
        }
        this.refreshToken = wanted;
        this.signedOut = false;
        this.accessToken = null;
        this.accessUntil = 0L;
    }

    public boolean usable() {
        return this.refreshToken != null && !this.signedOut;
    }

    public boolean linked() {
        return this.refreshToken != null;
    }

    public boolean signedOut() {
        return this.signedOut;
    }

    public void warmUp() {
        if (!this.usable()) {
            return;
        }
        CompletableFuture.runAsync(() -> {
            try {
                this.token();
            }
            catch (IOException iOException) {
                // empty catch block
            }
        });
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public void renewIfDue() {
        boolean due;
        if (!this.usable()) {
            return;
        }
        long now = System.currentTimeMillis();
        YoutubeAccount youtubeAccount = this;
        synchronized (youtubeAccount) {
            due = this.accessToken == null || now > this.accessUntil - 600000L || now > this.pageUntil;
        }
        if (due) {
            this.renewLater();
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    InnerTubePlayer.ClientIdentity identity(int signatureTimestamp, int variant) throws IOException {
        String date;
        String token = this.token();
        YoutubeAccount youtubeAccount = this;
        synchronized (youtubeAccount) {
            date = this.versionDate == null ? FALLBACK_DATE : this.versionDate;
        }
        if (variant == 0) {
            return new InnerTubePlayer.ClientIdentity("TVHTML5", 7, "5." + date, null, null, COBALT_VARIANT_UA, null, null, null, null, token, signatureTimestamp);
        }
        return new InnerTubePlayer.ClientIdentity("TVHTML5", 7, "5." + date, "Tizen", "2.4.0", TIZEN_UA, null, null, null, null, token, signatureTimestamp);
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private String token() throws IOException {
        long now = System.currentTimeMillis();
        YoutubeAccount youtubeAccount = this;
        synchronized (youtubeAccount) {
            if (this.accessToken != null && now < this.accessUntil) {
                if (now > this.accessUntil - 600000L || now > this.pageUntil) {
                    this.renewLater();
                }
                return this.accessToken;
            }
        }
        return this.refresh();
    }

    private void renewLater() {
        if (!this.renewing.compareAndSet(false, true)) {
            return;
        }
        CompletableFuture.runAsync(() -> {
            try {
                if (System.currentTimeMillis() > this.pageUntilNow()) {
                    this.readPage();
                }
                this.refresh();
            }
            catch (IOException iOException) {
            }
            finally {
                this.renewing.set(false);
            }
        });
    }

    private synchronized long pageUntilNow() {
        return this.pageUntil;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private String refresh() throws IOException {
        String token = this.refreshToken;
        if (token == null || this.signedOut) {
            throw new IOException("no YouTube account is linked");
        }
        Json answer = YoutubeAccount.post(TOKEN_URL, this.form(true, "refresh_token", token, "grant_type", "refresh_token"));
        String error = answer.path("error").asText(null);
        if ("invalid_client".equals(error)) {
            this.forgetClient();
            answer = YoutubeAccount.post(TOKEN_URL, this.form(true, "refresh_token", token, "grant_type", "refresh_token"));
            error = answer.path("error").asText(null);
        }
        if ("invalid_grant".equals(error)) {
            this.signedOut = true;
            throw new IOException("the linked YouTube account was signed out; run /cdisc admin oauth-setup again");
        }
        String access = answer.path("access_token").asText(null);
        if (access == null) {
            throw new IOException("Google refused to renew the YouTube token: " + error);
        }
        YoutubeAccount youtubeAccount = this;
        synchronized (youtubeAccount) {
            this.accessToken = access;
            this.accessUntil = System.currentTimeMillis() + answer.path("expires_in").asLong(3600L) * 1000L;
        }
        return access;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public String link(Consumer<DeviceCode> show) throws IOException {
        Json code = YoutubeAccount.post(DEVICE_URL, this.form(false, "scope", SCOPES, "device_id", UUID.randomUUID().toString().replace("-", ""), "device_model", "ytlr::"));
        String deviceCode = code.path("device_code").asText(null);
        if (deviceCode == null) {
            throw new IOException("Google gave no device code: " + code.path("error").asText("no answer"));
        }
        int expires = code.path("expires_in").asInt(1800);
        show.accept(new DeviceCode(code.path("user_code").asText(""), code.path("verification_url").asText("https://www.google.com/device"), expires));
        long interval = (long)Math.max(1, code.path("interval").asInt(5)) * 1000L;
        long deadline = System.currentTimeMillis() + (long)expires * 1000L;
        while (System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(interval);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("the sign-in was interrupted", e);
            }
            Json answer = YoutubeAccount.post(TOKEN_URL, this.form(true, "code", deviceCode, "grant_type", "http://oauth.net/grant_type/device/1.0"));
            String error = answer.path("error").asText(null);
            if ("authorization_pending".equals(error)) continue;
            if ("slow_down".equals(error)) {
                interval += 2000L;
                continue;
            }
            if (error != null) {
                throw new IOException(answer.path("error_description").asText(error));
            }
            String kept = answer.path("refresh_token").asText(null);
            if (kept == null) {
                throw new IOException("Google signed in but gave no refresh token");
            }
            YoutubeAccount youtubeAccount = this;
            synchronized (youtubeAccount) {
                this.refreshToken = kept;
                this.signedOut = false;
                this.accessToken = answer.path("access_token").asText(null);
                this.accessUntil = System.currentTimeMillis() + answer.path("expires_in").asLong(3600L) * 1000L;
            }
            return kept;
        }
        throw new IOException("the code expired before it was entered");
    }

    private String form(boolean withSecret, String ... pairs) throws IOException {
        String[] client = this.client();
        StringBuilder body = new StringBuilder("client_id=").append(YoutubeAccount.encode(client[0]));
        if (withSecret) {
            body.append("&client_secret=").append(YoutubeAccount.encode(client[1]));
        }
        int i = 0;
        while (i + 1 < pairs.length) {
            body.append('&').append(pairs[i]).append('=').append(YoutubeAccount.encode(pairs[i + 1]));
            i += 2;
        }
        return body.toString();
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private String[] client() throws IOException {
        String script;
        Matcher found;
        YoutubeAccount youtubeAccount = this;
        synchronized (youtubeAccount) {
            if (this.clientId != null) {
                return new String[]{this.clientId, this.clientSecret};
            }
        }
        if (this.bundleUrl() == null) {
            this.readPage();
        }
        if (!(found = CLIENT.matcher(script = Http.text("https://www.youtube.com" + this.bundleUrl(), "User-Agent", COBALT_UA))).find()) {
            throw new IOException("the YouTube TV app no longer names its sign-in client");
        }
        YoutubeAccount youtubeAccount2 = this;
        synchronized (youtubeAccount2) {
            this.clientId = found.group(1);
            this.clientSecret = found.group(2);
            return new String[]{this.clientId, this.clientSecret};
        }
    }

    private synchronized String bundleUrl() {
        return this.bundle;
    }

    private synchronized void forgetClient() {
        this.clientId = null;
        this.clientSecret = null;
        this.bundle = null;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private void readPage() throws IOException {
        String page = Http.text(TV_PAGE, "User-Agent", COBALT_UA, "Accept-Language", "en-US,en;q=0.9");
        Matcher script = BUNDLE.matcher(page);
        Matcher version = VERSION.matcher(page);
        YoutubeAccount youtubeAccount = this;
        synchronized (youtubeAccount) {
            if (script.find()) {
                if (!script.group(1).equals(this.bundle)) {
                    this.clientId = null;
                    this.clientSecret = null;
                }
                this.bundle = script.group(1);
            }
            if (version.find()) {
                this.versionDate = version.group(1);
            }
            this.pageUntil = System.currentTimeMillis() + 21600000L;
        }
        if (this.bundleUrl() == null) {
            throw new IOException("the YouTube TV page carried no app script");
        }
    }

    private static Json post(String url, String body) throws IOException {
        HttpResponse<String> response = Http.post(url, body, "Content-Type", FORM);
        try {
            return Json.parse(response.body());
        }
        catch (IOException e) {
            throw new IOException(url + " answered " + response.statusCode(), e);
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}

