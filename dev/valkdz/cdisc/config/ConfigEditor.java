/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.configuration.ConfigurationSection
 *  org.bukkit.configuration.file.YamlConfiguration
 */
package dev.valkdz.cdisc.config;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.config.ConfigUpgrade;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

public final class ConfigEditor {
    public static final List<String> FILES = List.of("config.yml", "sources.yml", "permissions.yml", "tokens.yml");
    public static final int MAX_LENGTH = 1024;
    private static final Object LOCK = new Object();

    public static String labelOf(String path) {
        return path.replace('\u0000', '.');
    }

    private ConfigEditor() {
    }

    public static List<Field> fields(Main plugin, String name) throws IOException {
        ConfigEditor.requireEditable(name);
        String bundled = ConfigUpgrade.readResource(plugin, name);
        if (bundled == null) {
            throw new IOException(name + " is not in the jar");
        }
        return ConfigEditor.fields(name, bundled, Files.readString(ConfigEditor.fileOf(plugin, name).toPath(), StandardCharsets.UTF_8));
    }

    static List<Field> fields(String name, String bundledText, String currentText) {
        YamlConfiguration bundled = ConfigUpgrade.load(bundledText);
        YamlConfiguration user = ConfigUpgrade.load(currentText);
        ArrayList<Field> out = new ArrayList<Field>();
        for (String path : bundled.getKeys(true)) {
            Object value;
            Kind kind;
            Object shipped = bundled.get(path);
            if (shipped instanceof ConfigurationSection || (kind = ConfigEditor.kindOf(name, path, shipped)) == null) continue;
            Object object = value = user.contains(path) ? ConfigUpgrade.plain(user.get(path)) : shipped;
            if (kind == Kind.BOOL && !(value instanceof Boolean)) {
                value = shipped;
            }
            out.add(new Field(path, kind, value));
        }
        return out;
    }

    private static Kind kindOf(String name, String path, Object shipped) {
        if (name.equals("permissions.yml") && path.startsWith("actions\u0000")) {
            return Kind.RULE;
        }
        if (shipped instanceof Boolean) {
            return Kind.BOOL;
        }
        if (shipped instanceof Integer || shipped instanceof Long) {
            return Kind.INTEGER;
        }
        if (shipped instanceof Double || shipped instanceof Float) {
            return Kind.DECIMAL;
        }
        if (shipped instanceof List) {
            List list = (List)shipped;
            for (Object item : list) {
                if (!(item instanceof Map) && !(item instanceof List)) continue;
                return null;
            }
            return Kind.LIST;
        }
        if (shipped instanceof String) {
            boolean secret = name.equals("tokens.yml") && !path.toLowerCase(Locale.ROOT).endsWith("url");
            return secret ? Kind.SECRET : Kind.TEXT;
        }
        return null;
    }

