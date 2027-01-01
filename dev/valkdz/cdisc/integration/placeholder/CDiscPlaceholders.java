/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  me.clip.placeholderapi.PlaceholderAPIPlugin
 *  me.clip.placeholderapi.expansion.PlaceholderExpansion
 *  org.bukkit.OfflinePlayer
 *  org.bukkit.entity.Player
 */
package dev.valkdz.cdisc.integration.placeholder;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.api.CDiscApi;
import dev.valkdz.cdisc.api.NowPlaying;
import dev.valkdz.cdisc.util.TimeUtils;
import java.util.List;
import java.util.Locale;
import me.clip.placeholderapi.PlaceholderAPIPlugin;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

final class CDiscPlaceholders
extends PlaceholderExpansion {
    private static final List<String> NAMES = List.of("jukeboxes", "listening", "playing", "paused", "live", "title", "author", "track", "uri", "position", "duration", "remaining", "progress");
    private final Main plugin;

    CDiscPlaceholders(Main plugin) {
        this.plugin = plugin;
    }

    public String getIdentifier() {
        return "cdisc";
    }

    public String getAuthor() {
        return "valkdz";
    }

    public String getVersion() {
        return this.plugin.getDescription().getVersion();
    }

    public boolean persist() {
        return true;
    }

    public List<String> getPlaceholders() {
        return NAMES.stream().map(name -> "%cdisc_" + name + "%").toList();
    }

    public String onRequest(OfflinePlayer offline, String params) {
        String key = params.toLowerCase(Locale.ROOT);
        if (key.equals("jukeboxes")) {
            return String.valueOf(CDiscApi.playingJukeboxes().size());
        }
        if (!NAMES.contains(key)) {
            return null;
        }
        Player player = offline == null ? null : offline.getPlayer();
        NowPlaying now = player == null ? null : (NowPlaying)CDiscApi.audibleTo(player).orElse(null);
        return now == null ? CDiscPlaceholders.idle(key) : CDiscPlaceholders.value(key, now);
    }

    private static String idle(String key) {
        return switch (key) {
            case "listening", "playing", "paused", "live" -> PlaceholderAPIPlugin.booleanFalse();
            case "progress" -> "0";
            default -> "";
        };
    }

    private static String value(String key, NowPlaying now) {
        boolean timed = !now.live() && now.durationMs() > 0L && now.durationMs() != Long.MAX_VALUE;
        return switch (key) {
            case "listening" -> PlaceholderAPIPlugin.booleanTrue();
            case "playing" -> CDiscPlaceholders.bool(!now.paused());
            case "paused" -> CDiscPlaceholders.bool(now.paused());
            case "live" -> CDiscPlaceholders.bool(now.live());
            case "title" -> CDiscPlaceholders.text(now.title());
            case "author" -> CDiscPlaceholders.text(now.author());
            case "track" -> {
                if (now.author() == null || now.author().isBlank()) {
                    yield CDiscPlaceholders.text(now.title());
                }
                yield now.author() + " - " + CDiscPlaceholders.text(now.title());
            }
            case "uri" -> CDiscPlaceholders.text(now.uri());
            case "position" -> TimeUtils.format(now.positionMs());
            case "duration" -> {
                if (timed) {
                    yield TimeUtils.format(now.durationMs());
                }
                yield "";
            }
            case "remaining" -> {
                if (timed) {
                    yield TimeUtils.format(Math.max(0L, now.durationMs() - now.positionMs()));
                }
                yield "";
            }
            case "progress" -> {
                if (timed) {
                    yield String.valueOf(Math.min(100L, now.positionMs() * 100L / now.durationMs()));
                }
                yield "0";
            }
            default -> null;
        };
    }

    private static String bool(boolean value) {
        return value ? PlaceholderAPIPlugin.booleanTrue() : PlaceholderAPIPlugin.booleanFalse();
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}

