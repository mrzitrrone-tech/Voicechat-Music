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
import dev.valkdz.cdisc.audio.source.BackendNodes;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

public final class SourcesConfig {
    public static final String FILE_NAME = "sources.yml";
    private static volatile String selectedBackendBase = "https://2281273.xyz";
    private final Main plugin;
    private final File file;
    private FileConfiguration cfg;

    public SourcesConfig(Main plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), FILE_NAME);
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
            this.plugin.getLogger().severe("Couldn't write sources.yml: " + e.getMessage());
        }
    }

    public boolean exists() {
        return this.file.exists();
    }

    public boolean isEnabled(String id, boolean fallback) {
        return this.cfg.getBoolean("enabled." + id, fallback);
    }

    public int searchDefaultResults() {
        return SourcesConfig.clampResults(this.cfg.getInt("search.default-results", 5), this.searchMaxResults(null));
    }

    public int searchMaxResults(String sourceId) {
        int global = SourcesConfig.clampResults(this.cfg.getInt("search.max-results", 10), 10);
        if (sourceId == null) {
            return global;
        }
        int perSource = this.cfg.getInt("search.per-source." + sourceId, global);
        return Math.min(global, SourcesConfig.clampResults(perSource, 10));
    }

    private static int clampResults(int value, int ceiling) {
        return Math.max(1, Math.min(value, ceiling));
    }

    public String localFolder() {
        String folder = this.cfg.getString("local.folder", "local");
        return folder == null || folder.isBlank() ? "local" : folder.trim();
    }

    public Set<String> localExtensions() {
        List<String> configured = this.cfg.getStringList("local.extensions");
        if (configured.isEmpty()) {
            configured = List.of("mp3", "ogg", "flac", "wav", "m4a", "aac", "opus", "webm");
        }
        HashSet<String> types = new HashSet<String>();
        for (String entry : configured) {
            if (entry == null) continue;
            String clean = entry.trim().toLowerCase(Locale.ROOT);
            if (clean.startsWith(".")) {
                clean = clean.substring(1);
            }
            if (clean.isEmpty()) continue;
            types.add(clean);
        }
        return Set.copyOf(types);
    }

    public int localMaxFiles() {
        return Math.max(1, this.cfg.getInt("local.max-files", 5000));
    }

    public boolean downloadEnabled() {
        return this.cfg.getBoolean("local.download.enabled", true);
    }

    public long downloadMaxBytes() {
        return Math.max(1L, this.cfg.getLong("local.download.max-size-mb", 100L)) * 1024L * 1024L;
    }

    public int downloadTimeoutSeconds() {
        return Math.max(5, this.cfg.getInt("local.download.timeout-seconds", 120));
    }

    public boolean soundcloudProxy() {
        return this.cfg.getBoolean("soundcloud.proxy", false);
    }

    public String soundcloudProxyUrl() {
        String url = this.cfg.getString("soundcloud.proxy-url");
        return this.routeDefaultNode(url, "soundcloud");
    }

    public String yandexMusicBackendUrl() {
        return this.routeDefaultNode(this.cfg.getString("yandex-music.backend-url"), "yandex");
    }

    public String vkMusicBackendUrl() {
        return this.routeDefaultNode(this.cfg.getString("vk-music.backend-url"), "vk");
    }

    public boolean musicProxy(String service) {
        return this.cfg.getBoolean(service + ".proxy", false);
    }

    public boolean musicOnlyBackend(String service) {
        return this.cfg.getBoolean(service + ".work-only-on-backend", false);
    }

    public List<BackendNodes.Node> backendNodes() {
        List configured = this.cfg.getMapList("nodes.list");
        ArrayList<BackendNodes.Node> nodes = new ArrayList<BackendNodes.Node>();
        for (Map row : configured) {
            String clean;
            Object name = row.get("name");
            Object url = row.get("url");
            if (name == null || url == null || url.toString().isBlank() || !(clean = url.toString().trim().replaceAll("/+$", "")).matches("https?://[^\\s]+")) continue;
            nodes.add(new BackendNodes.Node(name.toString().trim(), clean));
        }
        if (nodes.isEmpty()) {
            nodes.add(new BackendNodes.Node("main", "https://2281273.xyz"));
        }
        return List.copyOf(nodes);
    }

    public int backendNodeTimeoutMs() {
        return Math.max(500, Math.min(10000, this.cfg.getInt("nodes.probe-timeout-ms", 3000)));
    }

    public String routeDefaultNode(String configured, String path) {
        if (configured == null || configured.isBlank()) {
            return "";
        }
        String clean = configured.trim();
        if (clean.equals("https://2281273.xyz/" + path) || clean.equals("https://node1.2281273.xyz/" + path) || clean.equals("https://de.2281273.xyz/" + path)) {
            return selectedBackendBase + "/" + path;
        }
        return clean;
    }

    public static void selectBackendBase(String base) {
        if (base != null && !base.isBlank()) {
            selectedBackendBase = base.replaceAll("/+$", "");
        }
    }

    public String poTokenBackendUrl() {
        String url = this.cfg.getString("youtube.po-token-backend.url", "https://2281273.xyz/cdisc/public-youtube-data").trim();
        return this.routeDefaultNode(url, "cdisc/public-youtube-data");
    }

    private String blankable(String path) {
        String url = this.cfg.getString(path);
        return url == null ? "" : url.trim();
    }

    public String youtubeSetupGuideUrl() {
        String url = this.cfg.getString("youtube.setup-guide-url");
        return url == null ? "" : url.trim();
    }

    public boolean youtubeFallbackApi() {
        return this.cfg.getBoolean("youtube.fallback-api", true);
    }

    public boolean youtubeProxy() {
        return this.cfg.getBoolean("youtube.proxy", false);
    }

    public boolean youtubeOnlyBackend() {
        return this.cfg.getBoolean("youtube.work-only-on-backend", false);
    }

    public int youtubeSignatureTimestamp() {
        return this.cfg.getInt("youtube.signature-timestamp", 20684);
    }

    public boolean youtubeSabr() {
        return this.cfg.getBoolean("youtube.sabr", true);
    }

    public boolean youtubeAccount() {
        return this.cfg.getBoolean("youtube.account", true);
    }

    public String youtubeWebClientVersion() {
        String version = this.cfg.getString("youtube.web-client-version");
        return version == null || version.isBlank() ? "2.20260828.01.00" : version.trim();
    }

    public String proxyAddress() {
        String address = this.cfg.getString("proxy.address");
        return address == null ? "" : address.trim();
    }

    public String ipVersion() {
        String version = this.cfg.getString("proxy.ip-version");
        return version == null ? "any" : version.trim();
    }

    public String remoteCipherUrl() {
        String url = this.cfg.getString("youtube.remote-cipher.url");
        return url == null ? "" : url.trim();
    }

    public int poTokenTimeoutSeconds() {
        return Math.max(5, this.cfg.getInt("youtube.po-token-backend.timeout-seconds", 60));
    }

    FileConfiguration raw() {
        return this.cfg;
    }
}

