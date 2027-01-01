/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.Color
 *  org.bukkit.Location
 *  org.bukkit.NamespacedKey
 *  org.bukkit.World
 *  org.bukkit.entity.Display$Billboard
 *  org.bukkit.entity.Display$Brightness
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.entity.TextDisplay
 *  org.bukkit.entity.TextDisplay$TextAlignment
 *  org.bukkit.persistence.PersistentDataType
 *  org.bukkit.plugin.Plugin
 *  org.bukkit.util.Transformation
 *  org.joml.Vector3f
 */
package dev.valkdz.cdisc.feature.lyrics;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.lyrics.HologramStyle;
import dev.valkdz.cdisc.feature.lyrics.LyricsMode;
import dev.valkdz.cdisc.feature.lyrics.LyricsRenderer;
import dev.valkdz.cdisc.feature.lyrics.LyricsStyle;
import dev.valkdz.cdisc.feature.lyrics.SyncedLyrics;
import dev.valkdz.cdisc.util.DisplayCompat;
import dev.valkdz.cdisc.util.Tasks;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.Vector3f;

public final class HologramPreview {
    private static final String TAG_VALUE = "cdisc-hologram-preview";
    private static final double DISTANCE = 2.2;
    private static final long FOLLOW_TICKS = 5L;
    private static final long SAMPLE_POSITION = 60000L;
    private static final long SAMPLE_DURATION = 204000L;
    private static final int SAMPLE_LINES = 13;
    private static final int SAMPLE_PHRASES = 4;
    private static final float[] SIZE_SCALE = new float[]{0.5f, 0.6f, 0.7f, 0.85f, 1.0f, 1.2f, 1.4f, 1.6f, 1.8f, 2.0f};
    private final Main plugin;
    private final NamespacedKey previewKey;
    private final Map<UUID, TextDisplay> shown = new ConcurrentHashMap<UUID, TextDisplay>();
    private Tasks.Handle follow;

    public HologramPreview(Main plugin) {
        this.plugin = plugin;
        this.previewKey = new NamespacedKey((Plugin)plugin, "cdisc_hologram_preview");
    }

