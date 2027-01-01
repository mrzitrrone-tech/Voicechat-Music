/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.block.Block
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.gui;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.config.PlayerPrefs;
import dev.valkdz.cdisc.feature.karaoke.TrackVersions;
import dev.valkdz.cdisc.feature.lyrics.LyricsMode;
import dev.valkdz.cdisc.feature.lyrics.LyricsPrefs;
import dev.valkdz.cdisc.feature.speaker.SpeakerSettings;
import dev.valkdz.cdisc.gui.PlayerGuiManager;
import dev.valkdz.cdisc.jukebox.BeaconUtils;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import dev.valkdz.cdisc.jukebox.queue.DiscQueue;
import dev.valkdz.cdisc.jukebox.queue.RepeatMode;
import dev.valkdz.cdisc.util.Chat;
import dev.valkdz.cdisc.util.Tasks;
import dev.valkdz.cdisc.util.TimeUtils;
import java.util.Locale;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

public final class PlayerActions {
    private final Main plugin;

    public PlayerActions(Main plugin) {
        this.plugin = plugin;
    }

    private PlaybackManager audio() {
        return this.plugin.getAudioPlayerManager();
    }

    private String message(Player player, String key, Object ... args) {
        return this.plugin.getMessageManager().get(player, key, args);
    }

    public void startFromIdle(Block block, int direction) {
        PlaybackManager apm = this.audio();
        DiscQueue queue = apm.getQueue(block);
        if (queue != null && !queue.isEmpty()) {
            int index;
            int current = queue.getCurrentIndex();
            switch (direction) {
                case 1: {
                    int n = queue.nextFilledAfter(current);
                    break;
                }
                case -1: {
                    int n = queue.prevFilledBefore(current);
                    break;
                }
                default: {
                    int n = index = current >= 0 && queue.getSlot(current) != null ? current : queue.firstFilled();
                }
            }
            if (index < 0) {
                int n = index = direction < 0 ? queue.lastFilled() : queue.firstFilled();
            }
            if (index >= 0) {
                apm.playQueueEntry(block, index);
                return;
            }
        }
        apm.playInsertedDisc(block);
    }

    public void togglePause(Block block) {
        this.audio().togglePause(block);
    }

    public void skipToNext(Block block) {
        this.audio().skipToNext(block);
    }

    public void skipToPrevious(Block block) {
        this.audio().skipToPrevious(block);
    }

    public void cycleRepeat(Block block) {
        this.audio().cycleRepeat(block);
    }

    public void setRepeat(Block block, String mode) {
        for (RepeatMode candidate : RepeatMode.values()) {
            if (!candidate.name().equals(mode)) continue;
            this.audio().setRepeatMode(block, candidate);
            return;
        }
    }

    public boolean seek(Player player, Block block, boolean forward) {
        if (this.audio().isLive(block)) {
            player.sendMessage(this.message(player, "gui.seek.live_blocked", new Object[0]));
            return false;
        }
        this.audio().seek(block, forward ? PlayerGuiManager.seekStepMs() : -PlayerGuiManager.seekStepMs());
        return true;
    }

    public boolean seekTo(Player player, Block block, long positionMs) {
        if (this.audio().isLive(block)) {
            player.sendMessage(this.message(player, "gui.seek.live_blocked", new Object[0]));
            return false;
        }
        this.audio().seekTo(block, Math.max(0L, positionMs));
        return true;
    }

    public boolean seekToTimecode(Player player, Block block, String text) {
        Long position = TimeUtils.parseTimecode(text);
        if (position == null) {
            player.sendMessage(this.message(player, "gui.seek.invalid", new Object[0]));
            return false;
        }
        return this.seekTo(player, block, position);
    }

    public boolean enterChatSeek(Player player, Block block) {
        if (this.audio().isLive(block)) {
            player.sendMessage(this.message(player, "gui.seek.live_blocked", new Object[0]));
            return false;
        }
        this.plugin.getPlayerGuiManager().enterChatSeekMode(player, block);
        return true;
    }

    public void toggleShuffle(Player player, Block block) {
        boolean on = this.audio().toggleShuffle(block);
        Chat.actionBar(player, "\u00a7a" + this.message(player, on ? "gui.shuffle_on.name" : "gui.shuffle_off.name", new Object[0]));
    }

    public void stepSpeakerVolume(Block block, boolean up) {
        SpeakerSettings settings = SpeakerSettings.of(block);
        int step = up ? 10 : -10;
        SpeakerSettings.store(block, settings.withVolume(SpeakerSettings.clampVolume(settings.volume() + step)));
        this.audio().applySpeakerSettings(block);
    }

    public void stepLocalVolume(Player player, Block block, boolean up) {
        int now = PlayerPrefs.effectiveLocalVolume(player, SpeakerSettings.of(block).volume());
        int step = up ? 10 : -10;
        PlayerPrefs.setLocalVolume(player, SpeakerSettings.clampVolume(now + step));
        this.audio().applyCarrierVolume(block);
    }

    public void setSpeakerVolume(Block block, int volume) {
        SpeakerSettings settings = SpeakerSettings.of(block);
        SpeakerSettings.store(block, settings.withVolume(SpeakerSettings.clampVolume(volume)));
        this.audio().applySpeakerSettings(block);
    }