    static String display(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof List) {
            List list = (List)value;
            ArrayList<String> parts = new ArrayList<String>();
            for (Object item : list) {
                parts.add(String.valueOf(item));
            }
            return String.join((CharSequence)", ", parts);
        }
        return String.valueOf(value);
    }

    public static Object parse(Kind kind, String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("text");
        }
        if (raw.length() > 1024) {
            throw new IllegalArgumentException("text");
        }
        for (int i = 0; i < raw.length(); ++i) {
            char c = raw.charAt(i);
            if (c >= ' ' && c != '\u007f') continue;
            throw new IllegalArgumentException("text");
        }
        String trimmed = raw.trim();
        switch (kind.ordinal()) {
            case 1: {
                try {
                    long number = Long.parseLong(trimmed);
                    return number == (long)((int)number) ? (Number)((int)number) : (Number)number;
                }
                catch (NumberFormatException e) {
                    throw new IllegalArgumentException("integer");
                }
            }
            case 2: {
                try {
                    double number = Double.parseDouble(trimmed);
                    if (Double.isNaN(number) || Double.isInfinite(number)) {
                        throw new NumberFormatException();
                    }
                    return number;
                }
                catch (NumberFormatException e) {
                    throw new IllegalArgumentException("decimal");
                }
            }
            case 4: {
                return ConfigEditor.split(trimmed);
            }
            case 5: {
                if (trimmed.equalsIgnoreCase("true")) {
                    return true;
                }
                if (trimmed.equalsIgnoreCase("false")) {
                    return false;
                }
                String bare = trimmed.startsWith("[") && trimmed.endsWith("]") ? trimmed.substring(1, trimmed.length() - 1) : trimmed;
                List<String> rules = ConfigEditor.split(bare);
                if (rules.isEmpty()) {
                    throw new IllegalArgumentException("text");
                }
                return rules.size() == 1 && !trimmed.startsWith("[") ? rules.get(0) : rules;
            }
            case 0: {
                throw new IllegalArgumentException("text");
            }
        }
        return raw;
    }

    private static List<String> split(String text) {
        ArrayList<String> out = new ArrayList<String>();
        for (String part : text.split(",")) {
            String clean = part.trim();
            if (clean.isEmpty()) continue;
            out.add(clean);
        }
        return out;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public static void write(Main plugin, String name, Map<String, Object> changes) throws IOException {
        ConfigEditor.requireEditable(name);
        String bundled = ConfigUpgrade.readResource(plugin, name);
        if (bundled == null) {
            throw new IOException(name + " is not in the jar");
        }
        Object object = LOCK;
        synchronized (object) {
            File file = ConfigEditor.fileOf(plugin, name);
            String current = Files.readString(file.toPath(), StandardCharsets.UTF_8);
            String updated = ConfigEditor.apply(name, bundled, current, changes);
            if (updated.equals(current)) {
                return;
            }
            ConfigUpgrade.backUp(plugin.getDataFolder().toPath(), name, plugin.getLogger());
            Path temp = file.toPath().resolveSibling(file.getName() + ".tmp");
            Files.writeString(temp, (CharSequence)updated, StandardCharsets.UTF_8, new OpenOption[0]);
            try {
                Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }
            catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    static String apply(String name, String bundledText, String currentText, Map<String, Object> changes) throws IOException {
        List<Field> known = ConfigEditor.fields(name, bundledText, currentText);
        YamlConfiguration user = ConfigUpgrade.load(currentText);
        for (Map.Entry<String, Object> change : changes.entrySet()) {
            boolean shipped = known.stream().anyMatch(f -> f.path().equals(change.getKey()));
            if (!shipped) {
                throw new IOException("unknown setting " + change.getKey());
            }
            user.set(change.getKey(), change.getValue());
        }
        ConfigUpgrade.Outcome outcome = ConfigUpgrade.merge(bundledText, user.saveToString());
        if (!outcome.trustworthy) {
            throw new IOException("the result did not read back as written");
        }
        YamlConfiguration result = ConfigUpgrade.load(outcome.text);
        for (Map.Entry<String, Object> change : changes.entrySet()) {
            Object got = ConfigUpgrade.plain(result.get(change.getKey()));
            if (Objects.equals(ConfigUpgrade.plain(change.getValue()), got)) continue;
            throw new IOException(change.getKey().replace('\u0000', '.') + " did not read back as written");
        }
        return outcome.text;
    }

    private static void requireEditable(String name) {
        if (!FILES.contains(name)) {
            throw new IllegalArgumentException("not editable: " + name);
        }
    }

    private static File fileOf(Main plugin, String name) {
        File file = new File(plugin.getDataFolder(), name);
        if (!file.exists()) {
            plugin.saveResource(name, false);
        }
        return file;
    }

    public static enum Kind {
        BOOL,
        INTEGER,
        DECIMAL,
        TEXT,
        LIST,
        RULE,
        SECRET;

    }

    public record Field(String path, Kind kind, Object value) {
        public String label() {
            return ConfigEditor.labelOf(this.path);
        }

        public String display() {
            return ConfigEditor.display(this.value);
        }
    }
}

