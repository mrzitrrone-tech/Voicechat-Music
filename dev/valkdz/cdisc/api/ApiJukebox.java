/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.block.Block
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.api;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.api.ApiQueue;
import dev.valkdz.cdisc.api.CDiscApi;
import dev.valkdz.cdisc.api.JukeboxControl;
import dev.valkdz.cdisc.api.NowPlaying;
import dev.valkdz.cdisc.api.QueueControl;
import dev.valkdz.cdisc.feature.speaker.SpeakerSettings;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import dev.valkdz.cdisc.jukebox.queue.RepeatMode;
import dev.valkdz.cdisc.util.Tasks;
import java.util.Optional;
import org.bukkit.block.Block;
import org.bukkit.plugin.Plugin;

final class ApiJukebox
implements JukeboxControl {
    private final Main plugin;
    private final Block block;

    ApiJukebox(Main plugin, Block block) {
        this.plugin = plugin;
        this.block = block;
    }

    private static PlaybackManager apm() {
        PlaybackManager apm = CDiscApi.manager();
        if (apm == null) {
            throw new IllegalStateException("CDisc is not enabled");
        }
        return apm;
    }

    private void onBlock(Runnable work) {
        Tasks.inRegion((Plugin)this.plugin, this.block, work);
    }

    @Override
    public Block block() {
        return this.block;
    }

    @Override
    public boolean isActive() {
        return ApiJukebox.apm().hasActiveSession(this.block);
    }

    @Override
    public boolean isPaused() {
        return ApiJukebox.apm().isPaused(this.block);
    }

    @Override
    public Optional<NowPlaying> nowPlaying() {
        return CDiscApi.nowPlaying(this.block);
    }

    @Override
    public int queueSize() {
        return ApiJukebox.apm().queueSize(this.block);
    }

    @Override
    public QueueControl queue() {
        return new ApiQueue(this.plugin, this.block);
    }

    @Override
    public void play(String source) {
        if (source == null || source.isBlank()) {
            throw new IllegalArgumentException("source is empty");
        }
        ApiJukebox.apm().startPlaying(this.block, source.trim());
    }

    @Override
    public void resumeQueue() {
        ApiJukebox.apm();
        this.onBlock(() -> this.plugin.getPlayerActions().startFromIdle(this.block, 0));
    }

    @Override
    public void stop() {
        PlaybackManager apm = ApiJukebox.apm();
        this.onBlock(() -> {
            if (apm.hasActiveSession(this.block)) {
                apm.stopPlaying(this.block, apm.getGeneration(this.block));
            }
        });
    }

    @Override
    public void pause() {
        ApiJukebox.apm().setPaused(this.block, true);
    }

    @Override
    public void resume() {
        ApiJukebox.apm().setPaused(this.block, false);
    }

    @Override
    public void skip() {
        PlaybackManager apm = ApiJukebox.apm();
        this.onBlock(() -> apm.skipToNext(this.block));
    }

    @Override
    public void previous() {
        PlaybackManager apm = ApiJukebox.apm();
        this.onBlock(() -> apm.skipToPrevious(this.block));
    }

    @Override
    public void seek(long positionMs) {
        ApiJukebox.apm().seekTo(this.block, positionMs);
    }

    @Override
    public JukeboxControl.Repeat repeat() {
        return JukeboxControl.Repeat.valueOf(ApiJukebox.apm().getRepeatMode(this.block).name());
    }

    @Override
    public void repeat(JukeboxControl.Repeat mode) {
        ApiJukebox.apm().setRepeatMode(this.block, RepeatMode.valueOf(mode.name()));
    }

    @Override
    public boolean shuffle() {
        return ApiJukebox.apm().isShuffle(this.block);
    }

    @Override
    public void shuffle(boolean on) {
        ApiJukebox.apm().setShuffle(this.block, on);
    }

    @Override
    public int volume() {
        return SpeakerSettings.of(this.block).volume();
    }

    @Override
    public void volume(int volume) {
        ApiJukebox.apm();
        this.onBlock(() -> this.plugin.getPlayerActions().setSpeakerVolume(this.block, volume));
    }
}

