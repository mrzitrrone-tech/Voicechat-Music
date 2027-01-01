/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.command.Command
 *  org.bukkit.command.CommandExecutor
 *  org.bukkit.command.CommandSender
 *  org.bukkit.command.TabCompleter
 *  org.bukkit.entity.Player
 *  org.bukkit.inventory.ItemStack
 *  org.bukkit.inventory.meta.ItemMeta
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.command;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.audio.source.TrackLoader;
import dev.valkdz.cdisc.command.AccountSetup;
import dev.valkdz.cdisc.command.AdminPresetSubcommand;
import dev.valkdz.cdisc.command.Diagnostics;
import dev.valkdz.cdisc.command.LogUpload;
import dev.valkdz.cdisc.command.PairSubcommand;
import dev.valkdz.cdisc.command.PlayerSubcommand;
import dev.valkdz.cdisc.command.PresetSubcommand;
import dev.valkdz.cdisc.config.PlayerPrefs;
import dev.valkdz.cdisc.config.SneakMode;
import dev.valkdz.cdisc.disc.ItemUtils;
import dev.valkdz.cdisc.disc.PvDiscs;
import dev.valkdz.cdisc.disc.SearchQuery;
import dev.valkdz.cdisc.disc.SearchResults;
import dev.valkdz.cdisc.feature.broadcast.BroadcastTrack;
import dev.valkdz.cdisc.feature.horn.GoatHorns;
import dev.valkdz.cdisc.feature.karaoke.TrackVersions;
import dev.valkdz.cdisc.feature.library.TrackLibrary;
import dev.valkdz.cdisc.feature.local.LocalMusicLibrary;
import dev.valkdz.cdisc.feature.local.TrackDownloader;
import dev.valkdz.cdisc.feature.lyrics.LyricsMode;
import dev.valkdz.cdisc.feature.lyrics.LyricsPrefs;
import dev.valkdz.cdisc.gui.LibraryGuiManager;
import dev.valkdz.cdisc.gui.dialog.Dialogs;
import dev.valkdz.cdisc.permission.Action;
import dev.valkdz.cdisc.permission.PermissionsConfig;
import dev.valkdz.cdisc.permission.Perms;
import dev.valkdz.cdisc.util.Tasks;
import java.lang.invoke.CallSite;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

