/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.youtube;

import dev.valkdz.cdisc.audio.player.Http;
import dev.valkdz.cdisc.util.Json;
import java.io.IOException;
import java.net.http.HttpResponse;

final class RemoteCipher {
    private final String endpoint;
    private final String password;

    RemoteCipher(String base, String password) {
        this.endpoint = (String)(base.endsWith("/") ? base : base + "/") + "resolve_url";
        this.password = password == null ? "" : password;
    }

    String resolve(String streamUrl, String playerUrl, String n) throws IOException {
        Json body = Json.object().put("stream_url", streamUrl).put("player_url", playerUrl);
        if (n != null) {
            body.put("n_param", n);
        }
        return this.send(body);
    }

    String resolveSigned(String streamUrl, String playerUrl, String signature, String signatureKey, String n) throws IOException {
        Json body = Json.object().put("stream_url", streamUrl).put("player_url", playerUrl).put("encrypted_signature", signature == null ? "" : signature).put("signature_key", signatureKey == null || signatureKey.isBlank() ? "sig" : signatureKey).put("n_param", n == null ? "" : n);
        return this.send(body);
    }

    private String send(Json body) throws IOException {
        HttpResponse<String> response;
        HttpResponse<String> httpResponse = response = this.password.isBlank() ? Http.post(this.endpoint, body.toString(), "Content-Type", "application/json", "User-Agent", "CDisc Music Plugin") : Http.post(this.endpoint, body.toString(), "Content-Type", "application/json", "User-Agent", "CDisc Music Plugin", "Authorization", this.password);
        if (response.statusCode() != 200) {
            throw new IOException("The remote cipher answered HTTP " + response.statusCode());
        }
        String resolved = Json.parse(response.body()).path("resolved_url").asText(null);
        if (resolved == null || resolved.isBlank()) {
            throw new IOException("The remote cipher resolved nothing");
        }
        return resolved;
    }
}

