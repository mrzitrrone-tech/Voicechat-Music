/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.command.CommandSender
 *  org.bukkit.configuration.Configuration
 *  org.bukkit.configuration.file.FileConfiguration
 *  org.bukkit.configuration.file.YamlConfiguration
 *  org.bukkit.entity.Player
 *  org.bukkit.permissions.Permission
 *  org.bukkit.permissions.PermissionDefault
 */
package dev.valkdz.cdisc.permission;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.permission.Action;
import dev.valkdz.cdisc.permission.PermissionRule;
import dev.valkdz.cdisc.permission.Perms;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;

public final class PermissionsConfig {
    public static final String FILE_NAME = "permissions.yml";
    private static final Map<String, List<Action>> LEGACY_NODES = PermissionsConfig.legacyNodes();
    private final Main plugin;
    private final File file;
    private FileConfiguration cfg;
    private final Map<Action, PermissionRule> rules = new EnumMap<Action, PermissionRule>(Action.class);
    private final Map<UUID, Long> lastCreate = new ConcurrentHashMap<UUID, Long>();

    public PermissionsConfig(Main plugin) {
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
        this.readRules();
        this.register();
    }

    private void readRules() {
        this.rules.clear();
        Action[] actionArray = Action.values();
        int n = actionArray.length;
        for (int i = 0; i < n; ++i) {
            Action action;
            PermissionRule rule = PermissionRule.parse(this.cfg.get("actions." + (action = actionArray[i]).path()));
            this.rules.put(action, rule.isEmpty() ? PermissionRule.parse(action.fallback()) : rule);
        }
    }

    private void register() {
        for (Action action : Action.values()) {
            PermissionDefault fromRule = this.rules.get((Object)action).asDefault();
            this.replace(new Permission(action.node(), fromRule == null ? PermissionDefault.FALSE : fromRule));
        }
        this.replace(new Permission("cdisc.admin", PermissionDefault.OP));
        this.replace(new Permission("cdisc.admin.config", PermissionDefault.OP));
        for (Map.Entry entry : LEGACY_NODES.entrySet()) {
            HashMap<String, Boolean> children = new HashMap<String, Boolean>();
            for (Action action : (List)entry.getValue()) {
                children.put(action.node(), true);
            }
            this.replace(new Permission((String)entry.getKey(), PermissionDefault.FALSE, children));
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.recalculatePermissions();
        }
    }

    private void replace(Permission permission) {
        Permission existing = Bukkit.getPluginManager().getPermission(permission.getName());
        if (existing != null) {
            Bukkit.getPluginManager().removePermission(existing);
        }
        Bukkit.getPluginManager().addPermission(permission);
    }

    public boolean allows(CommandSender sender, Action action) {
        if (action.coveredByAdmin() && Perms.isAdmin(sender)) {
            return true;
        }
        PermissionRule rule = this.rules.get((Object)action);
        if (rule == null) {
            return sender.hasPermission(action.node());
        }
        if (rule.asDefault() != null) {
            return sender.hasPermission(action.node());
        }
        return rule.test(sender) || sender.hasPermission(action.node());
    }