public class CDiscCommand
implements CommandExecutor,
TabCompleter {
    private static final int COMPLETION_LIMIT = 40;
    private final Main plugin;
    private final PlayerSubcommand playerSub;
    private final PairSubcommand pairSub;
    private final PresetSubcommand presetSub;
    private final AdminPresetSubcommand adminPresetSub;
    private final AccountSetup accountSetup;
    private static final Map<String, String[]> MOVED = Map.of("clear", new String[]{"disc", "clear"}, "convert", new String[]{"disc", "convert"}, "create-playlist", new String[]{"disc", "playlist"}, "hologram", new String[]{"preset"}, "reload", new String[]{"admin", "reload"}, "doctor", new String[]{"admin", "doctor"}, "download", new String[]{"admin", "download"}, "logs", new String[]{"admin", "logs"});

    public CDiscCommand(Main plugin) {
        this.plugin = plugin;
        this.playerSub = new PlayerSubcommand(plugin);
        this.pairSub = new PairSubcommand(plugin);
        this.presetSub = new PresetSubcommand(plugin);
        this.adminPresetSub = new AdminPresetSubcommand(plugin);
        this.accountSetup = new AccountSetup(plugin);
    }

    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command cmd, @NotNull String label, String[] args) {
        String sub;
        if (args.length == 0) {
            return false;
        }
        String[] parts = CDiscCommand.rewrite(args);
        String group = parts[0].toLowerCase(Locale.ROOT);
        String string = sub = parts.length > 1 ? parts[1].toLowerCase(Locale.ROOT) : "";
        if (group.equals("admin")) {
            this.admin(sender, sub, parts);
            return true;
        }
        if (group.equals("pick")) {
            this.pick(sender, parts.length > 1 ? parts[1] : "");
            return true;
        }
        if (!(sender instanceof Player)) {
            sender.sendMessage("\u00a7c" + this.message(sender, "cdisc.player_only", "/cdisc admin"));
            return true;
        }
        Player p = (Player)sender;
        switch (group) {
            case "create": {
                this.create(p, parts);
                break;
            }
            case "library": {
                this.library(p, sub, parts);
                break;
            }
            case "disc": {
                this.disc(p, sub, parts);
                break;
            }
            case "preset": {
                this.presetSub.handle(p, parts);
                break;
            }
            case "player": {
                this.playerSub.handle(p, parts);
                break;
            }
            case "pair": {
                this.pairSub.handle(p, parts);
                break;
            }
            case "messages": {
                this.messages(p, parts);
                break;
            }
            case "sneak": {
                this.sneak(p, parts);
                break;
            }
            case "lyrics": {
                this.lyrics(p, parts);
                break;
            }
            default: {
                p.sendMessage("\u00a7c" + this.message((CommandSender)p, "cdisc.unknown", parts[0]));
            }
        }
        return true;
    }

    private static String[] rewrite(String[] args) {
        String[] moved = MOVED.get(args[0].toLowerCase(Locale.ROOT));
        if (moved == null) {
            return args;
        }
        String[] out = new String[moved.length + args.length - 1];
        System.arraycopy(moved, 0, out, 0, moved.length);
        System.arraycopy(args, 1, out, moved.length, args.length - 1);
        return out;
    }

    private static String[] shift(String[] parts) {
        return Arrays.copyOfRange(parts, 1, parts.length);
    }

    private void create(Player p, String[] parts) {
        ItemStack item;
        if (!this.allowed((CommandSender)p, Action.DISC_CREATE)) {
            return;
        }
        if (parts.length < 2) {
            p.sendMessage("\u00a7c" + this.message((CommandSender)p, "cdisc.create_usage", new Object[0]));
            return;
        }
        String query = String.join((CharSequence)" ", Arrays.copyOfRange(parts, 1, parts.length));
        SearchQuery parsed = SearchQuery.parse(query);
        if (parsed.badFlag() != null) {
            p.sendMessage("\u00a7c" + this.message((CommandSender)p, "cdisc.bad_flag", parsed.badFlag()));
            return;
        }
        if (parsed.text().isEmpty()) {
            p.sendMessage("\u00a7c" + this.message((CommandSender)p, "cdisc.create_usage", new Object[0]));
            return;
        }
        if (parsed.version() != null) {
            if (!this.versionsOn()) {
                p.sendMessage("\u00a7c" + this.message((CommandSender)p, "cdisc.versions_off", new Object[0]));
                return;
            }
            if (!this.allowed((CommandSender)p, Action.PLAYER_VERSIONS)) {
                return;
            }
        }
        if ((item = this.recordableInHand(p)) == null) {
            p.sendMessage("\u00a7c" + this.message((CommandSender)p, this.holdMessage(), new Object[0]));
            return;
        }
        if (BroadcastTrack.isAddress(parsed.text())) {
            if (this.allowed((CommandSender)p, Action.DISC_BROADCAST)) {
                this.plugin.getBroadcastManager().createDisc(p, item, parsed.text());
            }
            return;
        }
        if (!this.creationAllowed(p, parsed.text())) {
            return;
        }
        this.plugin.getPermissions().markCreated(p);
        p.sendMessage("\u00a7e" + this.message((CommandSender)p, "lavaplayer.track.loading", new Object[0]));
        this.plugin.getAudioPlayerManager().createDisc(p, item, query);
    }

    private void library(Player p, String sub, String[] parts) {
        if (!this.allowed((CommandSender)p, Action.DISC_LIBRARY)) {
            return;
        }
        TrackLibrary library = this.plugin.getTrackLibrary();
        if (!library.isEnabled()) {
            p.sendMessage("\u00a7c" + this.message((CommandSender)p, "library.disabled", new Object[0]));
            return;
        }
        String rest = parts.length > 2 ? String.join((CharSequence)" ", Arrays.copyOfRange(parts, 2, parts.length)).trim() : "";
        switch (sub) {
            case "": {
                this.plugin.getLibraryGuiManager().open(p);
                break;
            }
            case "add": {
                SearchQuery parsed = SearchQuery.parse(rest);
                if (parsed.badFlag() != null) {
                    p.sendMessage("\u00a7c" + this.message((CommandSender)p, "cdisc.bad_flag", parsed.badFlag()));
                    return;
                }
                if (parsed.text().isEmpty()) {
                    p.sendMessage("\u00a7c" + this.message((CommandSender)p, "cdisc.library_usage", new Object[0]));
                    return;
                }
                if (BroadcastTrack.isAddress(parsed.text())) {
                    p.sendMessage("\u00a7c" + this.message((CommandSender)p, "library.no_broadcast", new Object[0]));
                    return;
                }
                if (!this.creationAllowed(p, parsed.text())) {
                    return;
                }
                this.plugin.getPermissions().markCreated(p);
                p.sendMessage("\u00a7e" + this.message((CommandSender)p, "lavaplayer.track.loading", new Object[0]));
                this.plugin.getAudioPlayerManager().addToLibrary(p, rest);
                break;
            }
            case "create": {
                TrackLibrary.Track track = this.libraryTrack(p, rest);
                if (track == null) {
                    return;
                }
                ItemStack disc = ItemUtils.getDiscInHand(p);
                if (disc == null) {
                    p.sendMessage("\u00a7c" + this.message((CommandSender)p, "cdisc.hold_disc", new Object[0]));
                    return;
                }
                this.plugin.getLibraryGuiManager().write(p, track, disc);
                break;
            }
            case "remove": {
                TrackLibrary.Track track = this.libraryTrack(p, rest);
                if (track == null) {
                    return;
                }
                library.remove(p.getUniqueId(), track.query());
                p.sendMessage("\u00a7a" + this.message((CommandSender)p, "library.removed", track.name()));
                this.plugin.getLibraryGuiManager().refreshOpen(p.getUniqueId());
                break;
            }
            default: {
                p.sendMessage("\u00a7c" + this.message((CommandSender)p, "cdisc.library_usage", new Object[0]));
            }
        }
    }

    private TrackLibrary.Track libraryTrack(Player p, String name) {
        if (name.isEmpty()) {
            p.sendMessage("\u00a7c" + this.message((CommandSender)p, "cdisc.library_usage", new Object[0]));
            return null;
        }
        TrackLibrary.Track track = LibraryGuiManager.named(this.plugin.getTrackLibrary().tracks(p.getUniqueId()), name);
        if (track == null) {
            p.sendMessage("\u00a7c" + this.message((CommandSender)p, "library.not_found", name));
        }
        return track;
    }

    private List<String> completeLibrary(String[] args, CommandSender sender) {
        Player player;
        block6: {
            block5: {
                if (!(sender instanceof Player)) break block5;
                player = (Player)sender;
                if (this.plugin.getTrackLibrary().isEnabled()) break block6;
            }
            return Collections.emptyList();
        }
        if (args.length == 2) {
            return Stream.of("add", this.entry("create", Action.DISC_CREATE, sender), "remove").filter(Objects::nonNull).filter(s -> s.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        if (!sub.equals("create") && !sub.equals("remove")) {
            return Collections.emptyList();
        }
        String typed = String.join((CharSequence)" ", Arrays.copyOfRange(args, 2, args.length));
        String lower = typed.toLowerCase(Locale.ROOT);
        int lastWord = typed.lastIndexOf(32) + 1;
        return this.plugin.getTrackLibrary().tracks(player.getUniqueId()).stream().map(TrackLibrary.Track::name).filter(name -> name.toLowerCase(Locale.ROOT).startsWith(lower)).map(name -> name.substring(lastWord)).distinct().limit(40L).toList();
    }

    private boolean versionsOn() {
        TrackVersions versions = this.plugin.getTrackVersions();
        return versions != null && versions.isEnabled();
    }

    private ItemStack recordableInHand(Player p) {
        ItemStack disc = ItemUtils.getDiscInHand(p);
        return disc != null ? disc : GoatHorns.inHand(this.plugin, p);
    }

    private String holdMessage() {
        return this.plugin.cdiscConfig().isGoatHornEnabled() ? "horn.hold" : "cdisc.hold_disc";
    }

    private void disc(Player p, String sub, String[] parts) {
        switch (sub) {
            case "clear": {
                if (!this.allowed((CommandSender)p, Action.DISC_CLEAR)) {
                    return;
                }
                ItemStack item = this.recordableInHand(p);
                if (item == null) {
                    p.sendMessage("\u00a7c" + this.message((CommandSender)p, this.holdMessage(), new Object[0]));
                    return;
                }
                if (GoatHorns.isHorn(item)) {
                    GoatHorns.clear(item);
                    p.sendMessage("\u00a7a" + this.message((CommandSender)p, "horn.cleared", new Object[0]));
                    return;
                }
                ItemUtils.clearDisc(item);
                p.sendMessage("\u00a7a" + this.message((CommandSender)p, "cdisc.cleared", new Object[0]));
                break;
            }
            case "convert": {
                if (!this.allowed((CommandSender)p, Action.DISC_CONVERT)) break;
                this.convert(p);
                break;
            }
            case "playlist": {
                if (!this.allowed((CommandSender)p, Action.DISC_PLAYLIST)) {
                    return;
                }
                if (parts.length < 3) {
                    p.sendMessage("\u00a7c" + this.message((CommandSender)p, "playlist.usage", new Object[0]));
                    return;
                }
                String query = String.join((CharSequence)" ", Arrays.copyOfRange(parts, 2, parts.length));
                if (!this.creationAllowed(p, query)) {
                    return;
                }
                this.plugin.getPlaylistGuiManager().openFor(p, query);
                break;
            }
            default: {
                p.sendMessage("\u00a7c" + this.message((CommandSender)p, "cdisc.disc_usage", new Object[0]));
            }
        }
    }

    private void messages(Player p, String[] parts) {
        if (!this.allowed((CommandSender)p, Action.PLAYER_MESSAGES)) {
            return;
        }
        boolean on = parts.length > 1 ? CDiscCommand.parseToggle(parts[1], PlayerPrefs.showsTrackMessages(p)) : !PlayerPrefs.showsTrackMessages(p);
        PlayerPrefs.setTrackMessages(p, on);
        p.sendMessage("\u00a7a" + this.message((CommandSender)p, on ? "gui.track_messages.enabled" : "gui.track_messages.disabled", new Object[0]));
    }

    private void lyrics(Player p, String[] parts) {
        LyricsMode mode;
        if (!this.allowed((CommandSender)p, Action.LYRICS_TOGGLE)) {
            return;
        }
        if (!this.plugin.cdiscConfig().isLyricsEnabled()) {
            p.sendMessage("\u00a7c" + this.message((CommandSender)p, "gui.lyrics_look.disabled", new Object[0]));
            return;
        }
        LyricsMode lyricsMode = mode = parts.length > 1 ? LyricsMode.ofKey(parts[1].toLowerCase(Locale.ROOT).replace('-', '_')) : LyricsPrefs.mode(p).next();
        if (mode == null) {
            p.sendMessage("\u00a7c" + this.message((CommandSender)p, "cdisc.lyrics_usage", new Object[0]));
            return;
        }
        this.plugin.getPlayerActions().chooseLyrics(p, mode);
        p.sendMessage("\u00a7a" + this.message((CommandSender)p, "gui.lyrics.mode_set", this.message((CommandSender)p, mode.messageKey(), new Object[0])));
    }

    private void sneak(Player p, String[] parts) {
        SneakMode mode;
        if (!this.allowed((CommandSender)p, Action.PLAYER_INFO)) {
            return;
        }
        SneakMode current = this.plugin.getTrackProgressDisplay().sneakMode(p);
        SneakMode sneakMode = mode = parts.length > 1 ? SneakMode.byKey(parts[1]) : current.next();
        if (mode == null) {
            p.sendMessage("\u00a7c" + this.message((CommandSender)p, "cdisc.sneak_usage", new Object[0]));
            return;
        }
        PlayerPrefs.setSneakMode(p, mode);
        this.plugin.getTrackProgressDisplay().stopWatching(p);
        p.sendMessage("\u00a7a" + this.message((CommandSender)p, switch (mode) {
            default -> throw new IncompatibleClassChangeError();
            case SneakMode.TOGGLE -> "cdisc.sneak_toggle";
            case SneakMode.RELEASE -> "cdisc.sneak_release";
            case SneakMode.OFF -> "cdisc.sneak_off";
        }, new Object[0]));
    }

    private void admin(CommandSender sender, String sub, String[] parts) {
        switch (sub) {
            case "doctor": {
                if (!this.allowed(sender, Action.ADMIN_DOCTOR)) {
                    return;
                }
                for (String line : Diagnostics.report(this.plugin)) {
                    sender.sendMessage(line.replace('&', '\u00a7'));
                }
                break;
            }
            case "download": {
                if (!this.allowed(sender, Action.DISC_DOWNLOAD)) break;
                this.download(sender, CDiscCommand.shift(parts));
                break;
            }
            case "reload": {
                if (!this.allowed(sender, Action.ADMIN_RELOAD)) break;
                this.reload(sender);
                break;
            }
            case "logs": {
                if (!this.allowed(sender, Action.ADMIN_LOGS)) {
                    return;
                }
                if (this.plugin.cdiscConfig().isLogUploadEnabled()) {
                    this.logs(sender);
                    break;
                }
                sender.sendMessage("\u00a7c" + this.message(sender, "cdisc.logs_disabled", new Object[0]));
                break;
            }
            case "local-files-config": {
                if (!this.allowed(sender, Action.ADMIN_LOCAL_FILES)) break;
                this.localFilesConfig(sender, parts);
                break;
            }
            case "presets": {
                if (!this.allowed(sender, Action.ADMIN_PRESETS)) break;
                this.adminPresetSub.handle(sender, parts);
                break;
            }
            case "oauth-setup": {
                if (!this.allowed(sender, Action.ADMIN_OAUTH)) break;
                this.accountSetup.start(sender, parts);
                break;
            }
            case "config": {
                this.config(sender);
                break;
            }
            default: {
                if (!Perms.isAdmin(sender)) break;
                sender.sendMessage("\u00a7c" + this.message(sender, "cdisc.admin_usage", new Object[0]));
            }
        }
    }

    private void logs(CommandSender sender) {
        List<String> doctor = Diagnostics.report(this.plugin);
        sender.sendMessage("\u00a77" + this.message(sender, "cdisc.logs_uploading", new Object[0]));
        Tasks.async((Plugin)this.plugin, () -> {
            List<CallSite> reply;
            try {
                String url = LogUpload.upload(this.plugin, doctor);
                reply = url == null ? List.of("\u00a7e" + this.message(sender, "cdisc.logs_no_errors", new Object[0])) : List.of("\u00a7a" + this.message(sender, "cdisc.logs_uploaded", url), this.message(sender, "cdisc.logs_issue", new Object[0]).replace('&', '\u00a7'));
            }
            catch (Exception e) {
                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                reply = List.of("\u00a7c" + this.message(sender, "cdisc.logs_failed", String.valueOf(e.getMessage())));
            }
            List<CallSite> lines = reply;
            Tasks.global((Plugin)this.plugin, () -> lines.forEach(arg_0 -> ((CommandSender)sender).sendMessage(arg_0)));
        });
    }

    private void config(CommandSender sender) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("\u00a7c" + this.message(sender, "cdisc.player_only", "/cdisc admin"));
            return;
        }
        Player p = (Player)sender;
        if (!p.hasPermission("cdisc.admin.config")) {
            p.sendMessage("\u00a7c" + this.message((CommandSender)p, "perms.denied", "cdisc.admin.config"));
            return;
        }
        if (!this.plugin.cdiscConfig().isConfigDialogEnabled()) {
            p.sendMessage("\u00a7c" + this.message((CommandSender)p, "config_dialog.disabled", new Object[0]));
            return;
        }
        if (!Dialogs.supported()) {
            p.sendMessage("\u00a7c" + this.message((CommandSender)p, "config_dialog.unsupported", new Object[0]));
            return;
        }
        Dialogs.openConfig(this.plugin, p);
    }

    private void localFilesConfig(CommandSender sender, String[] parts) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("\u00a7c" + this.message(sender, "cdisc.player_only", "/cdisc admin"));
            return;
        }
        Player p = (Player)sender;
        LocalMusicLibrary library = this.plugin.getLocalMusic();
        if (library == null || !library.isEnabled()) {
            p.sendMessage("\u00a7c" + this.message((CommandSender)p, "local.disabled", new Object[0]));
            return;
        }
        if (parts.length < 3) {
            p.sendMessage("\u00a7c" + this.message((CommandSender)p, "local_config.usage", new Object[0]));
            return;
        }
        String typed = String.join((CharSequence)" ", Arrays.copyOfRange(parts, 2, parts.length));
        String name = LocalMusicLibrary.isLocalQuery(typed) ? LocalMusicLibrary.stripPrefix(typed) : typed;
        String file = library.find(name);
        if (file == null) {
            p.sendMessage("\u00a7c" + this.message((CommandSender)p, "local_config.not_found", name));
            return;
        }
        this.plugin.getLocalConfigGuiManager().open(p, file);
    }

    private void reload(CommandSender sender) {
        this.plugin.reloadEverything();
        sender.sendMessage("\u00a7a" + this.message(sender, "cdisc.reloaded", new Object[0]));
    }

    private void hologramApply(Player p, String[] args) {
        if (!args[1].equalsIgnoreCase("apply") || args.length < 3) {
            p.sendMessage("\u00a7c" + this.message((CommandSender)p, "command.hologram.usage", new Object[0]));
            return;
        }
        Player from = this.plugin.getServer().getPlayerExact(args[2]);
        if (from == null) {
            p.sendMessage("\u00a7c" + this.message((CommandSender)p, "command.hologram.no_such_player", args[2]));
            return;
        }
        if (!this.plugin.getHologramPresets().copy(from.getUniqueId(), p.getUniqueId())) {
            p.sendMessage("\u00a7c" + this.message((CommandSender)p, "command.hologram.none_of_theirs", from.getName()));
            return;
        }
        this.plugin.presetChanged(p);
        p.sendMessage("\u00a7a" + this.message((CommandSender)p, "command.hologram.copied", from.getName()));
    }

    private void pick(CommandSender sender, String raw) {
        int number;
        try {
            number = Integer.parseInt(raw.trim());
        }
        catch (NumberFormatException e) {
            return;
        }
        SearchResults.Pick picked = this.plugin.getSearchResults().claim(sender, number);
        if (picked == null) {
            sender.sendMessage("\u00a7c" + this.message(sender, "search.expired", new Object[0]));
            return;
        }
        if (picked.kind() == SearchResults.Kind.DOWNLOAD) {
            if (!this.allowed(sender, Action.DISC_DOWNLOAD)) {
                return;
            }
            this.plugin.getTrackDownloader().pick(sender, picked.track(), picked.address(), null);
            return;
        }
        if (!(sender instanceof Player)) {
            sender.sendMessage("\u00a7c" + this.message(sender, "cdisc.player_only", "/cdisc admin"));
            return;
        }
        Player player = (Player)sender;
        if (picked.kind() == SearchResults.Kind.LIBRARY) {
            if (!this.allowed((CommandSender)player, Action.DISC_LIBRARY)) {
                return;
            }
            player.sendMessage("\u00a7e" + this.plugin.getMessageManager().get(player, "lavaplayer.track.loading", new Object[0]));
            this.plugin.getAudioPlayerManager().addPickedToLibrary(player, picked.track(), picked.address());
            return;
        }
        if (!this.allowed((CommandSender)player, Action.DISC_CREATE)) {
            return;
        }
        ItemStack item = this.recordableInHand(player);
        if (item == null) {
            player.sendMessage("\u00a7c" + this.message((CommandSender)player, this.holdMessage(), new Object[0]));
            return;
        }
        this.plugin.getPermissions().markCreated(player);
        player.sendMessage("\u00a7e" + this.plugin.getMessageManager().get(player, "lavaplayer.track.loading", new Object[0]));
        this.plugin.getAudioPlayerManager().writePickedTrack(player, item, picked.track(), picked.address(), picked.version());
    }

    private void convert(Player player) {
        ItemStack item = ItemUtils.getDiscInHand(player);
        if (item == null) {
            boolean burnedNonDisc = PvDiscs.isPvDisc(player.getInventory().getItemInMainHand()) || PvDiscs.isPvDisc(player.getInventory().getItemInOffHand());
            String message = burnedNonDisc ? "convert.disc_only" : "cdisc.hold_disc";
            player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, message, new Object[0]));
            return;
        }
        if (ItemUtils.isCdiscDisc(item)) {
            player.sendMessage("\u00a7e" + this.plugin.getMessageManager().get(player, "convert.already", new Object[0]));
            return;
        }
        String identifier = PvDiscs.identifierOf(item);
        if (identifier == null) {
            player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, "convert.not_found", new Object[0]));
            return;
        }
        if (!this.plugin.getPermissions().isHostAllowed(player, identifier)) {
            String host = PermissionsConfig.hostOf(identifier);
            player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, "perms.host_blocked", host == null ? "?" : host));
            return;
        }
        String title = PvDiscs.nameOf(item);
        if (title == null) {
            title = this.plugin.getMessageManager().get(player, "convert.unknown_track", new Object[0]);
        }
        String author = this.plugin.getMessageManager().get(player, "convert.unknown_author", new Object[0]);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            PvDiscs.strip(meta);
            meta.setDisplayName(null);
            item.setItemMeta(meta);
        }
        ItemUtils.saveTrackToDisc(player, item, identifier, title, author);
        player.sendMessage("\u00a7a" + this.plugin.getMessageManager().get(player, "convert.done", title));
    }

    private String message(CommandSender sender, String path, Object ... args) {
        Player p;
        Player player = sender instanceof Player ? (p = (Player)sender) : null;
        return this.plugin.getMessageManager().get(player, path, args);
    }

    private void download(CommandSender sender, String[] args) {
        String rest;
        if (args.length < 2) {
            sender.sendMessage("\u00a7c" + this.message(sender, "download.usage", new Object[0]));
            return;
        }
        String first = args[1];
        String string = rest = args.length > 2 ? String.join((CharSequence)" ", Arrays.copyOfRange(args, 2, args.length)) : null;
        if (!CDiscCommand.isLink(first)) {
            this.plugin.getTrackDownloader().download(sender, String.join((CharSequence)" ", Arrays.copyOfRange(args, 1, args.length)), null);
            return;
        }
        if (this.resolvable(first)) {
            this.plugin.getTrackDownloader().download(sender, first, rest);
            return;
        }
        sender.sendMessage("\u00a7e" + this.message(sender, "download.started", new Object[0]));
        this.plugin.getLocalDownloader().download(first, rest, result -> {
            if (result.ok()) {
                sender.sendMessage("\u00a7a" + this.message(sender, "download.done", result.detail()));
                sender.sendMessage("\u00a77" + this.message(sender, "download.hint", "local:" + result.detail()));
                return;
            }
            sender.sendMessage("\u00a7c" + this.message(sender, TrackDownloader.failureKey(result.status()), result.detail() == null ? "?" : result.detail()));
        });
    }

    private static boolean isLink(String word) {
        return word.regionMatches(true, 0, "http://", 0, 7) || word.regionMatches(true, 0, "https://", 0, 8);
    }

    private boolean resolvable(String url) {
        return this.plugin.getAudioPlayerManager().getTrackLoader().isYoutubeIdentifier(url) || url.toLowerCase(Locale.ROOT).contains("open.spotify.com");
    }

    private boolean creationAllowed(Player player, String query) {
        long wait = this.plugin.getPermissions().cooldownRemaining(player);
        if (wait > 0L) {
            player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, "perms.cooldown", String.valueOf(wait)));
            return false;
        }
        if (!this.plugin.getPermissions().isHostAllowed(player, query)) {
            String host = PermissionsConfig.hostOf(query);
            player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, "perms.host_blocked", host == null ? "?" : host));
            return false;
        }
        return true;
    }

    private String adminEntry(String name, CommandSender sender) {
        return Perms.isAdmin(sender) ? name : null;
    }

    private String entry(String name, Action action, CommandSender sender) {
        return this.plugin.getPermissions().allows(sender, action) ? name : null;
    }

    private String playerEntry(String name, Action action, CommandSender sender) {
        return sender instanceof Player ? this.entry(name, action, sender) : null;
    }

    private boolean allowed(CommandSender sender, Action action) {
        return this.plugin.getPermissions().require(sender, action);
    }

    private static boolean parseToggle(String raw, boolean current) {
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "on", "true", "enable", "enabled" -> true;
            case "off", "false", "disable", "disabled" -> false;
            default -> !current;
        };
    }

    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command cmd, @NotNull String alias, String[] args) {
        if (args.length == 1) {
            Stream<String> subs = Stream.of(this.playerEntry("create", Action.DISC_CREATE, sender), this.plugin.getTrackLibrary().isEnabled() ? this.playerEntry("library", Action.DISC_LIBRARY, sender) : null, this.playerEntry("disc", Action.DISC_CREATE, sender), this.playerEntry("preset", Action.LYRICS_PRESET, sender), this.playerEntry("player", Action.PLAYER_GUI, sender), this.playerEntry("pair", Action.PAIR_LIST, sender), this.playerEntry("messages", Action.PLAYER_MESSAGES, sender), this.playerEntry("sneak", Action.PLAYER_INFO, sender), this.plugin.cdiscConfig().isLyricsEnabled() ? this.playerEntry("lyrics", Action.LYRICS_TOGGLE, sender) : null, this.adminEntry("admin", sender)).filter(Objects::nonNull);
            return subs.filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).sorted().toList();
        }
        if (args[0].equalsIgnoreCase("library") && this.plugin.getPermissions().allows(sender, Action.DISC_LIBRARY)) {
            return this.completeLibrary(args, sender);
        }
        if (args[0].equalsIgnoreCase("disc") && args.length == 2) {
            return Stream.of(this.entry("clear", Action.DISC_CLEAR, sender), this.entry("convert", Action.DISC_CONVERT, sender), this.entry("playlist", Action.DISC_PLAYLIST, sender)).filter(Objects::nonNull).filter(s -> s.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        }
        if (args[0].equalsIgnoreCase("admin") && args.length == 2) {
            return Stream.of(this.entry("reload", Action.ADMIN_RELOAD, sender), this.entry("doctor", Action.ADMIN_DOCTOR, sender), this.plugin.cdiscConfig().isLogUploadEnabled() ? this.entry("logs", Action.ADMIN_LOGS, sender) : null, this.entry("download", Action.DISC_DOWNLOAD, sender), sender instanceof Player ? this.entry("local-files-config", Action.ADMIN_LOCAL_FILES, sender) : null, this.plugin.cdiscConfig().isLyricsEnabled() ? this.entry("presets", Action.ADMIN_PRESETS, sender) : null, this.entry("oauth-setup", Action.ADMIN_OAUTH, sender), sender instanceof Player && sender.hasPermission("cdisc.admin.config") && this.plugin.cdiscConfig().isConfigDialogEnabled() ? "config" : null).filter(Objects::nonNull).filter(s -> s.startsWith(args[1].toLowerCase(Locale.ROOT))).sorted().toList();
        }
        if (args[0].equalsIgnoreCase("admin") && args.length >= 3 && args[1].equalsIgnoreCase("local-files-config") && sender instanceof Player && this.plugin.getPermissions().allows(sender, Action.ADMIN_LOCAL_FILES)) {
            return this.completeConfigurableFile(args);
        }
        if (args[0].equalsIgnoreCase("admin") && (args.length == 3 || args.length == 4) && args[1].equalsIgnoreCase("oauth-setup") && this.plugin.getPermissions().allows(sender, Action.ADMIN_OAUTH)) {
            String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
            List<String> offered = args.length == 3 ? List.of("yandex", "--confirm-rewrite") : (args[2].equalsIgnoreCase("yandex") ? List.of("--confirm-rewrite") : List.of());
            return offered.stream().filter(s -> s.startsWith(typed)).toList();
        }
        if (args[0].equalsIgnoreCase("admin") && args.length >= 3 && args[1].equalsIgnoreCase("presets") && this.plugin.getPermissions().allows(sender, Action.ADMIN_PRESETS)) {
            return this.adminPresetSub.complete(args);
        }
        if (args[0].equalsIgnoreCase("preset") && sender instanceof Player) {
            Player player = (Player)sender;
            if (this.plugin.getPermissions().allows(sender, Action.LYRICS_PRESET)) {
                return this.presetSub.complete(player, args);
            }
        }
        if (args[0].equalsIgnoreCase("player")) {
            return this.playerSub.complete(args);
        }
        if (args[0].equalsIgnoreCase("messages") && args.length == 2) {
            return Stream.of("on", "off").filter(s -> s.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        }
        if (args[0].equalsIgnoreCase("sneak") && args.length == 2) {
            return Stream.of("toggle", "release", "off").filter(s -> s.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        }
        if (args[0].equalsIgnoreCase("lyrics") && args.length == 2) {
            return Arrays.stream(LyricsMode.values()).map(LyricsMode::key).filter(s -> s.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        }
        if (args[0].equalsIgnoreCase("pair")) {
            return this.pairSub.complete(args);
        }
        if (args[0].equalsIgnoreCase("create") && sender instanceof Player && this.plugin.getPermissions().allows(sender, Action.DISC_CREATE)) {
            return this.completeCreate(args, sender);
        }
        return Collections.emptyList();
    }

    private List<String> completeCreate(String[] args, CommandSender sender) {
        String typed = args[args.length - 1];
        if (args.length < 3 || !typed.isEmpty() && !typed.startsWith("-")) {
            return this.completeLocalFile(args, sender);
        }
        ArrayList<CallSite> options = new ArrayList<CallSite>();
        String first = args[1].toLowerCase(Locale.ROOT);
        if (!(first.startsWith("http://") || first.startsWith("https://") || CDiscCommand.flagUsed(args, "--results="))) {
            int ceiling = this.plugin.cdiscConfig().getSearchMaxResults(TrackLoader.sourceIdOf(args[1]));
            for (int count = 1; count <= Math.min(ceiling, 10); ++count) {
                options.add((CallSite)((Object)("--results=" + count)));
            }
        }
        if (this.versionsOn() && this.plugin.getPermissions().allows(sender, Action.PLAYER_VERSIONS) && !CDiscCommand.flagUsed(args, "--version=")) {
            for (String version : List.of("original", "uncensored", "instrumental")) {
                options.add((CallSite)((Object)("--version=" + version)));
            }
        }
        String lower = typed.toLowerCase(Locale.ROOT);
        List<String> shown = options.stream().filter(option -> option.startsWith(lower)).toList();
        if (!typed.isEmpty()) {
            return shown;
        }
        ArrayList<String> all = new ArrayList<String>(this.completeLocalFile(args, sender));
        all.addAll(shown);
        return all;
    }

    private static boolean flagUsed(String[] args, String flag) {
        for (int i = 1; i < args.length - 1; ++i) {
            if (!args[i].toLowerCase(Locale.ROOT).startsWith(flag)) continue;
            return true;
        }
        return false;
    }

    private List<String> completeConfigurableFile(String[] args) {
        LocalMusicLibrary library = this.plugin.getLocalMusic();
        if (library == null || !library.isEnabled()) {
            return Collections.emptyList();
        }
        String typed = String.join((CharSequence)" ", Arrays.copyOfRange(args, 2, args.length));
        int lastWord = typed.lastIndexOf(32) + 1;
        return library.completeFiles(typed, 40).stream().map(suggestion -> suggestion.substring(lastWord)).toList();
    }

    private List<String> completeLocalFile(String[] args, CommandSender sender) {
        LocalMusicLibrary library = this.plugin.getLocalMusic();
        if (library == null || !library.isEnabled()) {
            return Collections.emptyList();
        }
        String typed = String.join((CharSequence)" ", Arrays.copyOfRange(args, 1, args.length));
        if (!LocalMusicLibrary.isLocalQuery(typed)) {
            boolean startingPrefix = args.length == 2 && !typed.isEmpty() && "local:".startsWith(typed.toLowerCase(Locale.ROOT));
            return startingPrefix ? List.of("local:") : Collections.emptyList();
        }
        int lastWord = typed.lastIndexOf(32) + 1;
        return library.complete(typed, 40, sender).stream().map(suggestion -> suggestion.substring(lastWord)).toList();
    }
}

