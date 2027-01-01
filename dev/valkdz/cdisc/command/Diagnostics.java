/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.command;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.audio.source.youtube.YoutubeAccount;
import dev.valkdz.cdisc.config.Config;
import dev.valkdz.cdisc.feature.local.LocalMusicLibrary;
import dev.valkdz.cdisc.feature.lyrics.HologramPresets;
import dev.valkdz.cdisc.feature.lyrics.LyricsDisplay;
import dev.valkdz.cdisc.util.NetProxy;
import dev.valkdz.cdisc.util.Tasks;
import java.util.ArrayList;
import java.util.List;

final class Diagnostics {
    private Diagnostics() {
    }

    static List<String> report(Main plugin) {
        Config config = plugin.cdiscConfig();
        ArrayList<String> out = new ArrayList<String>();
        out.add("&6CDisc " + plugin.getDescription().getVersion() + " &7\u2014 what works right now");
        if (Tasks.isFolia()) {
            out.add("&7Folia: every jukebox, hologram and screen is driven by the region that owns it.");
        }
        out.add("");
        out.add("&fServer's own files");
        LocalMusicLibrary library = plugin.getLocalMusic();
        if (library != null && library.isEnabled()) {
            int count = library.index().size();
            out.add(Diagnostics.line(State.READY, "local:", count + " file(s) in " + String.valueOf(library.root())));
            if (count == 0) {
                out.add("  &7Drop an .mp3 in that folder and it's playable at once \u2014");
                out.add("  &7no keys, no account, nothing to configure.");
            }
        } else {
            out.add(Diagnostics.line(State.OFF, "local:", "switched off in sources.yml"));
        }
        if (config.isDownloadEnabled()) {
            long mb = config.getDownloadMaxBytes() / 0x100000L;
            out.add(Diagnostics.line(State.READY, "/cdisc download", "up to " + mb + " MB per file"));
        } else {
            out.add(Diagnostics.line(State.OFF, "/cdisc download", "switched off in sources.yml"));
        }
        String proxy = NetProxy.address();
        if (proxy != null) {
            out.add("");
            out.add(Diagnostics.line(State.READY, "proxy", "every request goes out through " + proxy));
        }
        out.add("");
        out.add("&fOnline sources");
        out.add(Diagnostics.source(config.isSoundcloudEnabled(), true, "soundcloud", "sc:", null));
        if (config.isSpotifyEnabled() && config.isYoutubeEnabled() && (!Diagnostics.has(config.getSpotifyClientId()) || !Diagnostics.has(config.getSpotifyClientSecret()))) {
            out.add(Diagnostics.line(State.READY, "spotify (sp:)", "no key \u2014 searches YouTube instead"));
        } else {
            out.add(Diagnostics.source(config.isSpotifyEnabled(), Diagnostics.has(config.getSpotifyClientId()) && Diagnostics.has(config.getSpotifyClientSecret()), "spotify", "sp:", "client-id and client-secret in tokens.yml"));
        }
        out.add(Diagnostics.backendMusic(config.isYandexMusicEnabled(), config.getYandexMusicBackendUrl(), Diagnostics.has(config.getYandexMusicAccessToken()), config.isYandexMusicOnlyBackend(), config.isYandexMusicProxyEnabled(), "yandex-music", "ym:", "access-token in tokens.yml"));
        out.add(Diagnostics.backendMusic(config.isVkMusicEnabled(), config.getVkMusicBackendUrl(), Diagnostics.has(config.getVkMusicUserToken()), config.isVkMusicOnlyBackend(), config.isVkMusicProxyEnabled(), "vk-music", "vk:", "user-token in tokens.yml"));
        out.add(Diagnostics.source(config.isTiktokEnabled(), true, "tiktok", "tt:", null));
        out.add(Diagnostics.source(config.isTwitchEnabled(), true, "twitch", null, null));
        out.add(Diagnostics.source(config.isDiscordEnabled(), true, "discord", null, null));
        if (config.isHttpEnabled()) {
            out.add(Diagnostics.line(State.READY, "http", "any direct link to an audio file"));
        } else {
            out.add(Diagnostics.line(State.OFF, "http", "off \u2014 /cdisc download is the safer way in"));
        }
        out.add("");
        out.add("&fYouTube");
        if (!config.isYoutubeEnabled()) {
            out.add(Diagnostics.line(State.OFF, "youtube", "switched off in sources.yml"));
        } else {
            YoutubeAccount account;
            boolean poToken = Diagnostics.has(config.getPOtoken()) && Diagnostics.has(config.getVisitorData());
            boolean backend = Diagnostics.has(config.getPoTokenBackendUrl());
            if (backend) {
                out.add(Diagnostics.line(State.READY, "po-token", "fetched automatically from " + config.getPoTokenBackendUrl()));
            } else if (poToken) {
                out.add(Diagnostics.line(State.READY, "po-token", "pasted by hand \u2014 goes stale in a few weeks"));
            } else {
                out.add(Diagnostics.line(State.FRAGILE, "po-token", "none"));
                out.add("  &7YouTube answers a server with no po-token with a bot check");
                out.add("  &7more often than not. If yt: fails and nothing else does,");
                out.add("  &7this is why.");
            }
            out.add(Diagnostics.line(State.READY, "direct", "always asked first \u2014 VISIONOS, then the embedded player; no keys needed"));
            YoutubeAccount youtubeAccount = account = plugin.getAudioPlayerManager() == null ? null : plugin.getAudioPlayerManager().getTrackLoader().youtubeAccount();
            if (account == null || !account.linked()) {
                out.add(Diagnostics.line(State.OFF, "account", "none \u2014 age-restricted videos go to the backend; /cdisc admin oauth-setup links one"));
            } else if (account.signedOut()) {
                out.add(Diagnostics.line(State.FRAGILE, "account", "signed out by Google \u2014 run /cdisc admin oauth-setup again"));
            } else if (!config.isYoutubeAccountEnabled()) {
                out.add(Diagnostics.line(State.OFF, "account", "linked, but account: false in sources.yml"));
            } else {
                out.add(Diagnostics.line(State.READY, "account", "linked \u2014 age-restricted videos play through it, asked as a TV"));
            }
            if (config.getYoutubeCustomApi()) {
                out.add(Diagnostics.line(State.READY, "fallback-api", "asking through the backend \u2014 no keys needed"));
                if (!config.isYoutubeProxyEnabled()) {
                    out.add(Diagnostics.line(State.FRAGILE, "proxy", "off \u2014 turn it on unless the backend runs on this machine"));
                    out.add("  &7The backend hands back a link bound to its own address.");
                    out.add("  &7Fetching it from here answers 403, and does so only");
                    out.add("  &7sometimes, which is what makes it hard to place.");
                } else {
                    out.add(Diagnostics.line(State.READY, "proxy", "audio comes through the backend"));
                }
            } else {
                out.add(Diagnostics.line(State.FRAGILE, "fallback-api", "off \u2014 turn it on first if YouTube won't play"));
            }
            if (!config.isYoutubeSabrEnabled()) {
                out.add(Diagnostics.line(State.OFF, "sabr", "off \u2014 when the direct read fails, SABR-only answers are skipped"));
            } else if (poToken) {
                out.add(Diagnostics.line(State.READY, "sabr", "ready \u2014 SABR-only answers are read when the direct read fails"));
            } else {
                out.add(Diagnostics.line(State.FRAGILE, "sabr", "on, but it has no po-token to present"));
                out.add("  &7SABR checks a proof of origin on every request, so it");
                out.add("  &7needs po-token and visitor-data in tokens.yml. Without");
                out.add("  &7them this path is on but cannot be used.");
            }
        }
        out.add("");
        out.add("&fLyrics");
        if (!config.isLyricsEnabled()) {
            out.add(Diagnostics.line(State.OFF, "lyrics", "switched off in config.yml"));
        } else {
            out.add(Diagnostics.line(State.READY, "databases", String.join((CharSequence)", ", config.getLyricsProviders()) + " \u2014 free, no key"));
            out.add(Diagnostics.line(State.READY, "songs cached", plugin.getLyricsService().cachedCount() + " looked up since startup"));
            LyricsDisplay.Drawn drawn = plugin.getLyricsDisplay().drawn();
            out.add(Diagnostics.line(State.READY, "holograms", drawn.total() + " floating, read by " + drawn.watching() + " player(s)"));
            out.add(Diagnostics.line(State.READY, "presets", plugin.getHologramPresets().size() + " player(s) with a look of their own, " + plugin.getHologramPresets().serverSize() + " made by the server" + Diagnostics.defaultPreset(plugin.getHologramPresets().fallback())));
            if (!config.isLyricsDefaultOn()) {
                out.add("  &7Nothing shows for a player who has not asked \u2014 /cdisc lyrics,");
                out.add("  &7or the paper in a jukebox's GUI, picks what they see.");
            }
        }
        out.add("");
        out.add("&fVoice");
        boolean voiceReady = plugin.getServer().getPluginManager().isPluginEnabled("voicechat") || plugin.getServer().getPluginManager().isPluginEnabled("PlasmoVoice");
        String backend = plugin.getVoiceBackendManager() == null ? "none" : plugin.getVoiceBackendManager().getMode();
        out.add(Diagnostics.line(voiceReady ? State.READY : State.NEEDS_KEY, "backend", voiceReady ? backend : "no voice plugin found \u2014 nothing will be audible"));
        if ("multi".equals(backend) && plugin.getVoiceBackendManager().getBackend() != null) {
            out.add("  &7Broadcasting through " + plugin.getVoiceBackendManager().getBackend().name() + ", so players");
            out.add("  &7on either mod hear it, and players on both hear it once.");
            out.add("  &7Name one in config.yml to use just that plugin.");
        }
        out.add("");
        out.add("&7A \u2714 means it should work. A ! means it's on but unusable until");
        out.add("&7something is filled in. A ? means it works until it doesn't.");
        return out;
    }