    public boolean require(CommandSender sender, Action action) {
        Player player;
        if (this.allows(sender, action)) {
            return true;
        }
        sender.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(sender instanceof Player ? (player = (Player)sender) : null, "perms.denied", action.node()));
        return false;
    }

    public PermissionRule ruleOf(Action action) {
        return this.rules.get((Object)action);
    }

    static Map<String, List<Action>> legacyNodes() {
        LinkedHashMap<String, List<Action>> legacy = new LinkedHashMap<String, List<Action>>();
        legacy.put("cdisc.create", List.of(Action.DISC_CREATE, Action.DISC_CONVERT, Action.DISC_BROADCAST, Action.DISC_LIBRARY));
        legacy.put("cdisc.create.playlist", List.of(Action.DISC_PLAYLIST));
        legacy.put("cdisc.clear", List.of(Action.DISC_CLEAR));
        legacy.put("cdisc.download", List.of(Action.DISC_DOWNLOAD));
        legacy.put("cdisc.doctor", List.of(Action.ADMIN_DOCTOR));
        legacy.put("cdisc.portable", List.of(Action.PLAYER_PORTABLE));
        legacy.put("cdisc.messages", List.of(Action.PLAYER_MESSAGES));
        legacy.put("cdisc.preset", List.of(Action.LYRICS_PRESET, Action.LYRICS_SHARE));
        legacy.put("cdisc.player", List.of(Action.PLAYER_GUI, Action.PLAYER_PLAY, Action.PLAYER_PAUSE, Action.PLAYER_NEXT, Action.PLAYER_PREVIOUS, Action.PLAYER_SEEK, Action.PLAYER_REPEAT, Action.PLAYER_SHUFFLE, Action.PLAYER_VOLUME, Action.PLAYER_LOCAL_VOLUME, Action.PLAYER_BEACON, Action.PLAYER_CHANNELS, Action.PLAYER_INFO, Action.PLAYER_VERSIONS, Action.QUEUE_OPEN, Action.QUEUE_ADD, Action.QUEUE_REMOVE, Action.QUEUE_PLAY, Action.QUEUE_POLICY, Action.QUEUE_CROSSFADE, Action.LYRICS_TOGGLE, Action.LYRICS_PRESET, Action.LYRICS_SCOREBOARD));
        legacy.put("cdisc.pair", List.of(Action.PAIR_CREATE, Action.PAIR_MANAGE, Action.PAIR_SETTINGS, Action.PAIR_DISSOLVE, Action.PAIR_LIST));
        return Map.copyOf(legacy);
    }

    public int createCooldownSeconds() {
        return Math.max(0, this.cfg.getInt("limits.create-cooldown-seconds", 5));
    }

    public int maxTrackSeconds() {
        return Math.max(0, this.cfg.getInt("limits.max-track-seconds", 0));
    }

    public boolean allowLive() {
        return this.cfg.getBoolean("limits.allow-live", true);
    }

    public String trackRejection(Player player, boolean live, long lengthMs) {
        if (!Perms.isLimited(player)) {
            return null;
        }
        if (live) {
            return this.allowLive() ? null : "perms.live_blocked";
        }
        int max = this.maxTrackSeconds();
        if (max > 0 && lengthMs > 0L && lengthMs / 1000L > (long)max) {
            return "perms.track_too_long";
        }
        return null;
    }

    public long cooldownRemaining(Player player) {
        if (!Perms.isLimited(player)) {
            return 0L;
        }
        int cooldown = this.createCooldownSeconds();
        if (cooldown <= 0) {
            return 0L;
        }
        Long last = this.lastCreate.get(player.getUniqueId());
        if (last == null) {
            return 0L;
        }
        long elapsed = (System.currentTimeMillis() - last) / 1000L;
        return Math.max(0L, (long)cooldown - elapsed);
    }

    public void markCreated(Player player) {
        this.lastCreate.put(player.getUniqueId(), System.currentTimeMillis());
    }

    public boolean isHostAllowed(Player player, String query) {
        if (!Perms.isLimited(player)) {
            return true;
        }
        String host = PermissionsConfig.hostOf(query);
        if (host == null) {
            return true;
        }
        for (String blocked : this.cfg.getStringList("limits.blocked-hosts")) {
            if (!PermissionsConfig.matches(host, blocked)) continue;
            return false;
        }
        List allowed = this.cfg.getStringList("limits.allowed-hosts");
        if (allowed.isEmpty()) {
            return true;
        }
        for (String entry : allowed) {
            if (!PermissionsConfig.matches(host, entry)) continue;
            return true;
        }
        return false;
    }

    public static String hostOf(String query) {
        int end;
        int scheme;
        String link;
        String string = link = query == null ? "" : query.trim();
        if (link.length() > 3 && link.charAt(2) == ':' && Character.isLetter(link.charAt(0)) && Character.isLetter(link.charAt(1))) {
            link = link.substring(3).trim();
        }
        int n = link.regionMatches(true, 0, "http://", 0, 7) ? 7 : (scheme = link.regionMatches(true, 0, "https://", 0, 8) ? 8 : -1);
        if (scheme < 0) {
            return null;
        }
        String host = link.substring(scheme);
        for (end = 0; end < host.length() && "/?#\\".indexOf(host.charAt(end)) < 0; ++end) {
        }
        host = host.substring(0, end);
        if ((host = host.substring(host.lastIndexOf(64) + 1)).startsWith("[")) {
            int close = host.indexOf(93);
            host = close < 0 ? host : host.substring(0, close + 1);
        } else if (host.indexOf(58) >= 0) {
            host = host.substring(0, host.indexOf(58));
        }
        host = host.toLowerCase(Locale.ROOT);
        while (host.endsWith(".")) {
            host = host.substring(0, host.length() - 1);
        }
        return host.startsWith("www.") ? host.substring(4) : host;
    }

    private static boolean matches(String host, String rule) {
        String clean;
        String string = clean = rule == null ? "" : rule.trim().toLowerCase(Locale.ROOT);
        if (clean.isEmpty()) {
            return false;
        }
        if (clean.startsWith("www.")) {
            clean = clean.substring(4);
        }
        while (clean.endsWith(".")) {
            clean = clean.substring(0, clean.length() - 1);
        }
        return !clean.isEmpty() && (host.equals(clean) || host.endsWith("." + clean));
    }
}

