/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.music;

import dev.valkdz.cdisc.audio.player.Http;
import dev.valkdz.cdisc.audio.source.DeviceCode;
import dev.valkdz.cdisc.util.Json;
import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.Consumer;

public final class YandexAccount {
    private static final String DEVICE_URL = "https://oauth.yandex.ru/device/code";
    private static final String TOKEN_URL = "https://oauth.yandex.ru/token";
    private static final String CLIENT_ID = "23cabbbdc6cd418abb4b39c32c41195d";
    private static final String CLIENT_SECRET = "53bc75238f0c4d08a118e51fe9203300";
    private static final String FORM = "application/x-www-form-urlencoded";

    private YandexAccount() {
    }

    public static String link(Consumer<DeviceCode> show) throws IOException {
        Json code = YandexAccount.post(DEVICE_URL, YandexAccount.form("client_id", CLIENT_ID, "device_id", UUID.randomUUID().toString().replace("-", ""), "device_name", "CDisc"));
        String deviceCode = code.path("device_code").asText(null);
        if (deviceCode == null) {
            throw new IOException("Yandex gave no device code: " + code.path("error_description").asText(code.path("error").asText("no answer")));
        }
        int expires = code.path("expires_in").asInt(300);
        show.accept(new DeviceCode(code.path("user_code").asText(""), code.path("verification_url").asText("https://ya.ru/device"), expires));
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
            Json answer = YandexAccount.post(TOKEN_URL, YandexAccount.form("grant_type", "device_code", "code", deviceCode, "client_id", CLIENT_ID, "client_secret", CLIENT_SECRET));
            String error = answer.path("error").asText(null);
            if ("authorization_pending".equals(error)) continue;
            if ("slow_down".equals(error)) {
                interval += 2000L;
                continue;
            }
            if (error != null) {
                throw new IOException(answer.path("error_description").asText(error));
            }
            String token = answer.path("access_token").asText(null);
            if (token == null) {
                throw new IOException("Yandex signed in but gave no token");
            }
            return token;
        }
        throw new IOException("the code expired before it was entered");
    }

    private static String form(String ... pairs) {
        StringBuilder body = new StringBuilder();
        int i = 0;
        while (i + 1 < pairs.length) {
            if (!body.isEmpty()) {
                body.append('&');
            }
            body.append(pairs[i]).append('=').append(URLEncoder.encode(pairs[i + 1], StandardCharsets.UTF_8));
            i += 2;
        }
        return body.toString();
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
}

