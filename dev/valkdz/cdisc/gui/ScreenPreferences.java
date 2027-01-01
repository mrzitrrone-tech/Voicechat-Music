/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.gui;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.util.Json;
import dev.valkdz.cdisc.util.Tasks;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.Key;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.bukkit.plugin.Plugin;

public final class ScreenPreferences {
    public static final String FILE_NAME = "screens.dat";
    private static final byte[] MAGIC = new byte[]{67, 68, 83, 67, 1};
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final String KEY_SOURCE = "dev.valkdz.cdisc/screen-preferences/v1";
    private final Main plugin;
    private final File file;
    private final SecureRandom random = new SecureRandom();
    private final Map<UUID, Screen> lastScreens = new ConcurrentHashMap<UUID, Screen>();
    private final Object saveLock = new Object();

    public ScreenPreferences(Main plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), FILE_NAME);
        this.load();
    }

    public Screen last(UUID player) {
        return this.lastScreens.get(player);
    }

    public void setLast(UUID player, Screen screen) {
        if (this.lastScreens.put(player, screen) != screen) {
            this.saveLater();
        }
    }

    public void load() {
        this.lastScreens.clear();
        if (!this.file.isFile()) {
            return;
        }
        try {
            byte[] json = this.decrypt(Files.readAllBytes(this.file.toPath()));
            if (json == null) {
                this.plugin.getLogger().warning("screens.dat could not be read; screen choices start over and the file is rewritten on the next one.");
                return;
            }
            Json root = Json.parse(new String(json, StandardCharsets.UTF_8));
            Json last = root.path("last");
            if (last.isObject()) {
                Iterator<Map.Entry<String, Json>> it = last.fields();
                while (it.hasNext()) {
                    Map.Entry<String, Json> entry = it.next();
                    try {
                        this.lastScreens.put(UUID.fromString(entry.getKey()), Screen.valueOf(entry.getValue().asText()));
                    }
                    catch (IllegalArgumentException illegalArgumentException) {}
                }
            }
        }
        catch (IOException e) {
            this.plugin.getLogger().warning("Couldn't read screens.dat: " + e.getMessage());
        }
    }

    private void saveLater() {
        if (!this.plugin.isEnabled()) {
            this.saveNow();
            return;
        }
        Tasks.async((Plugin)this.plugin, this::saveNow);
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public void saveNow() {
        Object object = this.saveLock;
        synchronized (object) {
            Json root = Json.object();
            Json last = root.putObject("last");
            for (Map.Entry<UUID, Screen> entry : this.lastScreens.entrySet()) {
                last.put(entry.getKey().toString(), entry.getValue().name());
            }
            try {
                File folder = this.file.getParentFile();
                if (folder != null && !folder.isDirectory() && !folder.mkdirs()) {
                    this.plugin.getLogger().warning("Couldn't create " + String.valueOf(folder) + " for screens.dat");
                    return;
                }
                byte[] sealed = this.encrypt(root.toString().getBytes(StandardCharsets.UTF_8));
                Path target = this.file.toPath();
                Path temp = target.resolveSibling("screens.dat.tmp");
                Files.write(temp, sealed, new OpenOption[0]);
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            catch (IOException e) {
                this.plugin.getLogger().warning("Couldn't write screens.dat: " + e.getMessage());
            }
        }
    }

    private SecretKeySpec key() throws IOException {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(KEY_SOURCE.getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(digest, "AES");
        }
        catch (Exception e) {
            throw new IOException("no AES here", e);
        }
    }

    private byte[] encrypt(byte[] plain) throws IOException {
        try {
            byte[] iv = new byte[12];
            this.random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(1, (Key)this.key(), new GCMParameterSpec(128, iv));
            byte[] body = cipher.doFinal(plain);
            byte[] out = new byte[MAGIC.length + iv.length + body.length];
            System.arraycopy(MAGIC, 0, out, 0, MAGIC.length);
            System.arraycopy(iv, 0, out, MAGIC.length, iv.length);
            System.arraycopy(body, 0, out, MAGIC.length + iv.length, body.length);
            return out;
        }
        catch (IOException e) {
            throw e;
        }
        catch (Exception e) {
            throw new IOException("could not seal the file", e);
        }
    }

    private byte[] decrypt(byte[] raw) {
        if (raw.length < MAGIC.length + 12) {
            return null;
        }
        for (int i = 0; i < MAGIC.length; ++i) {
            if (raw[i] == MAGIC[i]) continue;
            return null;
        }
        try {
            byte[] iv = new byte[12];
            System.arraycopy(raw, MAGIC.length, iv, 0, 12);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(2, (Key)this.key(), new GCMParameterSpec(128, iv));
            int at = MAGIC.length + 12;
            return cipher.doFinal(raw, at, raw.length - at);
        }
        catch (Exception e) {
            return null;
        }
    }

    public static enum Screen {
        PLAYER,
        QUEUE,
        ADVANCED;

    }
}

