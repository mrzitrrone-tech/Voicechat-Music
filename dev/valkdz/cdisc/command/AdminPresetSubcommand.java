/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.command.CommandSender
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.command;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.lyrics.HologramPresets;
import dev.valkdz.cdisc.feature.lyrics.HologramStyle;
import dev.valkdz.cdisc.util.Tasks;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

public final class AdminPresetSubcommand {
    public static final List<String> SUBS = List.of("add", "set", "unset", "default", "remove");
    private static final List<String> SELECTORS = List.of("@a", "@p", "@r", "@s");
    private final Main plugin;

    public AdminPresetSubcommand(Main plugin) {
        this.plugin = plugin;
    }

    public void handle(CommandSender sender, String[] parts) {
        String sub;
        if (!this.plugin.cdiscConfig().isLyricsEnabled()) {
            sender.sendMessage("\u00a7c" + this.message(sender, "gui.lyrics_look.disabled", new Object[0]));
            return;
        }
        switch (sub = parts.length > 2 ? parts[2].toLowerCase(Locale.ROOT) : "") {
            case "add": {
                this.add(sender, parts);
                break;
            }
            case "set": {
                this.set(sender, parts);
                break;
            }
            case "unset": {
                this.unset(sender, parts);
                break;
            }
            case "default": {
                this.fallback(sender, parts);
                break;
            }
            case "remove": {
                this.remove(sender, parts);
                break;
            }
            default: {
                this.usage(sender);
            }
        }
    }

