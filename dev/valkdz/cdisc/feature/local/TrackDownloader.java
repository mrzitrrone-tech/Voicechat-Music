/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.command.CommandSender
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.feature.local;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.audio.player.AudioLoadResultHandler;
import dev.valkdz.cdisc.audio.player.AudioPlaylist;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.AudioTrackInfo;
import dev.valkdz.cdisc.audio.player.LoadException;
import dev.valkdz.cdisc.audio.source.TrackLoader;
import dev.valkdz.cdisc.disc.LoadDiagnosis;
import dev.valkdz.cdisc.disc.SearchQuery;
import dev.valkdz.cdisc.disc.SearchResults;
import dev.valkdz.cdisc.feature.local.LocalDownloader;
import dev.valkdz.cdisc.feature.local.LocalMusicLibrary;
import dev.valkdz.cdisc.util.Tasks;
import java.text.Normalizer;
import java.util.List;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

public final class TrackDownloader {
    private final Main plugin;

    public TrackDownloader(Main plugin) {
        this.plugin = plugin;
    }

    public void download(CommandSender sender, String query, String desiredName) {
        SearchQuery parsed = SearchQuery.parse(query);
        TrackLoader loader = this.plugin.getAudioPlayerManager().getTrackLoader();
        if (LocalMusicLibrary.isLocalQuery(parsed.text())) {
            sender.sendMessage("\u00a7c" + this.message(sender, "download.already_local", new Object[0]));
            return;
        }
        String resolved = loader.resolveQuery(parsed.text());
        if (resolved == null) {
            sender.sendMessage("\u00a7c" + this.message(sender, "lavaplayer.track.invalid_query", new Object[0]));
            return;
        }
        if (TrackLoader.isSearch(resolved)) {
            int ceiling = this.plugin.cdiscConfig().getSearchMaxResults(TrackLoader.sourceIdOf(parsed.text()));
            int wanted = parsed.requestedResults() == 0 ? this.plugin.cdiscConfig().getSearchDefaultResults() : parsed.requestedResults();
            this.search(sender, parsed.text(), resolved, Math.min(wanted, ceiling));
            return;
        }
        this.fetch(sender, parsed.text(), resolved, desiredName);
    }

    private void fetch(final CommandSender sender, final String query, final String resolved, final String desiredName) {
        sender.sendMessage("\u00a7e" + this.message(sender, "download.started", new Object[0]));
        this.plugin.getAudioPlayerManager().getTrackLoader().load(resolved, null, null, null, new AudioLoadResultHandler(){
            final /* synthetic */ TrackDownloader this$0;
            {
                this.this$0 = this$0;
            }

            @Override
            public void trackLoaded(AudioTrack track) {
                this.this$0.save(sender, track, resolved, desiredName);
            }

            @Override
            public void playlistLoaded(AudioPlaylist playlist) {
                List<AudioTrack> tracks = playlist.getTracks();
                if (tracks.isEmpty()) {
                    this.noMatches();
                    return;
                }
                this.trackLoaded(tracks.get(0));
                int rest = tracks.size() - 1;
                if (rest > 0) {
                    this.this$0.onServerThread(sender, () -> sender.sendMessage("\u00a7e" + this.this$0.message(sender, "playlist.truncated", String.valueOf(rest))));
                }
            }

            @Override
            public void noMatches() {
                String hint = LoadDiagnosis.explain(this.this$0.plugin, TrackDownloader.asPlayer(sender), query);
                this.this$0.onServerThread(sender, () -> {
                    sender.sendMessage("\u00a7c" + this.this$0.message(sender, "lavaplayer.track.notfound", new Object[0]));
                    if (hint != null) {
                        sender.sendMessage("\u00a77" + hint);
                    }
                });
            }

            @Override
            public void loadFailed(LoadException e) {
                this.this$0.onServerThread(sender, () -> sender.sendMessage("\u00a7c" + this.this$0.message(sender, "lavaplayer.track.error", String.valueOf(e.getMessage()))));
            }
        });
    }

