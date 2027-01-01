/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.entity.Player
 */
package dev.valkdz.cdisc.disc;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.audio.source.DiscordSource;
import dev.valkdz.cdisc.audio.source.TrackLoader;
import dev.valkdz.cdisc.audio.source.youtube.SabrResolver;
import dev.valkdz.cdisc.config.Config;
import dev.valkdz.cdisc.feature.local.LocalMusicLibrary;
import java.util.Locale;
import org.bukkit.entity.Player;

public final class LoadDiagnosis {
    private LoadDiagnosis() {
    }

    public static String explain(Main plugin, Player player, String query) {
        if (query == null || query.isBlank()) {
            return null;
        }
        Config config = plugin.cdiscConfig();
        String q = query.trim();
        String lower = q.toLowerCase(Locale.ROOT);
        if (LocalMusicLibrary.isLocalQuery(q)) {
            LocalMusicLibrary library = plugin.getLocalMusic();
            if (library == null || !library.isEnabled()) {
                return LoadDiagnosis.msg(plugin, player, "diagnose.local_off", new Object[0]);
            }
            if (library.index().isEmpty()) {
                return LoadDiagnosis.msg(plugin, player, "diagnose.local_empty", library.root().toString());
            }
            return null;
        }
        if (lower.contains("open.spotify.com") || lower.startsWith("spotify:")) {
            return LoadDiagnosis.spotifyHint(plugin, player, config);
        }
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            boolean youtube;
            boolean bl = youtube = lower.contains("youtube.com") || lower.contains("youtu.be");
            if (youtube) {
                String videoId = SabrResolver.videoIdOf(q);
                if (videoId == null && !lower.contains("list=")) {
                    return null;
                }
                if (plugin.getAudioPlayerManager().getTrackLoader().isMissing(videoId)) {
                    return null;
                }
                return LoadDiagnosis.youtubeHint(plugin, player, config);
            }
            if (lower.contains("twitch.tv")) {
                return config.isTwitchEnabled() ? null : LoadDiagnosis.msg(plugin, player, "diagnose.source_off", "twitch");
            }
            if (DiscordSource.isDiscordUrl(q)) {
                if (!config.isDiscordEnabled() && !config.isHttpEnabled()) {
                    return LoadDiagnosis.msg(plugin, player, "diagnose.source_off", "discord");
                }
                return DiscordSource.hasExpired(q) ? LoadDiagnosis.msg(plugin, player, "diagnose.discord_expired", new Object[0]) : null;
            }
            if (!config.isHttpEnabled()) {
                return LoadDiagnosis.msg(plugin, player, "diagnose.http_off", new Object[0]);
            }
            return null;
        }
        if (lower.startsWith("sp:")) {
            if (!TrackLoader.spotifySearchable(config)) {
                return LoadDiagnosis.youtubeHint(plugin, player, config);
            }
            return LoadDiagnosis.keyed(plugin, player, config.isSpotifyEnabled(), LoadDiagnosis.has(config.getSpotifyClientId()) && LoadDiagnosis.has(config.getSpotifyClientSecret()), "spotify");
        }
        if (lower.startsWith("ym:")) {
            return LoadDiagnosis.keyed(plugin, player, config.isYandexMusicEnabled(), LoadDiagnosis.has(config.getYandexMusicBackendUrl()) || LoadDiagnosis.has(config.getYandexMusicAccessToken()), "yandex-music");
        }
        if (lower.startsWith("vk:")) {
            return LoadDiagnosis.keyed(plugin, player, config.isVkMusicEnabled(), LoadDiagnosis.has(config.getVkMusicBackendUrl()) || LoadDiagnosis.has(config.getVkMusicUserToken()), "vk-music");
        }
        if (lower.startsWith("sc:")) {
            return config.isSoundcloudEnabled() ? null : LoadDiagnosis.msg(plugin, player, "diagnose.source_off", "soundcloud");
        }
        if (lower.startsWith("tt:")) {
            return config.isTiktokEnabled() ? null : LoadDiagnosis.msg(plugin, player, "diagnose.source_off", "tiktok");
        }
        return LoadDiagnosis.youtubeHint(plugin, player, config);
    }

    private static String youtubeHint(Main plugin, Player player, Config config) {
        if (!config.isYoutubeEnabled()) {
            return LoadDiagnosis.msg(plugin, player, "diagnose.source_off", "youtube");
        }
        boolean poToken = LoadDiagnosis.has(config.getPOtoken()) && LoadDiagnosis.has(config.getVisitorData());
        boolean backend = LoadDiagnosis.has(config.getPoTokenBackendUrl());
        if (poToken || backend) {
            return null;
        }
        return LoadDiagnosis.msg(plugin, player, "diagnose.youtube_po_token", new Object[0]);
    }

    private static String spotifyHint(Main plugin, Player player, Config config) {
        if (!config.isSpotifyEnabled()) {
            return LoadDiagnosis.msg(plugin, player, "diagnose.source_off", "spotify");
        }
        boolean own = LoadDiagnosis.has(config.getSpotifyClientId()) && LoadDiagnosis.has(config.getSpotifyClientSecret());
        boolean backend = LoadDiagnosis.has(config.getPoTokenBackendUrl());
        return own || backend ? null : LoadDiagnosis.msg(plugin, player, "diagnose.spotify_unresolvable", new Object[0]);
    }

    private static String keyed(Main plugin, Player player, boolean enabled, boolean hasKey, String name) {
        if (!enabled) {
            return LoadDiagnosis.msg(plugin, player, "diagnose.source_off", name);
        }
        if (!hasKey) {
            return LoadDiagnosis.msg(plugin, player, "diagnose.source_no_key", name);
        }
        return null;
    }

    private static String msg(Main plugin, Player player, String path, Object ... args) {
        return plugin.getMessageManager().get(player, path, args);
    }

    private static boolean has(String value) {
        return value != null && !value.isBlank();
    }
}

