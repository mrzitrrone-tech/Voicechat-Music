/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Material
 *  org.bukkit.block.Block
 *  org.bukkit.entity.Player
 *  org.bukkit.inventory.ItemStack
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.api;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.api.ApiDiscs;
import dev.valkdz.cdisc.api.ApiGui;
import dev.valkdz.cdisc.api.ApiJukebox;
import dev.valkdz.cdisc.api.ApiPlayer;
import dev.valkdz.cdisc.api.DiscInfo;
import dev.valkdz.cdisc.api.GuiControl;
import dev.valkdz.cdisc.api.JukeboxControl;
import dev.valkdz.cdisc.api.NowPlaying;
import dev.valkdz.cdisc.api.PlayerSettings;
import dev.valkdz.cdisc.api.QueueControl;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import dev.valkdz.cdisc.util.Tasks;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

public final class CDiscApi {
    private CDiscApi() {
    }

    public static boolean isEnabled() {
        Main plugin = Main.getInstance();
        return plugin != null && plugin.isEnabled();
    }

    public static boolean isVoiceReady() {
        PlaybackManager manager = CDiscApi.manager();
        return manager != null && manager.hasVoiceBackend();
    }

    public static Optional<NowPlaying> nowPlaying(Block jukebox) {
        PlaybackManager manager = CDiscApi.manager();
        if (manager == null || jukebox == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(manager.nowPlaying(jukebox));
    }

    public static Optional<NowPlaying> audibleTo(Player player) {
        PlaybackManager manager = CDiscApi.manager();
        if (manager == null || player == null) {
            return Optional.empty();
        }
        Block nearest = manager.nearestAudible(player.getLocation());
        return nearest == null ? Optional.empty() : Optional.ofNullable(manager.nowPlaying(nearest));
    }

    public static Set<Block> playingJukeboxes() {
        PlaybackManager manager = CDiscApi.manager();
        return manager == null ? Set.of() : Set.copyOf(manager.activeBlocks());
    }

    public static JukeboxControl jukebox(Block jukebox) {
        Main plugin = CDiscApi.enabled();
        if (jukebox == null || jukebox.getType() != Material.JUKEBOX) {
            throw new IllegalArgumentException("not a jukebox: " + String.valueOf(jukebox));
        }
        return new ApiJukebox(plugin, jukebox);
    }

    public static QueueControl queue(Block jukebox) {
        return CDiscApi.jukebox(jukebox).queue();
    }

    public static GuiControl gui() {
        return new ApiGui(CDiscApi.enabled());
    }

    public static PlayerSettings player(Player player) {
        return new ApiPlayer(CDiscApi.enabled(), Objects.requireNonNull(player, "player"));
    }

    public static CompletableFuture<ItemStack> createDisc(String source) {
        return CDiscApi.createDisc(source, null, null);
    }

    public static CompletableFuture<ItemStack> createDisc(String source, String title, String author) {
        Main plugin = CDiscApi.enabled();
        return ApiDiscs.resolve(source, title, author, 1).thenApply(tracks -> ApiDiscs.item((ApiDiscs.Track)tracks.get(0), ApiDiscs.material(plugin), false));
    }

    public static Optional<DiscInfo> readDisc(ItemStack item) {
        return ApiDiscs.read(item);
    }

    public static List<String> localTracks() {
        Main plugin = Main.getInstance();
        if (plugin == null || !plugin.isEnabled() || !plugin.getLocalMusic().isEnabled()) {
            return List.of();
        }
        return List.copyOf(plugin.getLocalMusic().index());
    }

    public static void reload() {
        Main plugin = CDiscApi.enabled();
        Tasks.global((Plugin)plugin, plugin::reloadEverything);
    }

    private static Main enabled() {
        Main plugin = Main.getInstance();
        if (plugin == null || !plugin.isEnabled()) {
            throw new IllegalStateException("CDisc is not enabled");
        }
        return plugin;
    }

    static PlaybackManager manager() {
        Main plugin = Main.getInstance();
        return plugin == null || !plugin.isEnabled() ? null : plugin.getAudioPlayerManager();
    }
}

