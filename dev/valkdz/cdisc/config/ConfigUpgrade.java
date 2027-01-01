/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.configuration.ConfigurationSection
 *  org.bukkit.configuration.file.YamlConfiguration
 */
package dev.valkdz.cdisc.config;

import dev.valkdz.cdisc.Main;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileAttribute;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

public final class ConfigUpgrade {
    static final char SEP = '\u0000';
    private static final String BASELINE_FOLDER = ".shipped";
    private static final String BACKUP_FOLDER = "old";
    private static final Pattern KEY = Pattern.compile("^(\\s*)([^#:][^:]*):(?:\\s+(.*?))?\\s*$");
    public static final List<String> FILES = List.of("config.yml", "sources.yml", "tokens.yml", "permissions.yml", "languages/ar_SA.yml", "languages/de_DE.yml", "languages/en_US.yml", "languages/es_ES.yml", "languages/he_IL.yml", "languages/ru_RU.yml", "languages/uk_UA.yml");

    private ConfigUpgrade() {
    }

    public static void runAll(Main plugin) {
        ConfigUpgrade.gatherBackups(plugin.getDataFolder().toPath(), plugin.getLogger());
        for (String name : FILES) {
            try {
                ConfigUpgrade.run(plugin, name);
            }
            catch (Exception e) {
                plugin.getLogger().warning("Couldn't bring " + name + " up to date: " + String.valueOf(e) + ". The file was left exactly as it was.");
            }
        }
    }

    private static void run(Main plugin, String name) throws IOException {
        String bundledText = ConfigUpgrade.readResource(plugin, name);
        if (bundledText == null) {
            return;
        }
        File file = new File(plugin.getDataFolder(), name.replace('/', File.separatorChar));
        Path baseline = plugin.getDataFolder().toPath().resolve(BASELINE_FOLDER).resolve(name);
        if (!file.exists()) {
            plugin.saveResource(name, false);
            ConfigUpgrade.remember(baseline, bundledText, plugin.getLogger());
            return;
        }
        String currentText = Files.readString(file.toPath(), StandardCharsets.UTF_8);
        Outcome outcome = ConfigUpgrade.merge(bundledText, currentText, ConfigUpgrade.readBaseline(baseline));
        if (outcome.text.equals(currentText)) {
            ConfigUpgrade.remember(baseline, bundledText, plugin.getLogger());
            return;
        }
        if (!outcome.trustworthy) {
            plugin.getLogger().warning("The rewritten " + name + " did not read back as the settings it was built from, so it was thrown away and your file left alone. Please report this.");
            return;
        }
        ConfigUpgrade.backUp(plugin.getDataFolder().toPath(), name, plugin.getLogger());
        Files.writeString(file.toPath(), (CharSequence)outcome.text, StandardCharsets.UTF_8, new OpenOption[0]);
        ConfigUpgrade.remember(baseline, bundledText, plugin.getLogger());
        ConfigUpgrade.report(plugin.getLogger(), name, outcome);
    }

    public static Outcome merge(String bundledText, String currentText) {
        return ConfigUpgrade.merge(bundledText, currentText, null);
    }

    public static Outcome merge(String bundledText, String currentText, String baselineText) {
        YamlConfiguration user = ConfigUpgrade.load(currentText);
        YamlConfiguration bundled = ConfigUpgrade.load(bundledText);
        YamlConfiguration baseline = ConfigUpgrade.loadOrNull(baselineText);
        Outcome outcome = new Outcome();
        ArrayList<String> lines = new ArrayList<String>(Arrays.asList(bundledText.split("\\r?\\n", -1)));
        ArrayList<String> merged = new ArrayList<String>();
        ConfigUpgrade.mergeSection(lines, new int[]{0}, 0, (ConfigurationSection)user, (ConfigurationSection)bundled, (ConfigurationSection)baseline, merged, outcome, "");
        String eol = bundledText.contains("\r\n") ? "\r\n" : "\n";
        outcome.text = String.join((CharSequence)eol, ConfigUpgrade.trimTrailingBlanks(merged)) + eol;
        outcome.trustworthy = ConfigUpgrade.survivesRoundTrip(outcome.text, (ConfigurationSection)user, (ConfigurationSection)bundled, (ConfigurationSection)baseline);
        return outcome;
    }

