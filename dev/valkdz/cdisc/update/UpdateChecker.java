/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.md_5.bungee.api.chat.BaseComponent
 *  org.bukkit.Bukkit
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.EventPriority
 *  org.bukkit.event.Listener
 *  org.bukkit.event.player.PlayerJoinEvent
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.update;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.util.Chat;
import dev.valkdz.cdisc.util.Json;
import dev.valkdz.cdisc.util.NetProxy;
import dev.valkdz.cdisc.util.Tasks;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.md_5.bungee.api.chat.BaseComponent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

public class UpdateChecker
implements Listener {
    private static final String PROJECT_ID = "uQjcky5I";
    private static final String VERSIONS_API = "https://api.modrinth.com/v2/project/uQjcky5I/version";
    private static final String PROJECT_PAGE = "https://modrinth.com/plugin/cdisc-music";
    private static final String GITHUB_LATEST = "https://api.github.com/repos/valkdzx/CDisc-Music/releases/latest";
    private static final Set<String> BUKKIT_LOADERS = Set.of("bukkit", "spigot", "paper", "purpur", "folia");
    private static final Pattern DIGITS = Pattern.compile("\\d+");
    private final Main plugin;
    private final HttpClient http;
    private volatile String latestVersion;
    private volatile String announcedVersion;
    private volatile boolean modrinthMissing;
    private Tasks.Handle task;

    public UpdateChecker(Main plugin) {
        this.plugin = plugin;
        this.http = NetProxy.apply(HttpClient.newBuilder()).connectTimeout(Duration.ofSeconds(5L)).followRedirects(HttpClient.Redirect.NORMAL).build();
    }

    public boolean isUpdateAvailable() {
        return this.latestVersion != null;
    }

    public String getLatestVersion() {
        return this.latestVersion;
    }

    public String getDownloadUrl() {
        return this.latestVersion == null ? null : PROJECT_PAGE;
    }

    public void check() {
        this.stop();
        if (!this.plugin.cdiscConfig().isUpdateCheckerEnabled()) {
            return;
        }
        this.modrinthMissing = false;
        long periodTicks = (long)this.plugin.cdiscConfig().getUpdateIntervalHours() * 72000L;
        this.task = periodTicks <= 0L ? Tasks.async((Plugin)this.plugin, this::runCheck) : Tasks.asyncTimer((Plugin)this.plugin, this::runCheck, 100L, periodTicks);
    }

    public void stop() {
        if (this.task != null) {
            this.task.cancel();
            this.task = null;
        }
    }

    private void runCheck() {
        String current = this.plugin.getDescription().getVersion();
        String serverVersion = UpdateChecker.serverMinecraftVersion();
        Release newest = UpdateChecker.newer(this.fromModrinth(), this.fromGitHub());
        if (newest == null) {
            return;
        }
        if (UpdateChecker.compareVersions(newest.version(), current) <= 0) {
            this.latestVersion = null;
            if (this.announcedVersion == null) {
                this.announcedVersion = current;
                this.plugin.getLogger().info("Up to date (running " + current + ", newest on " + newest.where() + " " + newest.version() + ").");
            }
            return;
        }
        this.latestVersion = newest.version();
        if (newest.version().equals(this.announcedVersion)) {
            return;
        }
        this.announcedVersion = newest.version();
        this.plugin.getLogger().warning("A new version is available: " + newest.version() + " (running " + current + ", server " + serverVersion + ")");
        this.plugin.getLogger().warning("Download: https://modrinth.com/plugin/cdisc-music");
        if (!newest.supports(serverVersion)) {
            this.plugin.getLogger().warning("Note: " + newest.version() + " does not list Minecraft " + serverVersion + " among its tested versions \u2014 check the release page before updating.");
        }
        Tasks.global((Plugin)this.plugin, () -> {
            if (!this.plugin.cdiscConfig().isUpdateNotifyOps()) {
                return;
            }
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!p.isOp()) continue;
                Tasks.onEntity((Plugin)this.plugin, (Entity)p, () -> this.notifyPlayer(p));
            }
        });
    }

    @EventHandler(priority=EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        if (!this.isUpdateAvailable()) {
            return;
        }
        if (!this.plugin.cdiscConfig().isUpdateNotifyOps()) {
            return;
        }
        Player player = event.getPlayer();
        if (!player.isOp()) {
            return;
        }
        Tasks.entityLater((Plugin)this.plugin, (Entity)player, () -> {
            if (player.isOnline()) {
                this.notifyPlayer(player);
            }
        }, 40L);
    }

    private void notifyPlayer(Player player) {
        String version = this.latestVersion;
        if (version == null) {
            return;
        }
        String line = this.plugin.getMessageManager().get(player, "update.available", version, this.plugin.getDescription().getVersion());
        String hover = this.plugin.getMessageManager().get(player, "update.hover", new Object[0]);
        Chat.send(player, new BaseComponent[]{Chat.link(line, PROJECT_PAGE, hover)});
    }

    private static boolean sameFamily(String a, String b) {
        if (a.equals(b)) {
            return true;
        }
        int[] left = UpdateChecker.numericParts(a);
        int[] right = UpdateChecker.numericParts(b);
        if (left.length < 2 || right.length < 2) {
            return false;
        }
        return left[0] == right[0] && left[1] == right[1];
    }

    private static Release newer(Release a, Release b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return UpdateChecker.compareVersions(b.version(), a.version()) > 0 ? b : a;
    }

    private Release fromModrinth() {
        if (this.modrinthMissing) {
            return null;
        }
        try {
            return this.fetchModrinth();
        }
        catch (Exception e) {
            this.plugin.getLogger().warning("Update check on Modrinth failed: " + String.valueOf(e));
            return null;
        }
    }

    private Release fetchModrinth() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(VERSIONS_API)).timeout(Duration.ofSeconds(10L)).header("User-Agent", "valkdz/CDisc/" + this.plugin.getDescription().getVersion() + " (modrinth update check)").header("Accept", "application/json").GET().build();
        HttpResponse<String> response = this.http.send(request, HttpResponse.BodyHandlers.ofString());
        int status = response.statusCode();
        if (status == 404) {
            this.modrinthMissing = true;
            this.plugin.getLogger().warning("Update check: Modrinth has no project uQjcky5I (HTTP 404). Only GitHub is asked until restart.");
            return null;
        }
        if (status == 429) {
            this.plugin.getLogger().warning("Update check: rate limited by Modrinth (HTTP 429), will try again on the next check.");
            return null;
        }
        if (status != 200) {
            this.plugin.getLogger().warning("Update check: Modrinth returned HTTP " + status);
            return null;
        }
        Json root = Json.parse(response.body());
        if (root == null || root.isNull()) {
            this.plugin.getLogger().warning("Update check: Modrinth returned no version list.");
            return null;
        }
        Release best = null;
        int read = 0;
        for (Json entry : root.values()) {
            String number;
            ++read;
            if (!"release".equals(entry.get("version_type").text()) || !UpdateChecker.runsOnBukkit(entry) || (number = entry.get("version_number").text()) == null || number.isBlank() || best != null && UpdateChecker.compareVersions(number, best.version()) <= 0) continue;
            best = new Release(number, "Modrinth", UpdateChecker.textList(entry.get("game_versions")));
        }
        if (best == null) {
            this.plugin.getLogger().warning("Update check: Modrinth listed no releases for a Bukkit-family server (" + read + " versions read).");
        }
        return best;
    }

    private Release fromGitHub() {
        try {
            return this.fetchGitHub();
        }
        catch (Exception e) {
            this.plugin.getLogger().warning("Update check on GitHub failed: " + String.valueOf(e));
            return null;
        }
    }

    private Release fetchGitHub() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(GITHUB_LATEST)).timeout(Duration.ofSeconds(10L)).header("User-Agent", "valkdz/CDisc/" + this.plugin.getDescription().getVersion() + " (update check)").header("Accept", "application/vnd.github+json").GET().build();
        HttpResponse<String> response = this.http.send(request, HttpResponse.BodyHandlers.ofString());
        int status = response.statusCode();
        if (status == 404) {
            return null;
        }
        if (status == 403 || status == 429) {
            this.plugin.getLogger().warning("Update check: rate limited by GitHub (HTTP " + status + "), will try again on the next check.");
            return null;
        }
        if (status != 200) {
            this.plugin.getLogger().warning("Update check: GitHub returned HTTP " + status);
            return null;
        }
        return UpdateChecker.githubRelease(Json.parse(response.body()));
    }

    static Release githubRelease(Json root) {
        if (root == null || root.isNull() || root.get("draft").asBoolean(false) || root.get("prerelease").asBoolean(false)) {
            return null;
        }
        String tag = root.get("tag_name").text();
        if (tag == null || tag.isBlank()) {
            return null;
        }
        String number = tag.startsWith("v") || tag.startsWith("V") ? tag.substring(1) : tag;
        return new Release(number, "GitHub", List.of());
    }

    private static boolean runsOnBukkit(Json entry) {
        for (Json loader : entry.get("loaders").values()) {
            String name = loader.text();
            if (name == null || !BUKKIT_LOADERS.contains(name.toLowerCase(Locale.ROOT))) continue;
            return true;
        }
        return false;
    }

    private static List<String> textList(Json array) {
        ArrayList<String> out = new ArrayList<String>();
        for (Json item : array.values()) {
            String text = item.text();
            if (text == null) continue;
            out.add(text);
        }
        return out;
    }

    private static String serverMinecraftVersion() {
        String raw = Bukkit.getBukkitVersion();
        int dash = raw.indexOf(45);
        return dash > 0 ? raw.substring(0, dash) : raw;
    }

    static int compareVersions(String a, String b) {
        int[] left = UpdateChecker.numericParts(a);
        int[] right = UpdateChecker.numericParts(b);
        int len = Math.max(left.length, right.length);
        for (int i = 0; i < len; ++i) {
            int y;
            int x = i < left.length ? left[i] : 0;
            int n = y = i < right.length ? right[i] : 0;
            if (x == y) continue;
            return Integer.compare(x, y);
        }
        return 0;
    }

    private static int[] numericParts(String version) {
        if (version == null) {
            return new int[0];
        }
        ArrayList<Integer> parts = new ArrayList<Integer>();
        Matcher matcher = DIGITS.matcher(version);
        while (matcher.find()) {
            try {
                parts.add(Integer.parseInt(matcher.group()));
            }
            catch (NumberFormatException e) {
                parts.add(0);
            }
        }
        int[] out = new int[parts.size()];
        for (int i = 0; i < out.length; ++i) {
            out[i] = (Integer)parts.get(i);
        }
        return out;
    }

    record Release(String version, String where, List<String> gameVersions) {
        boolean supports(String serverVersion) {
            if (this.gameVersions.isEmpty()) {
                return true;
            }
            for (String listed : this.gameVersions) {
                if (!UpdateChecker.sameFamily(listed, serverVersion)) continue;
                return true;
            }
            return false;
        }
    }
}

