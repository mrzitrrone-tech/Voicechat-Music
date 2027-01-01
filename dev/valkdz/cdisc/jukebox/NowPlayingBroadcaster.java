/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.Location
 *  org.bukkit.block.Block
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.jukebox;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.config.PlayerPrefs;
import dev.valkdz.cdisc.util.Chat;
import dev.valkdz.cdisc.util.Colors;
import dev.valkdz.cdisc.util.Tasks;
import dev.valkdz.cdisc.util.Titles;
import java.text.Normalizer;
import java.util.function.Predicate;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

public class NowPlayingBroadcaster {
    private static final int[] GRADIENT = new int[]{5041010, 8068214, 0x2200C2, 2508247, 5041010};
    private static final int TOTAL_TICKS = 60;
    private final Main plugin;

    private static int channel(int from, int shift, int to, float ratio) {
        int a = from >> shift & 0xFF;
        int b = to >> shift & 0xFF;
        return (int)((float)a + ratio * (float)(b - a));
    }

    public NowPlayingBroadcaster(Main plugin) {
        this.plugin = plugin;
    }

    public void broadcast(Block block, Location origin, AudioTrack track, String discTitle, String discAuthor, int hearDistance, Predicate<Block> stillActive) {
        String rawAuthor;
        String string = discAuthor != null ? discAuthor : (rawAuthor = track.getInfo().author != null ? track.getInfo().author : "Unknown");
        String rawTitle = discTitle != null ? discTitle : (track.getInfo().title != null ? track.getInfo().title : "No name");
        String author = Normalizer.normalize(rawAuthor, Normalizer.Form.NFC);
        String title = Titles.shorten(Normalizer.normalize(rawTitle, Normalizer.Form.NFC), this.plugin.cdiscConfig().getTitleShowLimit());
        int transitions = GRADIENT.length - 1;
        int ticksPerTransition = 60 / transitions;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!PlayerPrefs.showsTrackMessages(p)) continue;
            String marked = this.plugin.getMessageManager().markedTrack(p, "actionbar.playing", 0, author, title);
            if (!p.getWorld().equals((Object)origin.getWorld()) || p.getLocation().distanceSquared(origin) > (double)hearDistance * (double)hearDistance) continue;
            boolean moves = Colors.moves(marked);
            String[] shown = new String[]{Colors.finish(marked)};
            Tasks.Handle[] fade = new Tasks.Handle[1];
            int[] tick = new int[]{0};
            fade[0] = Tasks.entityTimer((Plugin)this.plugin, (Entity)p, () -> {
                if (tick[0] >= 60 || !stillActive.test(block)) {
                    Chat.clearActionBar(p);
                    if (fade[0] != null) {
                        fade[0].cancel();
                    }
                    return;
                }
                int segment = Math.min(tick[0] / ticksPerTransition, transitions - 1);
                int start = GRADIENT[segment];
                int end = GRADIENT[segment + 1];
                float ratio = (float)(tick[0] % ticksPerTransition) / (float)ticksPerTransition;
                int r = NowPlayingBroadcaster.channel(start, 16, end, ratio);
                int g = NowPlayingBroadcaster.channel(start, 8, end, ratio);
                int b = NowPlayingBroadcaster.channel(start, 0, end, ratio);
                if (moves && tick[0] % Colors.waveTicks() == 0) {
                    shown[0] = Colors.finish(marked, Colors.phase());
                }
                Chat.actionBar(p, shown[0], r, g, b);
                tick[0] = tick[0] + 1;
            }, 1L, 1L);
        }
    }
}