    private static String source(boolean enabled, boolean keyed, String name, String prefix, String needs) {
        String label;
        String string = label = prefix == null ? name : name + " (" + prefix + ")";
        if (!enabled) {
            return Diagnostics.line(State.OFF, label, "switched off in sources.yml");
        }
        if (!keyed) {
            return Diagnostics.line(State.NEEDS_KEY, label, "needs " + needs);
        }
        return Diagnostics.line(State.READY, label, needs == null ? "no key needed" : "key in tokens.yml");
    }

    private static String backendMusic(boolean enabled, String backend, boolean keyed, boolean onlyBackend, boolean proxied, String name, String prefix, String needs) {
        if (enabled && onlyBackend && !Diagnostics.has(backend)) {
            return Diagnostics.line(State.NEEDS_KEY, name, "work-only-on-backend is on, but backend-url is blank");
        }
        if (!enabled || !Diagnostics.has(backend)) {
            return Diagnostics.source(enabled, keyed, name, prefix, needs);
        }
        String detail = onlyBackend ? "only through the backend, token unused" : (keyed ? "through the backend, token as fallback" : "through the backend, no key needed");
        return Diagnostics.line(State.READY, name + " (" + prefix + ")", detail + (proxied && !onlyBackend ? ", audio proxied" : ""));
    }

    private static String defaultPreset(HologramPresets.Assignment everyone) {
        if (everyone == null) {
            return "";
        }
        return ", everyone else gets " + everyone.preset() + (everyone.forced() ? " (forced)" : "");
    }

    private static String line(State state, String label, String detail) {
        return state.symbol + " &f" + label + " &7" + detail;
    }

    private static boolean has(String value) {
        return value != null && !value.isBlank();
    }

    private static enum State {
        READY("&a\u2714"),
        OFF("&8\u2716"),
        NEEDS_KEY("&e!"),
        FRAGILE("&6?");

        final String symbol;

        private State(String symbol) {
            this.symbol = symbol;
        }
    }
}