    private static void mergeSection(List<String> lines, int[] cursor, int indent, ConfigurationSection user, ConfigurationSection bundled, ConfigurationSection baseline, List<String> out, Outcome outcome, String prefix) {
        ArrayList<String> seen = new ArrayList<String>();
        while (cursor[0] < lines.size()) {
            boolean differs;
            Object theirs;
            boolean isSection;
            String line = lines.get(cursor[0]);
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                out.add(line);
                cursor[0] = cursor[0] + 1;
                continue;
            }
            int lineIndent = ConfigUpgrade.indentOf(line);
            if (lineIndent < indent) break;
            Matcher m = KEY.matcher(line);
            if (!m.matches()) {
                out.add(line);
                cursor[0] = cursor[0] + 1;
                continue;
            }
            String key = m.group(2).trim();
            String inline = m.group(3) == null ? "" : m.group(3).trim();
            String path = prefix.isEmpty() ? key : prefix + "." + key;
            seen.add(key);
            int nextIndent = -1;
            boolean nextIsItem = false;
            for (int i = cursor[0] + 1; i < lines.size(); ++i) {
                String ahead = lines.get(i).trim();
                if (ahead.isEmpty() || ahead.startsWith("#")) continue;
                nextIndent = ConfigUpgrade.indentOf(lines.get(i));
                nextIsItem = ahead.startsWith("- ") || ahead.equals("-");
                break;
            }
            boolean bl = isSection = inline.isEmpty() && nextIndent > lineIndent && !nextIsItem;
            if (isSection) {
                out.add(line);
                cursor[0] = cursor[0] + 1;
                ConfigUpgrade.mergeSection(lines, cursor, nextIndent, ConfigUpgrade.child(user, key), ConfigUpgrade.child(bundled, key), ConfigUpgrade.child(baseline, key), out, outcome, path);
                continue;
            }
            boolean held = user != null && user.getKeys(false).contains(key);
            Object mine = held ? ConfigUpgrade.plain(user.get(key)) : null;
            Object object = theirs = bundled == null ? null : ConfigUpgrade.plain(bundled.get(key));
            if (!held) {
                outcome.added.add(path);
            }
            List<String> shipped = ConfigUpgrade.valueLines(lines, cursor[0], lineIndent);
            boolean bl2 = differs = held && !Objects.equals(mine, theirs);
            if (differs && !ConfigUpgrade.untouched(user, baseline, key)) {
                out.addAll(ConfigUpgrade.render(key, mine, m.group(1)));
                ++outcome.kept;
            } else {
                if (differs) {
                    outcome.updated.add(path);
                }
                out.add(line);
                out.addAll(shipped);
            }
            cursor[0] = cursor[0] + (1 + shipped.size());
        }
        if (user != null) {
            for (String key : user.getKeys(false)) {
                if (seen.contains(key)) continue;
                outcome.dropped.add((String)(prefix.isEmpty() ? key : prefix + "." + key));
            }
        }
    }

    private static List<String> valueLines(List<String> lines, int keyLine, int keyIndent) {
        String raw;
        String trimmed;
        ArrayList<String> owned = new ArrayList<String>();
        for (int i = keyLine + 1; i < lines.size() && !(trimmed = (raw = lines.get(i)).trim()).isEmpty() && !trimmed.startsWith("#"); ++i) {
            boolean item;
            int ind = ConfigUpgrade.indentOf(raw);
            boolean bl = item = trimmed.startsWith("- ") || trimmed.equals("-");
            if (item && ind >= keyIndent) {
                owned.add(raw);
                continue;
            }
            if (ind <= keyIndent) break;
            owned.add(raw);
        }
        return owned;
    }

    private static List<String> render(String key, Object value, String indent) {
        YamlConfiguration tmp = new YamlConfiguration();
        tmp.options().pathSeparator('\u0000');
        tmp.set(key, value);
        ArrayList<String> out = new ArrayList<String>();
        for (String line : tmp.saveToString().split("\\r?\\n", -1)) {
            if (line.isEmpty()) continue;
            Object nested = line.trim().startsWith("- ") ? "  " + line : line;
            out.add(indent + (String)nested);
        }
        return out;
    }

    private static boolean survivesRoundTrip(String mergedText, ConfigurationSection user, ConfigurationSection bundled, ConfigurationSection baseline) {
        YamlConfiguration result;
        try {
            result = ConfigUpgrade.load(mergedText);
        }
        catch (Exception e) {
            return false;
        }
        return ConfigUpgrade.matches((ConfigurationSection)result, user, bundled, baseline);
    }

    private static boolean matches(ConfigurationSection result, ConfigurationSection user, ConfigurationSection bundled, ConfigurationSection baseline) {
        if (bundled == null) {
            return true;
        }
        for (String key : bundled.getKeys(false)) {
            Object got;
            boolean own;
            Object want;
            ConfigurationSection section;
            boolean held;
            Object shipped = bundled.get(key);
            boolean bl = held = user != null && user.getKeys(false).contains(key);
            if (!(shipped instanceof ConfigurationSection && !(section = (ConfigurationSection)shipped).getKeys(false).isEmpty() ? !ConfigUpgrade.matches(ConfigUpgrade.child(result, key), ConfigUpgrade.child(user, key), section, ConfigUpgrade.child(baseline, key)) : !Objects.equals(want = ConfigUpgrade.plain((own = held && !ConfigUpgrade.untouched(user, baseline, key)) ? user.get(key) : shipped), got = result == null ? null : ConfigUpgrade.plain(result.get(key))))) continue;
            return false;
        }
        return true;
    }

    private static boolean untouched(ConfigurationSection user, ConfigurationSection baseline, String key) {
        return baseline != null && baseline.getKeys(false).contains(key) && Objects.equals(ConfigUpgrade.plain(user.get(key)), ConfigUpgrade.plain(baseline.get(key)));
    }

    private static void report(Logger log, String name, Outcome outcome) {
        StringBuilder note = new StringBuilder(name + " brought up to date");
        if (!outcome.added.isEmpty()) {
            note.append("; added ").append(outcome.added.size()).append(" new setting(s): ").append(String.join((CharSequence)", ", outcome.added));
        }
        if (!outcome.dropped.isEmpty()) {
            note.append("; dropped ").append(outcome.dropped.size()).append(" this version no longer reads: ").append(String.join((CharSequence)", ", outcome.dropped));
        }
        if (!outcome.updated.isEmpty()) {
            note.append("; updated ").append(outcome.updated.size()).append(" left at the old default: ").append(String.join((CharSequence)", ", outcome.updated));
        }
        if (outcome.kept > 0) {
            note.append("; kept ").append(outcome.kept).append(" of your own value(s)");
        }
        note.append(". Previous file: ").append(ConfigUpgrade.backupName(name));
        log.info(note.toString());
    }

    static void backUp(Path folder, String name, Logger log) {
        try {
            Path backup = folder.resolve(ConfigUpgrade.backupName(name));
            Files.createDirectories(backup.getParent(), new FileAttribute[0]);
            Files.copy(folder.resolve(name), backup, StandardCopyOption.REPLACE_EXISTING);
        }
        catch (IOException e) {
            log.warning("Couldn't keep a copy of " + name + " before rewriting it: " + e.getMessage());
        }
    }

    private static String backupName(String name) {
        return "old/" + name + ".old";
    }

    static void gatherBackups(Path folder, Logger log) {
        for (String name : FILES) {
            Path stray = folder.resolve(name + ".old");
            Path backup = folder.resolve(ConfigUpgrade.backupName(name));
            try {
                if (!Files.isRegularFile(stray, new LinkOption[0]) || Files.exists(backup, new LinkOption[0]) && Files.getLastModifiedTime(stray, new LinkOption[0]).compareTo(Files.getLastModifiedTime(backup, new LinkOption[0])) <= 0) continue;
                Files.createDirectories(backup.getParent(), new FileAttribute[0]);
                Files.move(stray, backup, StandardCopyOption.REPLACE_EXISTING);
            }
            catch (IOException e) {
                log.warning("Couldn't move " + name + ".old into old: " + e.getMessage());
            }
        }
    }

    private static String readBaseline(Path baseline) {
        try {
            return Files.isRegularFile(baseline, new LinkOption[0]) ? Files.readString(baseline, StandardCharsets.UTF_8) : null;
        }
        catch (IOException e) {
            return null;
        }
    }

    private static void remember(Path baseline, String bundledText, Logger log) {
        try {
            if (bundledText.equals(ConfigUpgrade.readBaseline(baseline))) {
                return;
            }
            Files.createDirectories(baseline.getParent(), new FileAttribute[0]);
            Files.writeString(baseline, (CharSequence)bundledText, StandardCharsets.UTF_8, new OpenOption[0]);
        }
        catch (IOException e) {
            log.warning("Couldn't record the shipped copy of " + String.valueOf(baseline.getFileName()) + ", so defaults changed by the next version won't reach it: " + e.getMessage());
        }
    }

    static YamlConfiguration load(String text) {
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.options().pathSeparator('\u0000');
        try {
            cfg.loadFromString(text);
        }
        catch (Exception e) {
            throw new IllegalArgumentException("not readable as YAML: " + e.getMessage(), e);
        }
        return cfg;
    }

    private static YamlConfiguration loadOrNull(String text) {
        if (text == null) {
            return null;
        }
        try {
            return ConfigUpgrade.load(text);
        }
        catch (IllegalArgumentException e) {
            return null;
        }
    }

    static String readResource(Main plugin, String name) throws IOException {
        try (InputStream in = plugin.getResource(name);){
            if (in == null) {
                String string = null;
                return string;
            }
            String string = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return string;
        }
    }

    private static ConfigurationSection child(ConfigurationSection parent, String key) {
        ConfigurationSection section;
        if (parent == null) {
            return null;
        }
        Object value = parent.get(key);
        return value instanceof ConfigurationSection ? (section = (ConfigurationSection)value) : null;
    }

    static Object plain(Object value) {
        if (value instanceof ConfigurationSection) {
            ConfigurationSection section = (ConfigurationSection)value;
            LinkedHashMap<String, Object> map = new LinkedHashMap<String, Object>();
            for (String key : section.getKeys(false)) {
                map.put(key, ConfigUpgrade.plain(section.get(key)));
            }
            return map;
        }
        if (value instanceof Map) {
            Map map = (Map)value;
            LinkedHashMap<String, Object> copy = new LinkedHashMap<String, Object>();
            for (Map.Entry e : map.entrySet()) {
                copy.put(String.valueOf(e.getKey()), ConfigUpgrade.plain(e.getValue()));
            }
            return copy;
        }
        if (value instanceof List) {
            List list = (List)value;
            ArrayList<Object> copy = new ArrayList<Object>(list.size());
            for (Object item : list) {
                copy.add(ConfigUpgrade.plain(item));
            }
            return copy;
        }
        return value;
    }

    private static List<String> trimTrailingBlanks(List<String> lines) {
        int end;
        for (end = lines.size(); end > 0 && lines.get(end - 1).trim().isEmpty(); --end) {
        }
        return lines.subList(0, end);
    }

    private static int indentOf(String line) {
        int i;
        for (i = 0; i < line.length() && line.charAt(i) == ' '; ++i) {
        }
        return i;
    }

    public static final class Outcome {
        public final List<String> added = new ArrayList<String>();
        public final List<String> dropped = new ArrayList<String>();
        public final List<String> updated = new ArrayList<String>();
        public int kept;
        public String text = "";
        public boolean trustworthy;
    }
}