    public int sweepOrphans() {
        if (Tasks.isFolia()) {
            return 0;
        }
        int removed = 0;
        for (World world : this.plugin.getServer().getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (!entity.getPersistentDataContainer().has(this.previewKey, PersistentDataType.STRING)) continue;
                entity.remove();
                ++removed;
            }
        }
        return removed;
    }

    public void show(Player player, HologramStyle style) {
        Location location = HologramPreview.inFrontOf(player);
        if (location == null) {
            return;
        }
        TextDisplay display = this.shown.get(player.getUniqueId());
        if (HologramPreview.gone(display)) {
            if (display != null) {
                display.remove();
            }
            if ((display = this.spawn(player, location, style)) == null) {
                return;
            }
            this.shown.put(player.getUniqueId(), display);
        } else {
            HologramPreview.apply(display, style);
            Tasks.teleport((Entity)display, location);
        }
        display.setText(this.sampleText(player, style));
        this.startFollowing();
    }

    public void hide(Player player) {
        TextDisplay display = this.shown.remove(player.getUniqueId());
        if (display != null) {
            display.remove();
        }
        this.stopFollowingIfIdle();
    }

    public void hideAll() {
        for (TextDisplay display : this.shown.values()) {
            Tasks.onEntity((Plugin)this.plugin, (Entity)display, () -> ((TextDisplay)display).remove());
        }
        this.shown.clear();
        this.stopFollowingIfIdle();
    }

    private String sampleText(Player player, HologramStyle style) {
        SyncedLyrics sample = SyncedLyrics.parse(this.sampleLrc(player));
        if (sample == null) {
            return " ";
        }
        LyricsRenderer.Options options = new LyricsRenderer.Options(style.linesBefore(), style.linesAfter(), style.lyricsStyle(), 0L, this.plugin.cdiscConfig().getLyricsCountdownFilled(), this.plugin.cdiscConfig().getLyricsCountdownEmpty(), 1.0f);
        List<String> lines = LyricsRenderer.window(sample, 60000L, options);
        lines.add(" ");
        lines.add(LyricsStyle.paint(style.trackColor(), LyricsMode.TRACK_LYRICS.header(this.plugin.getMessageManager().get(player, "gui.lyrics_look.preview_title", new Object[0]), this.plugin.getMessageManager().get(player, "gui.lyrics_look.preview_author", new Object[0]), 60000L, 204000L)));
        return String.join((CharSequence)"\n", lines);
    }

    private String sampleLrc(Player player) {
        StringBuilder lrc = new StringBuilder();
        for (int i = 0; i < 13; ++i) {
            String phrase = this.plugin.getMessageManager().get(player, "gui.lyrics_look.preview_" + (i % 4 + 1), new Object[0]);
            lrc.append(String.format("[%02d:%02d.00]", i / 6, i * 10 % 60)).append(phrase).append('\n');
        }
        return lrc.toString();
    }

    private TextDisplay spawn(Player player, Location location, HologramStyle style) {
        World world = location.getWorld();
        if (world == null) {
            return null;
        }
        try {
            TextDisplay display = (TextDisplay)world.spawn(location, TextDisplay.class, spawned -> {
                spawned.setBillboard(Display.Billboard.CENTER);
                spawned.setAlignment(TextDisplay.TextAlignment.CENTER);
                HologramPreview.apply(spawned, style);
                spawned.setText(" ");
                DisplayCompat.setTeleportDuration((Entity)spawned, 2);
                spawned.setPersistent(false);
                spawned.setVisibleByDefault(false);
                spawned.getPersistentDataContainer().set(this.previewKey, PersistentDataType.STRING, (Object)TAG_VALUE);
            });
            player.showEntity((Plugin)this.plugin, (Entity)display);
            return display;
        }
        catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static void apply(TextDisplay display, HologramStyle style) {
        display.setLineWidth(style.lineWidth());
        display.setShadowed(style.shadow());
        display.setBackgroundColor(HologramPreview.background(style));
        display.setBrightness(style.brightness() < 0 ? null : new Display.Brightness(style.brightness(), style.brightness()));
        display.setSeeThrough(true);
        float scale = SIZE_SCALE[Math.max(1, Math.min(SIZE_SCALE.length, style.size())) - 1];
        Transformation current = display.getTransformation();
        display.setTransformation(new Transformation(new Vector3f(0.0f, 0.0f, 0.0f), current.getLeftRotation(), new Vector3f(scale, scale, scale), current.getRightRotation()));
    }

    private static boolean gone(TextDisplay display) {
        return display == null || display.isDead();
    }

    private static Color background(HologramStyle style) {
        int rgb = style.backgroundColor();
        return Color.fromARGB((int)Math.max(0, Math.min(255, style.backgroundOpacity())), (int)(rgb >> 16 & 0xFF), (int)(rgb >> 8 & 0xFF), (int)(rgb & 0xFF));
    }

    private static Location inFrontOf(Player player) {
        Location eye = player.getEyeLocation();
        if (eye.getWorld() == null) {
            return null;
        }
        double yaw = Math.toRadians(eye.getYaw());
        return eye.clone().add(-Math.sin(yaw) * 2.2, 0.0, Math.cos(yaw) * 2.2);
    }

    private void startFollowing() {
        if (this.follow != null || !this.plugin.isEnabled()) {
            return;
        }
        this.follow = Tasks.globalTimer((Plugin)this.plugin, () -> {
            Iterator<Map.Entry<UUID, TextDisplay>> it = this.shown.entrySet().iterator();
            while (it.hasNext()) {
                TextDisplay display;
                Player owner;
                block4: {
                    block3: {
                        Map.Entry<UUID, TextDisplay> entry = it.next();
                        owner = Bukkit.getPlayer((UUID)entry.getKey());
                        display = entry.getValue();
                        if (owner == null) break block3;
                        if (!HologramPreview.gone(display)) break block4;
                    }
                    Tasks.onEntity((Plugin)this.plugin, (Entity)display, () -> ((TextDisplay)display).remove());
                    it.remove();
                    continue;
                }
                Tasks.onEntity((Plugin)this.plugin, (Entity)owner, () -> {
                    Location location = HologramPreview.inFrontOf(owner);
                    if (location != null) {
                        Tasks.teleport((Entity)display, location);
                    }
                });
            }
            this.stopFollowingIfIdle();
        }, 5L, 5L);
    }

    private void stopFollowingIfIdle() {
        if (this.follow == null || !this.shown.isEmpty()) {
            return;
        }
        this.follow.cancel();
        this.follow = null;
    }
}