    private void search(final CommandSender sender, final String query, String resolved, final int limit) {
        sender.sendMessage("\u00a7e" + this.message(sender, "lavaplayer.track.loading", new Object[0]));
        this.plugin.getAudioPlayerManager().getTrackLoader().loadItem(resolved, new AudioLoadResultHandler(){
            final /* synthetic */ TrackDownloader this$0;
            {
                this.this$0 = this$0;
            }

            @Override
            public void trackLoaded(AudioTrack track) {
                this.offer(track);
            }

            @Override
            public void playlistLoaded(AudioPlaylist playlist) {
                List<AudioTrack> results = playlist.getTracks();
                if (results.isEmpty()) {
                    this.noMatches();
                    return;
                }
                if (results.size() == 1) {
                    this.offer(results.get(0));
                    return;
                }
                List<SearchResults.Entry> shown = results.stream().limit(limit).map(found -> new SearchResults.Entry((AudioTrack)found, found.getInfo().title, TrackDownloader.addressOf(found, query))).toList();
                this.this$0.onServerThread(sender, () -> this.this$0.plugin.getSearchResults().show(sender, query, shown, SearchResults.Kind.DOWNLOAD));
            }

            private void offer(AudioTrack only) {
                this.this$0.onServerThread(sender, () -> this.this$0.pick(sender, only, TrackDownloader.addressOf(only, query), null));
            }

            @Override
            public void noMatches() {
                String hint = LoadDiagnosis.explain(this.this$0.plugin, TrackDownloader.asPlayer(sender), query);
                this.this$0.onServerThread(sender, () -> {
                    sender.sendMessage("\u00a7c" + this.this$0.message(sender, "lavaplayer.track.notfound", new Object[0]));
                    if (hint != null) {
                        sender.sendMessage("\u00a77" + hint);
                    }
                });
            }

            @Override
            public void loadFailed(LoadException e) {
                this.this$0.onServerThread(sender, () -> sender.sendMessage("\u00a7c" + this.this$0.message(sender, "lavaplayer.track.error", String.valueOf(e.getMessage()))));
            }
        });
    }

    public void pick(CommandSender sender, AudioTrack track, String address, String desiredName) {
        String name = desiredName != null ? desiredName : (track == null ? null : TrackDownloader.nameOf(track.getInfo()));
        this.fetch(sender, address, address, name);
    }

    private void save(CommandSender sender, AudioTrack track, String address, String desiredName) {
        if (track.getInfo().isStream) {
            this.onServerThread(sender, () -> sender.sendMessage("\u00a7c" + this.message(sender, "download.is_stream", new Object[0])));
            return;
        }
        String name = desiredName != null ? desiredName : TrackDownloader.nameOf(track.getInfo());
        String backend = this.plugin.getAudioPlayerManager().getTrackLoader().backendDownloadUrlFor(address);
        this.plugin.getLocalDownloader().download(track, backend, name, result -> {
            if (result.ok()) {
                sender.sendMessage("\u00a7a" + this.message(sender, "download.done", result.detail()));
                sender.sendMessage("\u00a77" + this.message(sender, "download.hint", "local:" + result.detail()));
                return;
            }
            sender.sendMessage("\u00a7c" + this.message(sender, TrackDownloader.failureKey(result.status()), result.detail() == null ? "?" : result.detail()));
        });
    }

    public static String failureKey(LocalDownloader.Status status) {
        return switch (status) {
            case LocalDownloader.Status.DISABLED -> "download.disabled";
            case LocalDownloader.Status.BAD_URL -> "download.bad_url";
            case LocalDownloader.Status.BLOCKED_ADDRESS -> "download.blocked_address";
            case LocalDownloader.Status.HTTP_ERROR -> "download.http_error";
            case LocalDownloader.Status.TOO_LARGE -> "download.too_large";
            case LocalDownloader.Status.BAD_TYPE -> "download.bad_type";
            case LocalDownloader.Status.NAME_TAKEN -> "download.name_taken";
            case LocalDownloader.Status.NO_STREAM -> "download.no_stream";
            default -> "download.io_error";
        };
    }

    private static String nameOf(AudioTrackInfo info) {
        String author;
        String title = TrackDownloader.usable(info.title) ? info.title.trim() : null;
        String string = author = TrackDownloader.usable(info.author) ? info.author.trim() : null;
        if (title == null) {
            return null;
        }
        String name = author == null ? title : author + " - " + title;
        name = name.replace('/', '-').replace('\\', '-');
        return Normalizer.normalize(name, Normalizer.Form.NFC);
    }

    private static boolean usable(String tag) {
        return tag != null && !tag.isBlank() && !tag.equalsIgnoreCase("Unknown") && !tag.equalsIgnoreCase("Unknown title") && !tag.equalsIgnoreCase("Unknown artist");
    }

    private static String addressOf(AudioTrack track, String query) {
        String uri = track.getInfo().uri;
        return uri == null || uri.isBlank() ? query : uri;
    }

    private static Player asPlayer(CommandSender sender) {
        Player player;
        return sender instanceof Player ? (player = (Player)sender) : null;
    }

    private String message(CommandSender sender, String path, Object ... args) {
        return this.plugin.getMessageManager().get(TrackDownloader.asPlayer(sender), path, args);
    }

    private void onServerThread(CommandSender sender, Runnable action) {
        Player player = TrackDownloader.asPlayer(sender);
        if (player == null) {
            action.run();
            return;
        }
        Tasks.onEntity((Plugin)this.plugin, (Entity)player, action);
    }
}

