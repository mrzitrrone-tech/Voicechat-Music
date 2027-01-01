/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.md_5.bungee.api.chat.BaseComponent
 *  org.bukkit.command.CommandSender
 *  org.bukkit.entity.Player
 */
package dev.valkdz.cdisc.disc;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.util.Chat;
import dev.valkdz.cdisc.util.TimeUtils;
import java.text.Normalizer;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.md_5.bungee.api.chat.BaseComponent;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class SearchResults {
    private static final long EXPIRY_MS = 180000L;
    private static final UUID CONSOLE = new UUID(0L, 0L);
    private final Main plugin;
    private final Map<UUID, Pending> pending = new ConcurrentHashMap<UUID, Pending>();

    public SearchResults(Main plugin) {
        this.plugin = plugin;
    }

    public void show(Player player, String query, List<Entry> entries, String version) {
        this.show((CommandSender)player, query, entries, Kind.DISC, version);
    }

    public void show(CommandSender sender, String query, List<Entry> entries, Kind kind) {
        this.show(sender, query, entries, kind, null);
    }

    public void show(CommandSender sender, String query, List<Entry> entries, Kind kind, String version) {
        if (entries.isEmpty()) {
            return;
        }
        this.pending.values().removeIf(Pending::expired);
        this.pending.put(SearchResults.keyOf(sender), new Pending(List.copyOf(entries), System.currentTimeMillis(), kind, version));
        sender.sendMessage("\u00a78\u00a7m                                        ");
        sender.sendMessage("\u00a7e" + this.message(sender, "search.header", String.valueOf(entries.size()), query));
        for (int i = 0; i < entries.size(); ++i) {
            String text = "\u00a7a" + this.entry(sender, entries.get(i), i + 1);
            if (sender instanceof Player) {
                Player player = (Player)sender;
                Chat.send(player, new BaseComponent[]{Chat.command(text, "/cdisc pick " + (i + 1), this.message(sender, SearchResults.hoverKey(kind), new Object[0]))});
                continue;
            }
            sender.sendMessage(text + "  \u00a78/cdisc pick " + (i + 1));
        }
        sender.sendMessage("\u00a77" + this.message(sender, SearchResults.hintKey(sender, kind), new Object[0]));
        sender.sendMessage("\u00a78\u00a7m                                        ");
    }

    private static UUID keyOf(CommandSender sender) {
        UUID uUID;
        if (sender instanceof Player) {
            Player player = (Player)sender;
            uUID = player.getUniqueId();
        } else {
            uUID = CONSOLE;
        }
        return uUID;
    }

    private static String hoverKey(Kind kind) {
        return switch (kind.ordinal()) {
            default -> throw new IncompatibleClassChangeError();
            case 1 -> "search.hover_download";
            case 2 -> "search.hover_library";
            case 0 -> "search.hover";
        };
    }

    private static String hintKey(CommandSender sender, Kind kind) {
        if (!(sender instanceof Player)) {
            return "search.hint_console";
        }
        return switch (kind.ordinal()) {
            default -> throw new IncompatibleClassChangeError();
            case 1 -> "search.hint_download";
            case 2 -> "search.hint_library";
            case 0 -> "search.hint";
        };
    }

    private String entry(CommandSender sender, Entry entry, int number) {
        String title = entry.title() != null ? entry.title() : "No name";
        String author = entry.author() != null ? entry.author() : "Unknown";
        String length = entry.live() ? this.message(sender, "command.player.info_live", new Object[0]) : TimeUtils.format(entry.lengthMs());
        return this.message(sender, "search.entry", String.valueOf(number), SearchResults.trim(Normalizer.normalize(title, Normalizer.Form.NFC), 45), SearchResults.trim(Normalizer.normalize(author, Normalizer.Form.NFC), 25), length);
    }

    private String message(CommandSender sender, String path, Object ... args) {
        Player player;
        return this.plugin.getMessageManager().get(sender instanceof Player ? (player = (Player)sender) : null, path, args);
    }

    public Pick claim(CommandSender sender, int number) {
        UUID key = SearchResults.keyOf(sender);
        Pending waiting = this.pending.get(key);
        if (waiting == null || waiting.expired()) {
            this.pending.remove(key);
            return null;
        }
        if (number < 1 || number > waiting.entries().size()) {
            return null;
        }
        this.pending.remove(key);
        Entry chosen = waiting.entries().get(number - 1);
        return new Pick(chosen.track(), chosen.address(), waiting.kind(), waiting.version());
    }

    private static String trim(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1) + "\u2026";
    }

    public static enum Kind {
        DISC,
        DOWNLOAD,
        LIBRARY;

    }

    private record Pending(List<Entry> entries, long shownAt, Kind kind, String version) {
        boolean expired() {
            return System.currentTimeMillis() - this.shownAt > 180000L;
        }
    }

    public record Entry(AudioTrack track, String title, String address, String author, long lengthMs, boolean live) {
        public Entry(AudioTrack track, String title, String address) {
            this(track, title, address, track.getInfo().author, track.getInfo().length, track.getInfo().isStream);
        }

        public static Entry remote(String title, String address, String author, long lengthMs) {
            return new Entry(null, title, address, author, lengthMs, false);
        }
    }

    public record Pick(AudioTrack track, String address, Kind kind, String version) {
    }
}

