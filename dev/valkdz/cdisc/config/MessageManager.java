/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.configuration.Configuration
 *  org.bukkit.configuration.file.FileConfiguration
 *  org.bukkit.configuration.file.YamlConfiguration
 *  org.bukkit.entity.Player
 */
package dev.valkdz.cdisc.config;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.util.Colors;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

public class MessageManager {
    private static final String[] BUNDLED = new String[]{"ar_SA", "de_DE", "en_US", "es_ES", "he_IL", "ru_RU", "uk_UA"};
    private static final String FALLBACK = "en_US";
    private static final String NO_AUTHOR = "\u0000";
    private static final String STYLING = "((?:\\s|\u00a7.|\ufdd0w?[0-9a-f]*\ufdd1|\ufdd2)*)";
    private static final Pattern AFTER_NO_AUTHOR = Pattern.compile("\u0000((?:\\s|\u00a7.|\ufdd0w?[0-9a-f]*\ufdd1|\ufdd2)*)[-\u2013\u2014]\\s*(?=(\u00a7)?)");
    private static final Pattern BEFORE_NO_AUTHOR = Pattern.compile("((?:\\s|\u00a7.|\ufdd0w?[0-9a-f]*\ufdd1|\ufdd2)*)[-\u2013\u2014]((?:\\s|\u00a7.|\ufdd0w?[0-9a-f]*\ufdd1|\ufdd2)*)\u0000");
    private static final String AUTO = "auto";
    private static final String NAME_PATTERN = "[A-Za-z0-9_-]{2,32}";
    private final Main plugin;
    private final Map<String, FileConfiguration> locales = new ConcurrentHashMap<String, FileConfiguration>();
    private final Map<String, Map<String, String>> templates = new ConcurrentHashMap<String, Map<String, String>>();
    private final Map<String, String> clientLocales = new ConcurrentHashMap<String, String>();
    private String forced;

    public MessageManager(Main plugin) {
        this.plugin = plugin;
        this.load();
    }

    private void load() {
        for (String locale : BUNDLED) {
            String resourcePath = "languages/" + locale + ".yml";
            File file = new File(this.plugin.getDataFolder(), resourcePath);
            if (!file.exists()) {
                this.plugin.saveResource(resourcePath, false);
            }
            YamlConfiguration config = YamlConfiguration.loadConfiguration((File)file);
            InputStream defaultStream = this.plugin.getResource(resourcePath);
            if (defaultStream != null) {
                InputStreamReader reader = new InputStreamReader(defaultStream, StandardCharsets.UTF_8);
                config.setDefaults((Configuration)YamlConfiguration.loadConfiguration((Reader)reader));
            }
            this.locales.put(locale, (FileConfiguration)config);
        }
        this.forced = this.resolveForced();
    }

    public void reload() {
        this.locales.clear();
        this.templates.clear();
        this.load();
    }

    private String resolveForced() {
        String configured = this.plugin.cdiscConfig().getLanguage();
        if (configured.isEmpty() || configured.equalsIgnoreCase(AUTO)) {
            return null;
        }
        String bundled = MessageManager.matchBundled(configured);
        if (bundled != null) {
            return bundled;
        }
        FileConfiguration own = this.loadOwn(configured);
        if (own != null) {
            this.locales.put(configured, own);
            return configured;
        }
        this.plugin.getLogger().warning("language: '" + configured + "' is none of " + String.join((CharSequence)", ", BUNDLED) + ", and languages/" + configured + ".yml isn't there either. Falling back to each player's own client language.");
        return null;
    }

    private static String matchBundled(String name) {
        String clean = name.toLowerCase(Locale.ROOT).replace('-', '_');
        for (String locale : BUNDLED) {
            if (!clean.equals(locale.toLowerCase(Locale.ROOT))) continue;
            return locale;
        }
        int underscore = clean.indexOf(95);
        String language = underscore < 0 ? clean : clean.substring(0, underscore);
        for (String locale : BUNDLED) {
            if (!locale.regionMatches(true, 0, language, 0, 2) || language.length() != 2) continue;
            return locale;
        }
        return null;
    }

    private FileConfiguration loadOwn(String name) {
        if (!name.matches(NAME_PATTERN)) {
            return null;
        }
        File file = new File(this.plugin.getDataFolder(), "languages/" + name + ".yml");
        if (!file.isFile()) {
            return null;
        }
        YamlConfiguration config = YamlConfiguration.loadConfiguration((File)file);
        InputStream defaultStream = this.plugin.getResource("languages/en_US.yml");
        if (defaultStream != null) {
            InputStreamReader reader = new InputStreamReader(defaultStream, StandardCharsets.UTF_8);
            config.setDefaults((Configuration)YamlConfiguration.loadConfiguration((Reader)reader));
        }
        return config;
    }

    public String localeFor(Player player) {
        if (this.forced != null) {
            return this.forced;
        }
        if (player == null) {
            return FALLBACK;
        }
        return this.clientLocales.computeIfAbsent(player.getLocale(), client -> {
            String matched = MessageManager.matchBundled(client);
            return matched == null ? FALLBACK : matched;
        });
    }

    public boolean isForced() {
        return this.forced != null;
    }

    public String track(Player player, String path, int authorAt, Object ... args) {
        return Colors.finish(this.markedTrack(player, path, authorAt, args));
    }

    public String marked(Player player, String path, Object ... args) {
        return this.fill(player, path, args);
    }

    public String markedTrack(Player player, String path, int authorAt, Object ... args) {
        Object author = args[authorAt];
        if (author != null && !String.valueOf(author).isBlank()) {
            return this.fill(player, path, args);
        }
        Object[] marked = (Object[])args.clone();
        marked[authorAt] = NO_AUTHOR;
        return MessageManager.dropAuthor(this.fill(player, path, marked));
    }

    static String dropAuthor(String text) {
        String cut = AFTER_NO_AUTHOR.matcher(text).replaceFirst(found -> Colors.stylingOf(found.group(1), found.group(2) == null));
        if (cut.equals(text)) {
            cut = BEFORE_NO_AUTHOR.matcher(text).replaceFirst(found -> Colors.stylingOf(found.group(1) + found.group(2), true));
        }
        return cut.replace(NO_AUTHOR, "");
    }

    public String get(Player player, String path, Object ... args) {
        return Colors.finish(this.fill(player, path, args));
    }

    private String fill(Player player, String path, Object ... args) {
        String locale = this.localeFor(player);
        FileConfiguration config = this.locales.get(locale);
        if (config == null) {
            return "\u00a7c[Missing locale: " + locale + "]";
        }
        String message = this.template(locale, config, path);
        if (message == null) {
            return "\u00a7c[Missing: " + locale + "." + path + "]";
        }
        if (args.length == 0) {
            return message;
        }
        Object[] clean = (Object[])args.clone();
        for (int i = 0; i < clean.length; ++i) {
            Object object = clean[i];
            if (!(object instanceof String)) continue;
            String text = (String)object;
            clean[i] = Colors.withoutMarkers(text);
        }
        return String.format(message, clean);
    }

    private String template(String locale, FileConfiguration config, String path) {
        Map known = this.templates.computeIfAbsent(locale, l -> new ConcurrentHashMap());
        String cached = (String)known.get(path);
        if (cached != null) {
            return cached;
        }
        String raw = config.getString(path);
        if (raw == null) {
            return null;
        }
        String message = Normalizer.normalize(Colors.parse(raw), Normalizer.Form.NFC);
        known.put(path, message);
        return message;
    }
}

