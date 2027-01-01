/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Material
 *  org.bukkit.block.Block
 *  org.bukkit.command.CommandSender
 *  org.bukkit.entity.Player
 *  org.bukkit.inventory.ItemStack
 */
package dev.valkdz.cdisc.command;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.config.PlayerPrefs;
import dev.valkdz.cdisc.disc.ItemUtils;
import dev.valkdz.cdisc.feature.portable.PortableJukeboxManager;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import dev.valkdz.cdisc.jukebox.queue.RepeatMode;
import dev.valkdz.cdisc.permission.Action;
import dev.valkdz.cdisc.util.TimeUtils;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class PlayerSubcommand {
    public static final List<String> SUBS = List.of("gui", "pause", "play", "seek", "repeat", "next", "previous", "queue", "status", "info", "scoreboard");
    private static final int TARGET_RANGE = 6;
    private final Main plugin;

    public PlayerSubcommand(Main plugin) {
        this.plugin = plugin;
    }

    public void handle(Player player, String[] args) {
        boolean needsPlayback;
        Block block = this.targetJukebox(player);
        if (block == null) {
            this.msg(player, "\u00a7c", "command.player.no_jukebox");
            return;
        }
        if (!this.plugin.getRegionGuard().require(player, block)) {
            return;
        }
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        String sub = args.length < 2 ? "info" : args[1].toLowerCase(Locale.ROOT);
        boolean bl = needsPlayback = !sub.equals("gui");
        if (needsPlayback && !apm.hasActiveSession(block)) {
            this.msg(player, "\u00a7c", "command.player.not_playing");
            return;
        }
        if (!this.allowed(player, sub)) {
            return;
        }
        switch (sub) {
            case "gui": {
                this.plugin.getPlayerGuiManager().open(player, block);
                break;
            }
            case "queue": {
                this.plugin.getQueueGuiManager().open(player, block);
                break;
            }
            case "pause": {
                apm.setPaused(block, true);
                this.msg(player, "\u00a7e", "command.player.paused");
                break;
            }
            case "play": {
                apm.setPaused(block, false);
                this.msg(player, "\u00a7a", "command.player.resumed");
                break;
            }
            case "next": {
                apm.skipToNext(block);
                break;
            }
            case "previous": 
            case "previos": 
            case "prev": {
                apm.skipToPrevious(block);
                break;
            }
            case "seek": {
                this.seek(player, apm, block, args);
                break;
            }
            case "repeat": {
                this.repeat(player, apm, block, args);
                break;
            }
            case "status": {
                boolean on = this.plugin.getTrackProgressDisplay().toggleWatching(player, block);
                this.msg(player, on ? "\u00a7a" : "\u00a77", on ? "command.player.status_on" : "command.player.status_off");
                break;
            }
            case "info": {
                this.info(player, apm, block);
                break;
            }
            case "scoreboard": {
                this.scoreboard(player, args);
                break;
            }
            default: {
                this.msg(player, "\u00a7c", "command.player.usage");
            }
        }
    }

    private boolean allowed(Player player, String sub) {
        Action action = switch (sub) {
            case "gui" -> Action.PLAYER_GUI;
            case "queue" -> Action.QUEUE_OPEN;
            case "pause" -> Action.PLAYER_PAUSE;
            case "play" -> Action.PLAYER_PLAY;
            case "next" -> Action.PLAYER_NEXT;
            case "previous", "previos", "prev" -> Action.PLAYER_PREVIOUS;
            case "seek" -> Action.PLAYER_SEEK;
            case "repeat" -> Action.PLAYER_REPEAT;
            case "scoreboard" -> Action.LYRICS_SCOREBOARD;
            default -> Action.PLAYER_INFO;
        };
        return this.plugin.getPermissions().require((CommandSender)player, action);
    }

    private Block targetJukebox(Player player) {
        Block looking;
        PortableJukeboxManager.Carry carry = this.plugin.getPortableJukeboxManager().carryOf(player);
        if (carry != null) {
            return carry.origin();
        }
        try {
            looking = player.getTargetBlockExact(6);
        }
        catch (Exception e) {
            looking = null;
        }
        return looking != null && looking.getType() == Material.JUKEBOX ? looking : null;
    }

    private void scoreboard(Player player, String[] args) {
        if (this.plugin.getPortableJukeboxManager() == null || this.plugin.getPortableJukeboxManager().carryOf(player) == null) {
            this.msg(player, "\u00a7c", "command.player.scoreboard_not_carrying");
            return;
        }
        boolean on = args.length > 2 ? PlayerSubcommand.parseToggle(args[2], PlayerPrefs.showsLyricsScoreboard(player)) : !PlayerPrefs.showsLyricsScoreboard(player);
        PlayerPrefs.setLyricsScoreboard(player, on);
        if (!on) {
            this.plugin.getCarriedLyrics().clear(player.getUniqueId());
        }
        this.msg(player, "\u00a7a", on ? "command.player.scoreboard_on" : "command.player.scoreboard_off");
    }

    private static boolean parseToggle(String raw, boolean current) {
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "on", "true", "enable", "enabled", "\u0432\u043a\u043b" -> true;
            case "off", "false", "disable", "disabled", "\u0432\u044b\u043a\u043b" -> false;
            default -> !current;
        };
    }

    private void upNext(Player player, PlaybackManager apm, Block block) {
        if (apm.isShuffle(block)) {
            player.sendMessage("\u00a77" + this.plugin.getMessageManager().get(player, "command.player.up_next_shuffle", new Object[0]));
            return;
        }
        ItemStack next = apm.nextDisc(block);
        if (next == null) {
            player.sendMessage("\u00a78" + this.plugin.getMessageManager().get(player, "command.player.up_next_nothing", new Object[0]));
            return;
        }
        ItemUtils.DiscData data = ItemUtils.readDiscData(next);
        if (data == null || data.title() == null || data.title().isBlank()) {
            player.sendMessage("\u00a77" + this.plugin.getMessageManager().get(player, "command.player.up_next_unnamed", new Object[0]));
            return;
        }
        String author = data.author() == null ? this.plugin.getMessageManager().get(player, "command.player.up_next_unknown_author", new Object[0]) : data.author();
        player.sendMessage("\u00a77" + this.plugin.getMessageManager().track(player, "command.player.up_next", 0, author, data.title()));
    }

    private void seek(Player player, PlaybackManager apm, Block block, String[] args) {
        boolean relative;
        if (args.length < 3) {
            this.msg(player, "\u00a7c", "command.player.seek_usage");
            return;
        }
        if (apm.isLive(block)) {
            player.sendMessage(this.plugin.getMessageManager().get(player, "gui.seek.live_blocked", new Object[0]));
            return;
        }
        String raw = args[2];
        boolean bl = relative = raw.startsWith("+") || raw.startsWith("-");
        if (relative) {
            Long offset = TimeUtils.parseTimecode(raw.substring(1));
            if (offset == null) {
                this.msg(player, "\u00a7c", "command.player.seek_invalid");
                return;
            }
            long delta = raw.startsWith("-") ? -offset.longValue() : offset;
            apm.seek(block, delta);
        } else {
            Long target = TimeUtils.parseTimecode(raw);
            if (target == null) {
                this.msg(player, "\u00a7c", "command.player.seek_invalid");
                return;
            }
            apm.seekTo(block, target);
        }
        PlaybackManager.PlaybackInfo info = apm.getPlaybackInfo(block);
        String at = info == null ? raw : TimeUtils.format(info.position());
        player.sendMessage("\u00a7a" + this.plugin.getMessageManager().get(player, "gui.seek.success", at));
    }

    private void repeat(Player player, PlaybackManager apm, Block block, String[] args) {
        RepeatMode mode;
        if (args.length < 3) {
            mode = apm.cycleRepeat(block);
        } else {
            switch (args[2].toLowerCase(Locale.ROOT)) {
                case "off": {
                    RepeatMode repeatMode = RepeatMode.OFF;
                    break;
                }
                case "track": {
                    RepeatMode repeatMode = RepeatMode.TRACK;
                    break;
                }
                case "queue": {
                    RepeatMode repeatMode = RepeatMode.QUEUE;
                    break;
                }
                default: {
                    RepeatMode repeatMode = mode = null;
                }
            }
            if (mode == null) {
                this.msg(player, "\u00a7c", "command.player.repeat_usage");
                return;
            }
            apm.setRepeatMode(block, mode);
        }
        String name = this.plugin.getMessageManager().get(player, "command.player.repeat_" + mode.name().toLowerCase(Locale.ROOT), new Object[0]);
        player.sendMessage("\u00a7a" + this.plugin.getMessageManager().get(player, "command.player.repeat_set", name));
    }

    private void info(Player player, PlaybackManager apm, Block block) {
        PlaybackManager.PlaybackInfo info = apm.getPlaybackInfo(block);
        if (info == null) {
            this.msg(player, "\u00a7c", "command.player.not_playing");
            return;
        }
        String progress = info.live() ? this.plugin.getMessageManager().get(player, "command.player.info_live", new Object[0]) : TimeUtils.formatProgress(info.position(), info.duration());
        player.sendMessage("\u00a7a" + this.plugin.getMessageManager().track(player, "command.player.info", 0, info.author(), info.title(), progress));
        this.upNext(player, apm, block);
    }

    public List<String> complete(String[] args) {
        if (args.length == 2) {
            return SUBS.stream().filter(s -> s.startsWith(args[1].toLowerCase(Locale.ROOT))).sorted().toList();
        }
        if (args.length == 3 && args[1].equalsIgnoreCase("scoreboard")) {
            return Stream.of("on", "off").filter(s -> s.startsWith(args[2].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 3 && args[1].equalsIgnoreCase("repeat")) {
            return Stream.of("off", "track", "queue").filter(s -> s.startsWith(args[2].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 3 && args[1].equalsIgnoreCase("seek")) {
            return List.of("MM:SS", "+30", "-30");
        }
        return List.of();
    }

    private void msg(Player player, String colour, String key) {
        player.sendMessage(colour + this.plugin.getMessageManager().get(player, key, new Object[0]));
    }
}