    public void setLocalVolume(Player player, Block block, int volume) {
        PlayerPrefs.setLocalVolume(player, SpeakerSettings.clampVolume(volume));
        this.audio().applyCarrierVolume(block);
    }

    public void followJukeboxVolume(Player player, Block block) {
        PlayerPrefs.setLocalVolume(player, -1);
        this.audio().applyCarrierVolume(block);
    }

    public void cycleBeaconLevel(Block block) {
        int maxLevel = BeaconUtils.maxRangeLevel(BeaconUtils.beaconTierBelow(block));
        if (maxLevel < 1) {
            return;
        }
        int next = this.audio().getBeaconRangeLevel(block) + 1;
        if (next > maxLevel) {
            next = 0;
        }
        this.audio().setBeaconRangeLevel(block, next);
    }

    public boolean pickUp(Player player, Block block) {
        if (this.plugin.getPortableJukeboxManager().pickUp(player, block)) {
            return true;
        }
        player.sendMessage("\u00a7c" + this.message(player, "portable.cannot_pick_up", new Object[0]));
        return false;
    }

    public void toggleTrackMessages(Player player) {
        this.setTrackMessages(player, !PlayerPrefs.showsTrackMessages(player));
    }

    public void setTrackMessages(Player player, boolean on) {
        PlayerPrefs.setTrackMessages(player, on);
        Chat.actionBar(player, "\u00a7a" + this.message(player, on ? "gui.track_messages.enabled" : "gui.track_messages.disabled", new Object[0]));
    }

    public void cycleVersion(Player player, Block block, boolean forward) {
        TrackVersions versions = this.plugin.getTrackVersions();
        if (versions == null || !versions.isEnabled()) {
            return;
        }
        TrackVersions.Switch result = versions.cycle(block, forward, switched -> {
            TrackVersions.View view = versions.view(block);
            this.plugin.getPlayerGuiManager().refreshViewers(block);
            if (view == null || !player.isOnline()) {
                return;
            }
            String text = switched != false ? "\u00a7a" + this.message(player, "gui.versions.now", this.versionName(player, view.active())) : "\u00a7c" + this.message(player, "gui.versions.failed", new Object[0]);
            Tasks.onEntity((Plugin)this.plugin, (Entity)player, () -> Chat.actionBar(player, text));
        });
        switch (result) {
            case STARTED: {
                this.plugin.getPlayerGuiManager().refreshViewers(block);
                break;
            }
            case NOT_READY: {
                Chat.actionBar(player, "\u00a77" + this.message(player, "gui.versions.searching", new Object[0]));
                break;
            }
            case NOTHING_ELSE: {
                Chat.actionBar(player, "\u00a77" + this.message(player, "gui.versions.none", new Object[0]));
                break;
            }
        }
    }

    public String versionName(Player player, TrackVersions.Kind kind) {
        return this.message(player, "gui.versions." + kind.name().toLowerCase(Locale.ROOT), new Object[0]);
    }

    public void cycleLyrics(Player player, Block block, boolean forward) {
        if (!this.plugin.cdiscConfig().isLyricsEnabled()) {
            return;
        }
        LyricsMode current = LyricsPrefs.mode(player);
        this.setLyrics(player, block, forward ? current.next() : current.previous());
    }

    public void setLyrics(Player player, Block block, LyricsMode mode) {
        if (!this.plugin.cdiscConfig().isLyricsEnabled()) {
            return;
        }
        this.chooseLyrics(player, mode);
        Chat.actionBar(player, "\u00a7a" + this.message(player, "gui.lyrics.mode_set", this.message(player, mode.messageKey(), new Object[0])));
        if (mode.showsLyrics()) {
            this.plugin.getLyricsDisplay().announce(player, block);
        }
    }

    public void chooseLyrics(Player player, LyricsMode mode) {
        LyricsPrefs.setMode(player, mode);
        this.plugin.presetChanged(player);
    }

    public void openQueue(Player player, Block block) {
        this.plugin.getQueueGuiManager().open(player, block);
    }

    public void setCrossfade(Block block, boolean on) {
        if (this.plugin.getAudioPlayerManager().crossfadeSeconds() <= 0) {
            return;
        }
        DiscQueue queue = this.plugin.getAudioPlayerManager().getOrCreateQueue(block);
        if (queue.isCrossfade() != on) {
            queue.setCrossfade(on);
        }
    }

    public void toggleCrossfade(Block block) {
        DiscQueue queue = this.plugin.getAudioPlayerManager().getQueue(block);
        this.setCrossfade(block, queue != null && !queue.isCrossfade());
    }

    public void openMyLyricsLook(Player player) {
        if (!this.plugin.cdiscConfig().isLyricsEnabled()) {
            return;
        }
        this.plugin.getLyricsGuiManager().openPreset(player);
    }

    public void openSpeakerSettings(Player player, Block block) {
        if (this.plugin.getSpeakerGroupManager().groupAt(block) != null) {
            return;
        }
        this.plugin.getPairGuiManager().openSettings(player, block, block);
    }

    public void openPair(Player player, Block block) {
        if (!this.plugin.cdiscConfig().isSpeakerGroupEnabled()) {
            return;
        }
        if (this.plugin.getSpeakerGroupManager().groupAt(block) != null) {
            this.plugin.getPairGuiManager().openManage(player, block);
        } else {
            this.plugin.getPairGuiManager().promptForName(player, block);
        }
    }
}

