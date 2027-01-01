/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 */
package dev.valkdz.cdisc.command;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.config.Config;
import dev.valkdz.cdisc.util.Json;
import dev.valkdz.cdisc.util.NetProxy;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;

final class LogUpload {
    private static final URI ENDPOINT = URI.create("https://api.mclo.gs/1/log");
    private static final Path LOG = Path.of("logs", "latest.log");
    private static final int MAX_CHARS = 0x900000;
    private static final int MAX_PROBLEMS = 40;
    private static final int MAX_ENTRY_LINES = 80;
    private static final Set<String> PROBLEM_LEVELS = Set.of("WARN", "WARNING", "ERROR", "SEVERE", "FATAL");
    private static final Pattern ENTRY = Pattern.compile("^\\[\\d{2}:\\d{2}:\\d{2}(?: (\\w+)\\]|\\] \\[[^\\]]*/(\\w+)\\])");
    private static final String ISSUES = "https://github.com/valkdzx/CDisc-Music/issues";
    private static final String HIDDEN = "[hidden by CDisc]";
    private static final Pattern GOOGLE_TOKEN = Pattern.compile("1//[0-9A-Za-z_-]{20,}|ya29\\.[0-9A-Za-z._-]+");
    private static final Pattern LONG_TOKEN = Pattern.compile("[A-Za-z0-9_%-]{100,}={0,2}");
    private static final Pattern DOTTED_TOKEN = Pattern.compile("\\b[MNO][A-Za-z0-9_-]{23,27}\\.[A-Za-z0-9_-]{6}\\.[A-Za-z0-9_-]{27,40}\\b|\\beyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}");
    private static final Pattern YAML_EXCERPT = Pattern.compile("(?m)^([ \\t]+[^\\s:#][^:\\n]*:[ \\t]*)\\S[^\\n]*(\\r?\\n[ \\t]*\\^)");

    private LogUpload() {
    }

    static String upload(Main plugin, List<String> doctor) throws IOException, InterruptedException {
        List<String> problems;
        if (!Files.exists(LOG, new LinkOption[0])) {
            return null;
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(Files.newInputStream(LOG, new OpenOption[0]), StandardCharsets.UTF_8));){
            problems = LogUpload.problems(reader.lines().iterator());
        }
        if (problems.isEmpty()) {
            return null;
        }
        ArrayList<Object> out = new ArrayList<Object>();
        out.add("Uploaded with /cdisc admin logs for a CDisc issue report: https://github.com/valkdzx/CDisc-Music/issues");
        out.add("CDisc " + plugin.getDescription().getVersion() + " on " + Bukkit.getName() + " " + Bukkit.getVersion() + ", Java " + System.getProperty("java.version") + ", " + System.getProperty("os.name"));
        out.add("");
        for (String line : doctor) {
            out.add(line.replaceAll("[&\u00a7][0-9a-fk-orA-FK-OR]", ""));
        }
        out.add("");
        out.add("===== CDisc warnings and errors in " + String.valueOf(LOG) + " =====");
        out.addAll(problems);
        String content = LogUpload.hide(String.join((CharSequence)"\n", out), plugin.cdiscConfig());
        if (content.length() > 0x900000) {
            content = content.substring(content.length() - 0x900000);
        }
        HttpClient http = NetProxy.apply(HttpClient.newBuilder()).connectTimeout(Duration.ofSeconds(10L)).build();
        HttpRequest request = HttpRequest.newBuilder(ENDPOINT).timeout(Duration.ofSeconds(30L)).header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString("content=" + URLEncoder.encode(content, StandardCharsets.UTF_8))).build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        Json json = Json.parse(response.body());
        if (response.statusCode() != 200 || !json.get("success").asBoolean(false)) {
            String error = json.get("error").text();
            throw new IOException((String)(error != null ? error : "mclo.gs answered " + response.statusCode()));
        }
        return json.get("url").text();
    }

    static List<String> problems(Iterator<String> log) {
        LinkedHashMap<String, Problem> found = new LinkedHashMap<String, Problem>();
        int dropped = 0;
        ArrayList<String> entry = new ArrayList<String>();
        boolean problem = false;
        int cut = 0;
        while (true) {
            Matcher start;
            String line = log.hasNext() ? log.next() : null;
            Matcher matcher = start = line == null ? null : ENTRY.matcher(line);
            if (line != null && !start.find()) {
                if (problem && entry.size() < 80) {
                    entry.add(line);
                    continue;
                }
                if (!problem) continue;
                ++cut;
                continue;
            }
            if (problem && LogUpload.mentionsCdisc(entry)) {
                Problem known;
                String key;
                if (cut > 0) {
                    entry.add("\t... " + cut + " more lines");
                }
                found.put(key, new Problem(entry, (known = (Problem)found.remove(key = String.join((CharSequence)"\n", entry).replaceFirst("^\\[\\d{2}:\\d{2}:\\d{2}", "["))) == null ? 1 : known.times() + 1));
                if (found.size() > 40) {
                    found.remove(found.keySet().iterator().next());
                    ++dropped;
                }
            }
            if (line == null) break;
            entry = new ArrayList();
            entry.add(line);
            cut = 0;
            String level = start.group(1) != null ? start.group(1) : start.group(2);
            problem = PROBLEM_LEVELS.contains(level.toUpperCase(Locale.ROOT));
        }
        ArrayList<String> out = new ArrayList<String>();
        if (dropped > 0) {
            out.add("(" + dropped + " older warnings and errors left out)");
        }
        for (Problem kept : found.values()) {
            if (!out.isEmpty()) {
                out.add("");
            }
            out.addAll(kept.lines());
            if (kept.times() <= 1) continue;
            out.add("(" + kept.times() + " times in this log, the last one shown)");
        }
        return out;
    }

    private static boolean mentionsCdisc(List<String> entry) {
        for (String line : entry) {
            if (!line.toLowerCase(Locale.ROOT).contains("cdisc")) continue;
            return true;
        }
        return false;
    }

    private static String hide(String text, Config config) {
        for (String secret : new String[]{config.getSpotifyClientSecret(), config.getPOtoken(), config.getVisitorData(), config.getYandexMusicAccessToken(), config.getVkMusicUserToken(), config.getRemoteCipherServerPassword(), config.getPoTokenBackendPassword(), config.getProxyUsername(), config.getProxyPassword()}) {
            if (secret == null || secret.length() < 4) continue;
            text = text.replace(secret, HIDDEN);
        }
        return LogUpload.hideTokens(text);
    }

    static String hideTokens(String text) {
        text = GOOGLE_TOKEN.matcher(text).replaceAll(HIDDEN);
        text = DOTTED_TOKEN.matcher(text).replaceAll(HIDDEN);
        text = YAML_EXCERPT.matcher(text).replaceAll("$1[hidden by CDisc]$2");
        return LONG_TOKEN.matcher(text).replaceAll(HIDDEN);
    }

    private record Problem(List<String> lines, int times) {
    }
}

