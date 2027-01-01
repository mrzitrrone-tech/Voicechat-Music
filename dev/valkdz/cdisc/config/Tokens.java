/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.configuration.Configuration
 *  org.bukkit.configuration.file.FileConfiguration
 *  org.bukkit.configuration.file.YamlConfiguration
 */
package dev.valkdz.cdisc.config;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.config.TokensJsonMigration;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

public final class Tokens {
    public static final String FILE_NAME = "tokens.yml";
    private static final String SPOTIFY = "spotify";
    private static final String YANDEX = "yandex-music";
    private static final String VK = "vk-music";
    private static final String YOUTUBE = "youtube";
    private static final String YOUTUBE_ACCOUNT = "youtube-account";
    private static final String CIPHER = "remote-cipher-server";
    private static final String PO_TOKEN_BACKEND = "po-token-backend";
    private static final String PROXY = "proxy";
    private final Main plugin;
    private final File file;
    private FileConfiguration cfg;

    public Tokens(Main plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), FILE_NAME);
        TokensJsonMigration.run(plugin);
        this.reload();
    }

    public void reload() {
        if (!this.file.exists()) {
            this.plugin.saveResource(FILE_NAME, false);
        }
        this.cfg = YamlConfiguration.loadConfiguration((File)this.file);
        InputStream bundled = this.plugin.getResource(FILE_NAME);
        if (bundled != null) {
            this.cfg.setDefaults((Configuration)YamlConfiguration.loadConfiguration((Reader)new InputStreamReader(bundled, StandardCharsets.UTF_8)));
        }
    }

    public void save() {
        try {
            this.cfg.save(this.file);
        }
        catch (Exception e) {
            this.plugin.getLogger().severe("Couldn't write tokens.yml: " + e.getMessage());
        }
    }

    public boolean exists() {
        return this.file.exists();
    }

    public String spotifyClientId() {
        return this.string(SPOTIFY, "client-id");
    }

    public String spotifyClientSecret() {
        return this.string(SPOTIFY, "client-secret");
    }

    public String yandexAccessToken() {
        return this.string(YANDEX, "access-token");
    }

    public String vkUserToken() {
        return this.string(VK, "user-token");
    }

    public String youtubePoToken() {
        return this.string(YOUTUBE, "po-token");
    }

    public String youtubeVisitorData() {
        return this.string(YOUTUBE, "visitor-data");
    }

    public String youtubeRefreshToken() {
        return this.string(YOUTUBE_ACCOUNT, "refresh-token");
    }

    public String cipherPassword() {
        return this.string(CIPHER, "password");
    }

    public String poTokenBackendPassword() {
        return this.string(PO_TOKEN_BACKEND, "password");
    }

    public String poTokenBackendUrl() {
        return this.string(PO_TOKEN_BACKEND, "url");
    }

    public String proxyUsername() {
        return this.string(PROXY, "username");
    }

    public String proxyPassword() {
        return this.string(PROXY, "password");
    }

    public void setSpotify(String clientId, String clientSecret) {
        this.set(SPOTIFY, "client-id", clientId);
        this.set(SPOTIFY, "client-secret", clientSecret);
    }

    public void setYandexAccessToken(String token) {
        this.set(YANDEX, "access-token", token);
    }

    public void setVkUserToken(String token) {
        this.set(VK, "user-token", token);
    }

    public void setYoutubePoToken(String token) {
        this.set(YOUTUBE, "po-token", token);
    }

    public void setYoutubeVisitorData(String data) {
        this.set(YOUTUBE, "visitor-data", data);
    }

    public void setYoutubeRefreshToken(String token) {
        this.set(YOUTUBE_ACCOUNT, "refresh-token", token);
    }

    public void setCipherPassword(String password) {
        this.set(CIPHER, "password", password);
    }

    private String string(String section, String key) {
        return Tokens.normalise(this.raw(section, key, ""));
    }

    private String raw(String section, String key, String fallback) {
        return this.cfg.getString(Tokens.path(section, key), fallback);
    }

    private boolean bool(String section, String key, boolean fallback) {
        return this.cfg.getBoolean(Tokens.path(section, key), fallback);
    }

    private void set(String section, String key, Object value) {
        this.cfg.set(Tokens.path(section, key), value);
    }

    private static String path(String section, String key) {
        return section + "." + key;
    }

    private static String normalise(String value) {
        String trimmed = value == null ? "" : value.trim();
        return trimmed.equalsIgnoreCase("null") || trimmed.equalsIgnoreCase("none") ? "" : trimmed;
    }
}

