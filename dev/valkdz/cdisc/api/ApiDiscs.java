/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Material
 *  org.bukkit.inventory.ItemStack
 */
package dev.valkdz.cdisc.api;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.api.CDiscApi;
import dev.valkdz.cdisc.api.DiscInfo;
import dev.valkdz.cdisc.api.QueueException;
import dev.valkdz.cdisc.audio.player.AudioLoadResultHandler;
import dev.valkdz.cdisc.audio.player.AudioPlaylist;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.AudioTrackInfo;
import dev.valkdz.cdisc.audio.player.LoadException;
import dev.valkdz.cdisc.audio.source.TrackLoader;
import dev.valkdz.cdisc.audio.source.youtube.SabrResolver;
import dev.valkdz.cdisc.disc.ItemUtils;
import dev.valkdz.cdisc.feature.local.LocalTrackSettings;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

final class ApiDiscs {
    private ApiDiscs() {
    }

    static CompletableFuture<List<Track>> resolve(String source, final String title, final String author, final int max) {
        final CompletableFuture<List<Track>> result = new CompletableFuture<List<Track>>();
        PlaybackManager apm = CDiscApi.manager();
        if (apm == null) {
            result.completeExceptionally(new QueueException(QueueException.Reason.CDISC_DISABLED, "CDisc is not enabled"));
            return result;
        }
        if (source == null || source.isBlank()) {
            result.completeExceptionally(new QueueException(QueueException.Reason.NO_MATCH, "source is empty"));
            return result;
        }
        final String query = source.trim();
        TrackLoader loader = apm.getTrackLoader();
        String resolved = loader.resolvePlaylistQuery(query);
        if (resolved == null) {
            result.completeExceptionally(new QueueException(QueueException.Reason.NO_MATCH, "Nothing matches " + query));
            return result;
        }
        loader.loadForDisc(resolved, new AudioLoadResultHandler(){

            @Override
            public void trackLoaded(AudioTrack track) {
                result.complete(List.of(ApiDiscs.describe(track, query, title, author)));
            }

            @Override
            public void playlistLoaded(AudioPlaylist playlist) {
                List<AudioTrack> tracks = playlist.getTracks();
                if (tracks.isEmpty()) {
                    this.noMatches();
                    return;
                }
                if (playlist.isSearchResult()) {
                    AudioTrack pick = playlist.getSelectedTrack() != null ? playlist.getSelectedTrack() : tracks.get(0);
                    result.complete(List.of(ApiDiscs.describe(pick, null, title, author)));
                    return;
                }
                ArrayList<Track> out = new ArrayList<Track>();
                for (AudioTrack track : tracks) {
                    if (out.size() >= max) break;
                    out.add(ApiDiscs.describe(track, null, null, null));
                }
                result.complete(out);
            }

            @Override
            public void noMatches() {
                result.completeExceptionally(new QueueException(QueueException.Reason.NO_MATCH, "Nothing matches " + query));
            }

            @Override
            public void loadFailed(LoadException e) {
                result.completeExceptionally(new QueueException(QueueException.Reason.FAILED, String.valueOf(e.getMessage()), e));
            }
        });
        return result;
    }

    private static Track describe(AudioTrack track, String query, String title, String author) {
        String shownTitle;
        AudioTrackInfo info = track.getInfo();
        Main cdisc = Main.getInstance();
        String address = cdisc.getLocalMusic().addressOf(track);
        if (address == null) {
            String string = address = info.uri != null && !info.uri.isBlank() ? info.uri : query;
        }
        if (address == null) {
            address = info.identifier;
        }
        String ownTitle = ApiDiscs.usable(info.title) ? info.title : "No name";
        String ownAuthor = ApiDiscs.usable(info.author) ? info.author : "Unknown";
        LocalTrackSettings.Shown shown = cdisc.getLocalMusic().shown(address, ownTitle, ownAuthor);
        String string = title != null ? title : (shownTitle = shown.title() != null ? shown.title() : ownTitle);
        String shownAuthor = author != null ? author : (shown.author() != null ? shown.author() : ownAuthor);
        long length = info.isStream || info.length == Long.MAX_VALUE ? 0L : info.length;
        return new Track(address, ApiDiscs.nfc(shownTitle), ApiDiscs.nfc(shownAuthor), length, info.isStream);
    }

    private static boolean usable(String tag) {
        return tag != null && !tag.isBlank() && !tag.equals("Unknown title") && !tag.equals("Unknown artist");
    }

    private static String nfc(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFC);
    }

    static Material material(Main plugin) {
        Material material = Material.matchMaterial((String)plugin.cdiscConfig().getApiDiscMaterial().trim());
        return material != null && ItemUtils.isDisc(new ItemStack(material)) ? material : Material.MUSIC_DISC_13;
    }

    static ItemStack item(Track track, Material material, boolean locked) {
        ItemStack item = new ItemStack(material);
        ItemUtils.Hint hint = ApiDiscs.hintFor(track);
        ItemUtils.saveTrackToDisc(null, item, track.address(), null, track.title(), track.author(), null, hint);
        if (locked) {
            ItemUtils.lock(item);
        }
        return item;
    }

    private static ItemUtils.Hint hintFor(Track track) {
        String videoId = SabrResolver.videoIdOf(track.address());
        PlaybackManager apm = CDiscApi.manager();
        if (videoId != null) {
            return apm == null ? null : apm.getTrackLoader().hintFor(videoId);
        }
        return new ItemUtils.Hint(null, track.lengthMs(), track.live(), null, System.currentTimeMillis(), null);
    }

    static Optional<DiscInfo> read(ItemStack item) {
        ItemUtils.DiscData data = ItemUtils.readDiscData(item);
        if (data == null || !ItemUtils.isDisc(item)) {
            return Optional.empty();
        }
        ItemUtils.Hint hint = data.hint();
        return Optional.of(new DiscInfo(data.query(), data.title(), data.author(), hint == null ? 0L : hint.lengthMs(), hint != null && hint.live(), ItemUtils.isLocked(item)));
    }

    record Track(String address, String title, String author, long lengthMs, boolean live) {
    }
}

