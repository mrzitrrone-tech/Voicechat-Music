/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.configuration.file.YamlConfiguration
 */
package dev.valkdz.cdisc.config;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.util.Json;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Iterator;
import java.util.Map;
import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;

final class TokensJsonMigration {
    static final String LEGACY_FILE_NAME = "tokens.json";
    private static final String BACKUP_NAME = "tokens-before-yml.json.bak";
    private static final String PSEUDO_KEY_PREFIX = "_";

    private TokensJsonMigration() {
    }

    static void run(Main plugin) {
        Map root;
        File json = new File(plugin.getDataFolder(), LEGACY_FILE_NAME);
        File yml = new File(plugin.getDataFolder(), "tokens.yml");
        if (!json.exists() || yml.exists()) {
            return;
        }
        Logger log = plugin.getLogger();
        log.info("Converting tokens.json to tokens.yml.");
        try {
            Map object;
            Object read = Json.parse(Files.readString(json.toPath(), StandardCharsets.UTF_8)).toJava();
            if (!(read instanceof Map)) {
                throw new IOException("the file is not a JSON object");
            }
            root = object = (Map)read;
        }
        catch (Exception e) {
            log.severe("Couldn't read tokens.json: " + e.getMessage() + " \u2014 check it for a missing comma or quote. Nothing has been changed; CDisc will try again next start, and runs with no credentials until then.");
            return;
        }
        plugin.saveResource("tokens.yml", false);
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration((File)yml);
        int carried = TokensJsonMigration.copyInto(root, cfg);
        try {
            cfg.save(yml);
        }
        catch (Exception e) {
            log.severe("Couldn't write tokens.yml: " + e.getMessage() + " \u2014 tokens.json is untouched, so nothing is lost.");
            return;
        }
        if (!TokensJsonMigration.backUp(json, new File(plugin.getDataFolder(), BACKUP_NAME), log)) {
            return;
        }
        log.info("Moved " + carried + " credential(s) into tokens.yml. The old file is kept as tokens-before-yml.json.bak \u2014 it still holds those credentials, so delete it once you've checked everything still works.");
    }

    private static int copyInto(Map<String, Object> root, YamlConfiguration cfg) {
        int carried = 0;
        for (Map.Entry<String, Object> entry : root.entrySet()) {
            String section = entry.getKey();
            if (TokensJsonMigration.isPseudoKey(section)) continue;
            Iterator iterator = entry.getValue();
            if (!(iterator instanceof Map)) {
                cfg.set(section, entry.getValue());
                if (!TokensJsonMigration.isSet(entry.getValue())) continue;
                ++carried;
                continue;
            }
            Map values = (Map)((Object)iterator);
            for (Map.Entry value : values.entrySet()) {
                String key = String.valueOf(value.getKey());
                if (TokensJsonMigration.isPseudoKey(key)) continue;
                cfg.set(section + "." + key, value.getValue());
                if (!TokensJsonMigration.isSet(value.getValue())) continue;
                ++carried;
            }
        }
        return carried;
    }

    private static boolean isPseudoKey(String key) {
        return key.startsWith(PSEUDO_KEY_PREFIX);
    }

    private static boolean isSet(Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof Boolean) {
            return false;
        }
        String text = String.valueOf(value).trim();
        return !text.isEmpty() && !text.equalsIgnoreCase("null") && !text.equalsIgnoreCase("false");
    }

    private static boolean backUp(File json, File backup, Logger log) {
        try {
            Files.move(json.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return true;
        }
        catch (Exception e) {
            log.warning("Converted tokens.yml successfully, but couldn't rename tokens.json: " + e.getMessage() + " \u2014 delete it by hand; it is no longer read, and it still holds your credentials.");
            return false;
        }
    }
}

