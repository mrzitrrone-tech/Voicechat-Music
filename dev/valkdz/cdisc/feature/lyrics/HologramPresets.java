/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.feature.lyrics;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.lyrics.HologramStyle;
import dev.valkdz.cdisc.util.Json;
import dev.valkdz.cdisc.util.Tasks;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.plugin.Plugin;

public final class HologramPresets {
    public static final String FILE_NAME = "holograms.json";
    private final Main plugin;
    private final File file;
    private final Map<UUID, HologramStyle> presets = new ConcurrentHashMap<UUID, HologramStyle>();
    private final Map<String, HologramStyle> server = new ConcurrentHashMap<String, HologramStyle>();
    private final Map<UUID, Assignment> assigned = new ConcurrentHashMap<UUID, Assignment>();
    private volatile Assignment fallback;
    private final Object saveLock = new Object();

    public HologramPresets(Main plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), FILE_NAME);
        this.load();
    }

    public void load() {
        this.presets.clear();
        this.server.clear();
        this.assigned.clear();
        this.fallback = null;
        if (!this.file.isFile()) {
            return;
        }
        try {
            String preset;
            Json root = Json.parse(Files.readString(this.file.toPath(), StandardCharsets.UTF_8));
            HologramStyle base = HologramStyle.fromConfig(this.plugin.cdiscConfig());
            Iterator<Map.Entry<String, Json>> fields = root.path("presets").fields();
            while (fields.hasNext()) {
                Map.Entry<String, Json> entry = fields.next();
                try {
                    this.presets.put(UUID.fromString(entry.getKey()), HologramStyle.fromJson(entry.getValue(), base));
                }
                catch (IllegalArgumentException illegalArgumentException) {}
            }
            Iterator<Map.Entry<String, Json>> named = root.path("server").fields();
            while (named.hasNext()) {
                Map.Entry<String, Json> entry = named.next();
                if (!HologramPresets.validName(entry.getKey())) continue;
                this.server.put(entry.getKey(), HologramStyle.fromJson(entry.getValue(), base));
            }
            Iterator<Map.Entry<String, Json>> given = root.path("assigned").fields();
            while (given.hasNext()) {
                Map.Entry<String, Json> entry = given.next();
                preset = entry.getValue().path("preset").asText("");
                if (!this.server.containsKey(preset)) continue;
                try {
                    this.assigned.put(UUID.fromString(entry.getKey()), new Assignment(preset, entry.getValue().path("forced").asBoolean(false)));
                }
                catch (IllegalArgumentException illegalArgumentException) {}
            }
            Json everyone = root.path("default");
            preset = everyone.path("preset").asText("");
            if (this.server.containsKey(preset)) {
                this.fallback = new Assignment(preset, everyone.path("forced").asBoolean(false));
            }
        }
        catch (IOException e) {
            this.plugin.getLogger().warning("Couldn't read holograms.json: " + e.getMessage() + ". Presets are starting empty; the file is left as it is.");
        }
    }

    public HologramStyle get(UUID player) {
        return this.presets.get(player);
    }

    public boolean has(UUID player) {
        return this.presets.containsKey(player);
    }

    public HologramStyle getOrDefault(UUID player) {
        return this.orDefault(player, HologramStyle.fromConfig(this.plugin.cdiscConfig()));
    }

    public HologramStyle orDefault(UUID player, HologramStyle defaults) {
        HologramStyle given = this.styleOf(this.assigned.get(player));
        if (given != null) {
            return given;
        }
        Assignment everyone = this.fallback;
        HologramStyle common = this.styleOf(everyone);
        if (common != null && everyone.forced()) {
            return common;
        }
        HologramStyle own = this.presets.get(player);
        if (own != null) {
            return own;
        }
        return common != null ? common : defaults;
    }

    private HologramStyle styleOf(Assignment assignment) {
        return assignment == null ? null : this.server.get(assignment.preset());
    }

    public boolean coversOwn(UUID player) {
        Assignment given = this.assigned.get(player);
        return given != null && !given.forced() && this.server.containsKey(given.preset());
    }

    public boolean isForced(UUID player) {
        Assignment given = this.assignmentOf(player);
        return given != null && given.forced() && this.server.containsKey(given.preset());
    }

    public Assignment assignmentOf(UUID player) {
        Assignment given = this.assigned.get(player);
        return given != null ? given : this.fallback;
    }

    public boolean follows(UUID player, String name) {
        Assignment given = this.assignmentOf(player);
        return given != null && given.preset().equals(name);
    }

    public Assignment fallback() {
        return this.fallback;
    }

    public void setFallback(Assignment everyone) {
        this.fallback = everyone;
        this.saveLater();
    }

    public static String normalise(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    public static boolean validName(String name) {
        return name.matches("[a-z0-9_-]{1,32}") && !name.equals("none");
    }

    public HologramStyle server(String name) {
        return this.server.get(name);
    }

    public List<String> serverNames() {
        return this.server.keySet().stream().sorted().toList();
    }

    public void setServer(String name, HologramStyle style) {
        this.server.put(name, style);
        this.saveLater();
    }

    public List<UUID> removeServer(String name) {
        if (this.server.remove(name) == null) {
            return List.of();
        }
        ArrayList<UUID> freed = new ArrayList<UUID>();
        this.assigned.forEach((id, given) -> {
            if (given.preset().equals(name)) {
                freed.add((UUID)id);
            }
        });
        freed.forEach(this.assigned::remove);
        Assignment everyone = this.fallback;
        if (everyone != null && everyone.preset().equals(name)) {
            this.fallback = null;
        }
        this.saveLater();
        return freed;
    }

    public void assign(UUID player, String name, boolean forced) {
        this.assigned.put(player, new Assignment(name, forced));
        this.saveLater();
    }

    public boolean unassign(UUID player) {
        if (this.assigned.remove(player) == null) {
            return false;
        }
        this.saveLater();
        return true;
    }

    public void set(UUID player, HologramStyle style) {
        this.presets.put(player, style);
        this.saveLater();
    }

    public void clear(UUID player) {
        if (this.presets.remove(player) != null) {
            this.saveLater();
        }
    }

    public int size() {
        return this.presets.size();
    }

    public int serverSize() {
        return this.server.size();
    }

    public boolean copy(UUID from, UUID to) {
        HologramStyle theirs = this.presets.get(from);
        if (theirs == null) {
            return false;
        }
        this.set(to, theirs);
        return true;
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
            Json all = root.putObject("presets");
            for (Map.Entry<UUID, HologramStyle> entry : this.presets.entrySet()) {
                all.set(entry.getKey().toString(), entry.getValue().toJson());
            }
            Json named = root.putObject("server");
            for (Map.Entry<String, HologramStyle> entry : this.server.entrySet()) {
                named.set(entry.getKey(), entry.getValue().toJson());
            }
            Json json = root.putObject("assigned");
            for (Map.Entry<UUID, Assignment> entry : this.assigned.entrySet()) {
                Json one = json.putObject(entry.getKey().toString());
                one.put("preset", entry.getValue().preset());
                one.put("forced", entry.getValue().forced());
            }
            Assignment assignment = this.fallback;
            if (assignment != null) {
                Json json2 = root.putObject("default");
                json2.put("preset", assignment.preset());
                json2.put("forced", assignment.forced());
            }
            try {
                File file = this.file.getParentFile();
                if (file != null && !file.isDirectory() && !file.mkdirs()) {
                    this.plugin.getLogger().warning("Couldn't create " + String.valueOf(file) + " for holograms.json");
                    return;
                }
                Path target = this.file.toPath();
                Path temp = target.resolveSibling("holograms.json.tmp");
                Files.write(temp, root.toPrettyString().getBytes(StandardCharsets.UTF_8), new OpenOption[0]);
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            catch (IOException iOException) {
                this.plugin.getLogger().warning("Couldn't write holograms.json: " + iOException.getMessage());
            }
        }
    }

    public record Assignment(String preset, boolean forced) {
    }
}