    private void add(CommandSender sender, String[] parts) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("\u00a7c" + this.message(sender, "cdisc.player_only", "/cdisc admin presets set"));
            return;
        }
        Player player = (Player)sender;
        if (parts.length < 4) {
            this.usage(sender);
            return;
        }
        String name = HologramPresets.normalise(parts[3]);
        if (!HologramPresets.validName(name)) {
            sender.sendMessage("\u00a7c" + this.message(sender, "command.server_preset.bad_name", new Object[0]));
            return;
        }
        HologramPresets presets = this.plugin.getHologramPresets();
        if (presets.server(name) == null) {
            presets.setServer(name, HologramStyle.fromConfig(this.plugin.cdiscConfig()));
            player.sendMessage("\u00a7a" + this.message((CommandSender)player, "command.server_preset.created", name));
        } else {
            player.sendMessage("\u00a7e" + this.message((CommandSender)player, "command.server_preset.editing", name));
        }
        this.plugin.getLyricsGuiManager().openServerPreset(player, name);
    }

    private void set(CommandSender sender, String[] parts) {
        if (parts.length < 5) {
            this.usage(sender);
            return;
        }
        String name = this.existing(sender, parts[3]);
        if (name == null) {
            return;
        }
        Boolean forced = this.forced(sender, parts, 5);
        if (forced == null) {
            return;
        }
        List<Player> targets = this.select(sender, parts[4]);
        if (targets == null || targets.isEmpty()) {
            return;
        }
        for (Player target : targets) {
            this.plugin.getHologramPresets().assign(target.getUniqueId(), name, forced);
            this.changed(target);
        }
        sender.sendMessage("\u00a7a" + this.message(sender, forced != false ? "command.server_preset.set_forced" : "command.server_preset.set", targets.size(), name));
    }

    private void fallback(CommandSender sender, String[] parts) {
        HologramPresets presets = this.plugin.getHologramPresets();
        if (parts.length < 4) {
            HologramPresets.Assignment everyone = presets.fallback();
            if (everyone == null) {
                sender.sendMessage("\u00a77" + this.message(sender, "command.server_preset.default_nothing", new Object[0]));
            } else {
                sender.sendMessage("\u00a77" + this.message(sender, everyone.forced() ? "command.server_preset.default_current_forced" : "command.server_preset.default_current", everyone.preset()));
            }
            return;
        }
        if (parts[3].equalsIgnoreCase("none")) {
            presets.setFallback(null);
            sender.sendMessage("\u00a7a" + this.message(sender, "command.server_preset.default_cleared", new Object[0]));
            this.refreshEveryone();
            return;
        }
        String name = this.existing(sender, parts[3]);
        if (name == null) {
            return;
        }
        Boolean forced = this.forced(sender, parts, 4);
        if (forced == null) {
            return;
        }
        presets.setFallback(new HologramPresets.Assignment(name, forced));
        sender.sendMessage("\u00a7a" + this.message(sender, forced != false ? "command.server_preset.default_set_forced" : "command.server_preset.default_set", name));
        this.refreshEveryone();
    }

    private Boolean forced(CommandSender sender, String[] parts, int index) {
        if (parts.length <= index) {
            return false;
        }
        String raw = parts[index].toLowerCase(Locale.ROOT);
        if (raw.equals("true") || raw.equals("false")) {
            return raw.equals("true");
        }
        this.usage(sender);
        return null;
    }

    private void unset(CommandSender sender, String[] parts) {
        if (parts.length < 4) {
            this.usage(sender);
            return;
        }
        List<Player> targets = this.select(sender, parts[3]);
        if (targets == null || targets.isEmpty()) {
            return;
        }
        int freed = 0;
        for (Player target : targets) {
            if (!this.plugin.getHologramPresets().unassign(target.getUniqueId())) continue;
            ++freed;
            this.changed(target);
        }
        sender.sendMessage("\u00a7a" + this.message(sender, "command.server_preset.unset", freed));
    }

    private void remove(CommandSender sender, String[] parts) {
        if (parts.length < 4) {
            this.usage(sender);
            return;
        }
        String name = this.existing(sender, parts[3]);
        if (name == null) {
            return;
        }
        int freed = this.plugin.getHologramPresets().removeServer(name).size();
        sender.sendMessage("\u00a7a" + this.message(sender, "command.server_preset.removed", name, freed));
        this.refreshEveryone();
    }

    private String existing(CommandSender sender, String raw) {
        String name = HologramPresets.normalise(raw);
        if (this.plugin.getHologramPresets().server(name) != null) {
            return name;
        }
        sender.sendMessage("\u00a7c" + this.message(sender, "command.server_preset.no_such", raw));
        return null;
    }

    private List<Player> select(CommandSender sender, String raw) {
        List<Player> found = this.resolve(sender, raw);
        if (found == null) {
            sender.sendMessage("\u00a7c" + this.message(sender, "command.server_preset.bad_selector", raw));
        } else if (found.isEmpty()) {
            sender.sendMessage("\u00a7c" + this.message(sender, "command.server_preset.no_players", raw));
        }
        return found;
    }

    private List<Player> resolve(CommandSender sender, String raw) {
        if (!raw.startsWith("@")) {
            Player exact = this.plugin.getServer().getPlayerExact(raw);
            return exact == null ? List.of() : List.of(exact);
        }
        try {
            return Bukkit.selectEntities((CommandSender)sender, (String)raw).stream().filter(Player.class::isInstance).map(Player.class::cast).toList();
        }
        catch (IllegalArgumentException e) {
            return null;
        }
        catch (RuntimeException e) {
            return switch (raw) {
                case "@a" -> new ArrayList(this.plugin.getServer().getOnlinePlayers());
                case "@s", "@p" -> {
                    if (sender instanceof Player) {
                        Player self = (Player)sender;
                        yield List.of(self);
                    }
                    yield null;
                }
                default -> null;
            };
        }
    }

    private void changed(Player target) {
        Tasks.onEntity((Plugin)this.plugin, (Entity)target, () -> this.plugin.presetChanged(target));
    }

    private void refreshEveryone() {
        this.plugin.getServer().getOnlinePlayers().forEach(this::changed);
    }

    public List<String> complete(String[] args) {
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        String sub = args.length > 3 ? args[2].toLowerCase(Locale.ROOT) : "";
        Stream<Object> options = switch (args.length) {
            case 3 -> SUBS.stream();
            case 4 -> {
                switch (sub) {
                    case "set": 
                    case "remove": 
                    case "add": {
                        yield this.plugin.getHologramPresets().serverNames().stream();
                    }
                    case "default": {
                        yield Stream.concat(this.plugin.getHologramPresets().serverNames().stream(), Stream.of("none"));
                    }
                    case "unset": {
                        yield this.players();
                    }
                }
                yield Stream.empty();
            }
            case 5 -> {
                switch (sub) {
                    case "set": {
                        yield this.players();
                    }
                    case "default": {
                        if (args[3].equalsIgnoreCase("none")) {
                            yield Stream.empty();
                        }
                        yield Stream.of("true", "false");
                    }
                }
                yield Stream.empty();
            }
            case 6 -> {
                if (sub.equals("set")) {
                    yield Stream.of("true", "false");
                }
                yield Stream.empty();
            }
            default -> Stream.empty();
        };
        return options.filter(s -> s.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }

    private Stream<String> players() {
        return Stream.concat(SELECTORS.stream(), this.plugin.getServer().getOnlinePlayers().stream().map(Player::getName).sorted());
    }

    private void usage(CommandSender sender) {
        sender.sendMessage("\u00a7c" + this.message(sender, "command.server_preset.usage", new Object[0]));
    }

    private String message(CommandSender sender, String path, Object ... args) {
        Player p;
        return this.plugin.getMessageManager().get(sender instanceof Player ? (p = (Player)sender) : null, path, args);
    }
}

