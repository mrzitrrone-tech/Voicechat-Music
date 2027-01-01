/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.ChatColor
 *  org.bukkit.Location
 *  org.bukkit.Material
 *  org.bukkit.block.Block
 *  org.bukkit.command.CommandSender
 *  org.bukkit.entity.Player
 */
package dev.valkdz.cdisc.command;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.speaker.SpeakerGroup;
import dev.valkdz.cdisc.feature.speaker.SpeakerGroupManager;
import dev.valkdz.cdisc.feature.speaker.SpeakerSettings;
import dev.valkdz.cdisc.permission.Action;
import dev.valkdz.cdisc.util.Chat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class PairSubcommand {
    public static final List<String> SUBS = List.of("gui", "create", "add", "tag", "channel", "volume", "remove", "dissolve", "info", "list", "unlink");
    private static final int TARGET_RANGE = 6;
    private final Main plugin;

    public PairSubcommand(Main plugin) {
        this.plugin = plugin;
    }

    public void handle(Player player, String[] args) {
        String sub;
        String string = sub = args.length < 2 ? "info" : args[1].toLowerCase(Locale.ROOT);
        if (!this.allowed(player, sub)) {
            return;
        }
        switch (sub) {
            case "gui": {
                this.gui(player);
                break;
            }
            case "create": {
                this.create(player, args);
                break;
            }
            case "add": {
                this.add(player, args);
                break;
            }
            case "remove": {
                this.remove(player);
                break;
            }
            case "dissolve": {
                this.dissolve(player);
                break;
            }
            case "list": {
                this.list(player);
                break;
            }
            case "info": {
                this.info(player);
                break;
            }
            case "unlink": {
                this.unlink(player);
                break;
            }
            case "tag": {
                this.tag(player, args);
                break;
            }
            case "channel": {
                this.channel(player, args);
                break;
            }
            case "volume": {
                this.volume(player, args);
                break;
            }
            default: {
                this.msg(player, "\u00a7c", "command.pair.usage", new String[0]);
            }
        }
    }

    private boolean allowed(Player player, String sub) {
        Action action = switch (sub) {
            case "create" -> Action.PAIR_CREATE;
            case "dissolve" -> Action.PAIR_DISSOLVE;
            case "gui", "add", "remove", "unlink" -> Action.PAIR_MANAGE;
            case "tag", "channel", "volume" -> Action.PAIR_SETTINGS;
            default -> Action.PAIR_LIST;
        };
        return this.plugin.getPermissions().require((CommandSender)player, action);
    }

    private void gui(Player player) {
        if (!this.plugin.cdiscConfig().isSpeakerGroupEnabled()) {
            this.msg(player, "\u00a7c", "command.pair.disabled", new String[0]);
            return;
        }
        SpeakerGroupManager groups = this.plugin.getSpeakerGroupManager();
        Block block = this.targetJukebox(player);
        if (block != null && groups.groupAt(block) != null) {
            this.plugin.getPairGuiManager().openManage(player, block);
            return;
        }
        List<SpeakerGroup> owned = groups.ownedBy(player.getUniqueId());
        if (owned.size() == 1) {
            this.plugin.getPairGuiManager().openManage(player, owned.get(0).main().getBlock());
            return;
        }
        if (owned.isEmpty()) {
            this.msg(player, "\u00a7c", "command.pair.not_paired", new String[0]);
        } else {
            this.list(player);
        }
    }

    private void create(Player player, String[] args) {
        if (args.length < 3) {
            this.msg(player, "\u00a7c", "command.pair.create_usage", new String[0]);
            return;
        }
        Block block = this.targetJukebox(player);
        if (block == null) {
            this.msg(player, "\u00a7c", "command.pair.no_jukebox", new String[0]);
            return;
        }
        if (!this.plugin.getRegionGuard().require(player, block)) {
            return;
        }
        SpeakerGroupManager groups = this.plugin.getSpeakerGroupManager();
        if (!this.plugin.cdiscConfig().isSpeakerGroupEnabled()) {
            this.msg(player, "\u00a7c", "command.pair.disabled", new String[0]);
            return;
        }
        if (groups.groupAt(block) != null) {
            this.msg(player, "\u00a7c", "command.pair.already_paired", new String[0]);
            return;
        }
        String name = String.join((CharSequence)" ", Arrays.copyOfRange(args, 2, args.length)).trim();
        if (name.isEmpty()) {
            this.msg(player, "\u00a7c", "command.pair.create_usage", new String[0]);
            return;
        }
        if (groups.byName(name) != null) {
            this.msg(player, "\u00a7c", "command.pair.name_taken", name);
            return;
        }
        groups.create(name, player.getUniqueId(), block);
        this.ok(player, "command.pair.created", name);
    }

    private void add(Player player, String[] args) {
        String name;
        if (args.length < 3) {
            this.msg(player, "\u00a7c", "command.pair.add_usage", new String[0]);
            return;
        }
        Block block = this.targetJukebox(player);
        if (block == null) {
            this.msg(player, "\u00a7c", "command.pair.no_jukebox", new String[0]);
            return;
        }
        if (!this.plugin.getRegionGuard().require(player, block)) {
            return;
        }
        SpeakerGroupManager groups = this.plugin.getSpeakerGroupManager();
        SpeakerGroup group = groups.byName(name = String.join((CharSequence)" ", Arrays.copyOfRange(args, 2, args.length)).trim());
        if (group == null) {
            this.msg(player, "\u00a7c", "command.pair.no_such_group", name);
            return;
        }
        if (!groups.canManage(player, group)) {
            this.msg(player, "\u00a7c", "speaker.protected", group.name());
            return;
        }
        SpeakerGroupManager.PairResult check = groups.canAdd(group, block);
        if (check != SpeakerGroupManager.PairResult.OK) {
            this.reject(player, check, block);
            return;
        }
        if (!groups.addSpeaker(group, block)) {
            this.msg(player, "\u00a7c", "command.pair.add_failed", new String[0]);
            return;
        }
        this.plugin.getAudioPlayerManager().attachSpeakerLive(group.main().getBlock(), block);
        this.ok(player, "command.pair.added", group.name(), String.valueOf(group.size()));
    }

    private void reject(Player player, SpeakerGroupManager.PairResult result, Block block) {
        switch (result) {
            case DISABLED: {
                this.msg(player, "\u00a7c", "command.pair.disabled", new String[0]);
                break;
            }
            case ALREADY_PAIRED: {
                SpeakerGroup taken = this.plugin.getSpeakerGroupManager().groupAt(block);
                if (taken == null) {
                    this.msg(player, "\u00a7c", "command.pair.already_paired", new String[0]);
                    break;
                }
                this.msg(player, "\u00a7c", "command.pair.already_paired_by", taken.name());
                break;
            }
            case DIFFERENT_WORLD: {
                this.msg(player, "\u00a7c", "command.pair.different_world", new String[0]);
                break;
            }
            case TOO_FAR: {
                this.msg(player, "\u00a7c", "command.pair.too_far", String.valueOf(this.plugin.cdiscConfig().getSpeakerMaxDistance()));
                break;
            }
            case BUSY: {
                this.msg(player, "\u00a7c", "command.pair.busy", new String[0]);
                break;
            }
            case GROUP_FULL: {
                this.msg(player, "\u00a7c", "command.pair.group_full", String.valueOf(this.plugin.cdiscConfig().getSpeakerMaxPerGroup()));
                break;
            }
            default: {
                this.msg(player, "\u00a7c", "command.pair.add_failed", new String[0]);
            }
        }
    }

    private void remove(Player player) {
        Block block = this.targetJukebox(player);
        if (block == null) {
            this.msg(player, "\u00a7c", "command.pair.no_jukebox", new String[0]);
            return;
        }
        if (!this.plugin.getRegionGuard().require(player, block)) {
            return;
        }
        SpeakerGroupManager groups = this.plugin.getSpeakerGroupManager();
        SpeakerGroup group = groups.groupAt(block);
        if (group == null) {
            this.msg(player, "\u00a7c", "command.pair.not_paired", new String[0]);
            return;
        }
        if (!groups.canManage(player, group)) {
            this.msg(player, "\u00a7c", "speaker.protected", group.name());
            return;
        }
        if (group.isMain(block.getLocation())) {
            this.msg(player, "\u00a7c", "command.pair.remove_main", new String[0]);
            return;
        }
        this.plugin.getAudioPlayerManager().detachSpeakerLive(group.main().getBlock(), block);
        groups.removeSpeaker(group, block);
        this.ok(player, "command.pair.removed", group.name());
    }

    private void dissolve(Player player) {
        Block block = this.targetJukebox(player);
        if (block == null) {
            this.msg(player, "\u00a7c", "command.pair.no_jukebox", new String[0]);
            return;
        }
        if (!this.plugin.getRegionGuard().require(player, block)) {
            return;
        }
        SpeakerGroupManager groups = this.plugin.getSpeakerGroupManager();
        SpeakerGroup group = groups.groupAt(block);
        if (group == null) {
            this.msg(player, "\u00a7c", "command.pair.not_paired", new String[0]);
            return;
        }
        if (!groups.canManage(player, group)) {
            this.msg(player, "\u00a7c", "speaker.protected", group.name());
            return;
        }
        Block main = group.main().getBlock();
        for (Location speaker : group.speakers()) {
            this.plugin.getAudioPlayerManager().detachSpeakerLive(main, speaker.getBlock());
        }
        String name = group.name();
        groups.dissolve(group);
        this.ok(player, "command.pair.dissolved", name);
    }

    private void unlink(Player player) {
        if (!player.isOp()) {
            this.msg(player, "\u00a7c", "command.pair.op_only", new String[0]);
            return;
        }
        Block block = this.targetJukebox(player);
        if (block == null) {
            this.msg(player, "\u00a7c", "command.pair.no_jukebox", new String[0]);
            return;
        }
        if (!this.plugin.getRegionGuard().require(player, block)) {
            return;
        }
        SpeakerGroupManager groups = this.plugin.getSpeakerGroupManager();
        SpeakerGroup group = groups.groupAt(block);
        if (group == null) {
            this.msg(player, "\u00a7c", "command.pair.not_paired", new String[0]);
            return;
        }
        Block main = group.main().getBlock();
        boolean wasMain = group.isMain(block.getLocation());
        String name = group.name();
        if (wasMain) {
            for (Location speaker : group.speakers()) {
                this.plugin.getAudioPlayerManager().detachSpeakerLive(main, speaker.getBlock());
            }
        } else {
            this.plugin.getAudioPlayerManager().detachSpeakerLive(main, block);
        }
        groups.onMemberRemoved(block);
        this.ok(player, wasMain ? "command.pair.dissolved" : "command.pair.removed", name);
    }

    private void tag(Player player, String[] args) {
        String name;
        Block block = this.targetJukebox(player);
        if (block == null) {
            this.msg(player, "\u00a7c", "command.pair.no_jukebox", new String[0]);
            return;
        }
        if (!this.plugin.getRegionGuard().require(player, block)) {
            return;
        }
        SpeakerGroup group = this.plugin.getSpeakerGroupManager().groupAt(block);
        if (group != null && !this.plugin.getSpeakerGroupManager().canManage(player, group)) {
            this.msg(player, "\u00a7c", "speaker.protected", group.name());
            return;
        }
        String string = name = args.length < 3 ? "" : ChatColor.stripColor((String)String.join((CharSequence)" ", Arrays.copyOfRange(args, 2, args.length)).trim());
        if (name.length() > 24) {
            this.msg(player, "\u00a7c", "command.pair.tag_too_long", String.valueOf(24));
            return;
        }
        SpeakerSettings settings = SpeakerSettings.of(block);
        SpeakerSettings.store(block, settings.withTag(name.isEmpty() ? null : name));
        if (name.isEmpty()) {
            this.ok(player, "command.pair.tag_cleared", new String[0]);
        } else {
            this.ok(player, "command.pair.tag_set", name);
        }
    }

    private void channel(Player player, String[] args) {
        Block block = this.editableJukebox(player);
        if (block == null) {
            return;
        }
        if (args.length < 3) {
            this.msg(player, "\u00a7c", "command.pair.channel_usage", new String[0]);
            return;
        }
        SpeakerSettings.Channel channel = SpeakerSettings.Channel.parse(args[2], null);
        if (channel == null) {
            this.msg(player, "\u00a7c", "command.pair.channel_usage", new String[0]);
            return;
        }
        SpeakerSettings settings = SpeakerSettings.of(block);
        SpeakerSettings.store(block, settings.withChannel(channel));
        this.reapply(block);
        this.ok(player, "command.pair.channel_set", this.plugin.getMessageManager().get(player, "gui.channels.mode." + channel.key(), new Object[0]));
    }

    private void volume(Player player, String[] args) {
        int value;
        Block block = this.editableJukebox(player);
        if (block == null) {
            return;
        }
        if (args.length < 3) {
            this.msg(player, "\u00a7c", "command.pair.volume_usage", new String[0]);
            return;
        }
        try {
            value = Integer.parseInt(args[2]);
        }
        catch (NumberFormatException e) {
            this.msg(player, "\u00a7c", "command.pair.volume_usage", new String[0]);
            return;
        }
        SpeakerSettings settings = SpeakerSettings.of(block);
        SpeakerSettings settingsWithVolume = settings.withVolume(value);
        SpeakerSettings.store(block, settingsWithVolume);
        this.reapply(block);
        if (settingsWithVolume.isMuted()) {
            this.ok(player, "gui.speaker.muted", new String[0]);
        } else {
            this.ok(player, "command.pair.volume_set", String.valueOf(settingsWithVolume.volume()));
        }
    }

    private Block editableJukebox(Player player) {
        Block block = this.targetJukebox(player);
        if (block == null) {
            this.msg(player, "\u00a7c", "command.pair.no_jukebox", new String[0]);
            return null;
        }
        if (!this.plugin.getRegionGuard().require(player, block)) {
            return null;
        }
        SpeakerGroup group = this.plugin.getSpeakerGroupManager().groupAt(block);
        if (group != null && !this.plugin.getSpeakerGroupManager().canManage(player, group)) {
            this.msg(player, "\u00a7c", "speaker.protected", group.name());
            return null;
        }
        return block;
    }

    private void reapply(Block block) {
        SpeakerGroup group = this.plugin.getSpeakerGroupManager().groupAt(block);
        if (group == null) {
            this.plugin.getAudioPlayerManager().applySpeakerSettings(block);
        } else {
            this.plugin.getAudioPlayerManager().applySpeakerSettings(group.main().getBlock(), block);
        }
    }

    private void list(Player player) {
        ArrayList<SpeakerGroup> all = new ArrayList<SpeakerGroup>(this.plugin.getSpeakerGroupManager().all());
        if (all.isEmpty()) {
            this.msg(player, "\u00a77", "command.pair.list_empty", new String[0]);
            return;
        }
        this.msg(player, "\u00a7a", "command.pair.list_header", String.valueOf(all.size()));
        for (SpeakerGroup group : all) {
            player.sendMessage("\u00a77- \u00a7f" + group.name() + " \u00a77(" + this.plugin.getMessageManager().get(player, "command.pair.list_entry", String.valueOf(group.size()), PairSubcommand.describe(group.main())) + ")");
        }
    }

    private void info(Player player) {
        Block block = this.targetJukebox(player);
        if (block == null) {
            this.msg(player, "\u00a7c", "command.pair.no_jukebox", new String[0]);
            return;
        }
        if (!this.plugin.getRegionGuard().require(player, block)) {
            return;
        }
        SpeakerGroup group = this.plugin.getSpeakerGroupManager().groupAt(block);
        if (group == null) {
            this.msg(player, "\u00a77", "command.pair.not_paired", new String[0]);
            return;
        }
        String role = this.plugin.getMessageManager().get(player, group.isMain(block.getLocation()) ? "command.pair.role_main" : "command.pair.role_speaker", new Object[0]);
        this.msg(player, "\u00a7a", "command.pair.info", group.name(), role, String.valueOf(group.size()));
    }

    public List<String> complete(String[] args) {
        if (args.length == 2) {
            return SUBS.stream().filter(s -> s.startsWith(args[1].toLowerCase(Locale.ROOT))).sorted().toList();
        }
        if (args.length == 3 && args[1].equalsIgnoreCase("channel")) {
            return Arrays.stream(SpeakerSettings.Channel.values()).map(SpeakerSettings.Channel::key).filter(c -> c.startsWith(args[2].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 3 && args[1].equalsIgnoreCase("volume")) {
            return List.of("0", "25", "50", "75", "100");
        }
        if (args.length == 3 && args[1].equalsIgnoreCase("add")) {
            return this.plugin.getSpeakerGroupManager().all().stream().map(SpeakerGroup::name).filter(n -> n.toLowerCase(Locale.ROOT).startsWith(args[2].toLowerCase(Locale.ROOT))).sorted().toList();
        }
        return List.of();
    }

    private Block targetJukebox(Player player) {
        Block looking;
        try {
            looking = player.getTargetBlockExact(6);
        }
        catch (Exception e) {
            looking = null;
        }
        return looking != null && looking.getType() == Material.JUKEBOX ? looking : null;
    }

    private static String describe(Location location) {
        return location.getBlockX() + ", " + location.getBlockY() + ", " + location.getBlockZ();
    }

    private void msg(Player player, String colour, String key, String ... args) {
        player.sendMessage(colour + this.plugin.getMessageManager().get(player, key, args));
    }

    private void ok(Player player, String key, String ... args) {
        Chat.actionBar(player, "\u00a7a" + this.plugin.getMessageManager().get(player, key, args));
    }
}

