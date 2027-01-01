/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.NamespacedKey
 *  org.bukkit.entity.Player
 *  org.bukkit.persistence.PersistentDataContainer
 *  org.bukkit.persistence.PersistentDataType
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.config;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.config.GuiTheme;
import dev.valkdz.cdisc.config.SneakMode;
import dev.valkdz.cdisc.feature.speaker.SpeakerSettings;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

public final class PlayerPrefs {
    private static final NamespacedKey TRACK_MESSAGES = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_track_messages");
    private static final NamespacedKey LOCAL_VOLUME = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_local_volume");
    private static final NamespacedKey LYRICS_SIDEBAR = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_lyrics_sidebar");
    private static final NamespacedKey SNEAK_MODE = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_sneak_mode");
    private static final NamespacedKey THEME = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_theme");
    public static final int VOLUME_FOLLOWS_JUKEBOX = -1;
    private static final String UNSET = "";
    private static final Map<UUID, String> sneakModes = new ConcurrentHashMap<UUID, String>();
    private static final Map<UUID, String> themes = new ConcurrentHashMap<UUID, String>();

    private PlayerPrefs() {
    }

    public static boolean showsTrackMessages(Player player) {
        Byte stored = (Byte)PlayerPrefs.container(player).get(TRACK_MESSAGES, PersistentDataType.BYTE);
        return stored == null || stored != 0;
    }

    public static void setTrackMessages(Player player, boolean show) {
        PersistentDataContainer pdc = PlayerPrefs.container(player);
        if (show) {
            pdc.remove(TRACK_MESSAGES);
        } else {
            pdc.set(TRACK_MESSAGES, PersistentDataType.BYTE, (Object)0);
        }
    }

    public static int localVolume(Player player) {
        Integer stored = (Integer)PlayerPrefs.container(player).get(LOCAL_VOLUME, PersistentDataType.INTEGER);
        return stored == null ? -1 : SpeakerSettings.clampVolume(stored);
    }

    public static void setLocalVolume(Player player, int volume) {
        PersistentDataContainer pdc = PlayerPrefs.container(player);
        if (volume < 0) {
            pdc.remove(LOCAL_VOLUME);
            return;
        }
        pdc.set(LOCAL_VOLUME, PersistentDataType.INTEGER, (Object)SpeakerSettings.clampVolume(volume));
    }

    public static int effectiveLocalVolume(Player player, int jukeboxVolume) {
        int own = PlayerPrefs.localVolume(player);
        return own == -1 ? jukeboxVolume : own;
    }

    public static boolean showsLyricsScoreboard(Player player) {
        Byte stored = (Byte)PlayerPrefs.container(player).get(LYRICS_SIDEBAR, PersistentDataType.BYTE);
        return stored != null && stored != 0;
    }

    public static void setLyricsScoreboard(Player player, boolean show) {
        PersistentDataContainer pdc = PlayerPrefs.container(player);
        if (show) {
            pdc.set(LYRICS_SIDEBAR, PersistentDataType.BYTE, (Object)1);
        } else {
            pdc.remove(LYRICS_SIDEBAR);
        }
    }

    public static boolean toggleLyricsScoreboard(Player player) {
        boolean next = !PlayerPrefs.showsLyricsScoreboard(player);
        PlayerPrefs.setLyricsScoreboard(player, next);
        return next;
    }

    public static SneakMode sneakMode(Player player, SneakMode byDefault) {
        String stored = sneakModes.computeIfAbsent(player.getUniqueId(), id -> {
            String read = (String)PlayerPrefs.container(player).get(SNEAK_MODE, PersistentDataType.STRING);
            return read == null ? UNSET : read;
        });
        return stored.equals(UNSET) ? byDefault : SneakMode.parse(stored, byDefault);
    }

    public static void setSneakMode(Player player, SneakMode mode) {
        PlayerPrefs.container(player).set(SNEAK_MODE, PersistentDataType.STRING, (Object)mode.key());
        sneakModes.put(player.getUniqueId(), mode.key());
    }

    public static GuiTheme theme(Player player, GuiTheme byDefault) {
        String stored = PlayerPrefs.storedTheme(player);
        return stored.equals(UNSET) ? byDefault : GuiTheme.parse(stored, byDefault);
    }

    public static boolean picksOwnTheme(Player player) {
        return !PlayerPrefs.storedTheme(player).equals(UNSET);
    }

    private static String storedTheme(Player player) {
        return themes.computeIfAbsent(player.getUniqueId(), id -> {
            String read = (String)PlayerPrefs.container(player).get(THEME, PersistentDataType.STRING);
            return read == null ? UNSET : read;
        });
    }

    public static void setTheme(Player player, GuiTheme theme) {
        PlayerPrefs.container(player).set(THEME, PersistentDataType.STRING, (Object)theme.key());
        themes.put(player.getUniqueId(), theme.key());
    }

    public static void followServerTheme(Player player) {
        PlayerPrefs.container(player).remove(THEME);
        themes.put(player.getUniqueId(), UNSET);
    }

    public static void forget(UUID player) {
        sneakModes.remove(player);
        themes.remove(player);
    }

    public static boolean toggleTrackMessages(Player player) {
        boolean next = !PlayerPrefs.showsTrackMessages(player);
        PlayerPrefs.setTrackMessages(player, next);
        return next;
    }

    private static PersistentDataContainer container(Player player) {
        return player.getPersistentDataContainer();
    }
}

