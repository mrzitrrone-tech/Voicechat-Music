/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.NamespacedKey
 *  org.bukkit.entity.Player
 *  org.bukkit.inventory.ItemFlag
 *  org.bukkit.inventory.ItemStack
 *  org.bukkit.inventory.meta.ItemMeta
 *  org.bukkit.persistence.PersistentDataContainer
 *  org.bukkit.persistence.PersistentDataType
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.disc;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.config.MessageManager;
import dev.valkdz.cdisc.util.TimeUtils;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

public class ItemUtils {
    public static final NamespacedKey URL_KEY = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_url");
    public static final NamespacedKey FALLBACK_URL_KEY = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_fallback_url");
    public static final NamespacedKey TITLE_KEY = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_title");
    public static final NamespacedKey AUTHOR_KEY = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_author");
    public static final NamespacedKey MUSIC_FETCH_KEY = new NamespacedKey((Plugin)Main.getInstance(), "music_fetch");
    public static final NamespacedKey CONTENT_TYPE_KEY = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_content_type");
    public static final NamespacedKey LENGTH_KEY = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_length_ms");
    public static final NamespacedKey LIVE_KEY = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_live");
    public static final NamespacedKey GEO_KEY = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_geo");
    public static final NamespacedKey HINT_AT_KEY = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_hint_at");
    public static final NamespacedKey PLAN_KEY = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_plan");
    public static final NamespacedKey LOCKED_KEY = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_locked");
    public static final NamespacedKey VERSION_KEY = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_version");
    private static volatile boolean songLineReported;
    private static final long HINT_TTL_MS = 1209600000L;

    public static boolean isDisc(ItemStack item) {
        return item != null && item.getType().toString().startsWith("MUSIC_DISC_");
    }

    public static boolean isCdiscDisc(ItemStack item) {
        return ItemUtils.isDisc(item) && ItemUtils.hasCdiscData(item.getItemMeta());
    }

    public static boolean isCdiscDisc(ItemStack item, ItemMeta meta) {
        return ItemUtils.isDisc(item) && ItemUtils.hasCdiscData(meta);
    }

    private static boolean hasCdiscData(ItemMeta meta) {
        if (meta == null) {
            return false;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        for (NamespacedKey key : pdc.getKeys()) {
            if (!"cdisc".equals(key.getNamespace())) continue;
            return true;
        }
        return false;
    }

    public static boolean isLocked(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(LOCKED_KEY, PersistentDataType.BYTE);
    }

    public static void lock(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        meta.getPersistentDataContainer().set(LOCKED_KEY, PersistentDataType.BYTE, (Object)1);
        ArrayList<String> lore = meta.hasLore() ? new ArrayList<String>(meta.getLore()) : new ArrayList();
        lore.add(Main.getInstance().getMessageManager().get(null, "disc.lore.locked", new Object[0]));
        meta.setLore(lore);
        item.setItemMeta(meta);
    }

    public static ItemStack getDiscInHand(Player p) {
        ItemStack main = p.getInventory().getItemInMainHand();
        if (ItemUtils.isDisc(main)) {
            return main;
        }
        ItemStack off = p.getInventory().getItemInOffHand();
        return ItemUtils.isDisc(off) ? off : null;
    }

    public static void saveTrackToDisc(Player player, ItemStack item, String query, String title, String author) {
        ItemUtils.saveTrackToDisc(player, item, query, null, title, author, null, null);
    }

    public static void saveTrackToDisc(Player player, ItemStack item, String query, String fallbackQuery, String title, String author, String musicFetch) {
        ItemUtils.saveTrackToDisc(player, item, query, fallbackQuery, title, author, musicFetch, null);
    }

    public static void saveTrackToDisc(Player player, ItemStack item, String query, String fallbackQuery, String title, String author, String musicFetch, Hint hint) {
        ItemUtils.saveTrackToDisc(player, item, query, fallbackQuery, title, author, musicFetch, hint, null);
    }

    public static void saveTrackToDisc(Player player, ItemStack item, String query, String fallbackQuery, String title, String author, String musicFetch, Hint hint, String version) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        ItemUtils.writeHint(pdc, hint);
        pdc.set(URL_KEY, PersistentDataType.STRING, (Object)query);
        if (fallbackQuery != null && !fallbackQuery.equals(query)) {
            pdc.set(FALLBACK_URL_KEY, PersistentDataType.STRING, (Object)fallbackQuery);
        } else {
            pdc.remove(FALLBACK_URL_KEY);
        }
        pdc.set(TITLE_KEY, PersistentDataType.STRING, (Object)title);
        pdc.set(AUTHOR_KEY, PersistentDataType.STRING, (Object)author);
        if (musicFetch != null) {
            pdc.set(MUSIC_FETCH_KEY, PersistentDataType.STRING, (Object)musicFetch);
        } else {
            pdc.remove(MUSIC_FETCH_KEY);
        }
        List<String> lore = ItemUtils.discLore(player, title, author, ItemUtils.isDisc(item) ? hint : null);
        if (version != null) {
            pdc.set(VERSION_KEY, PersistentDataType.STRING, (Object)version);
            MessageManager messages = Main.getInstance().getMessageManager();
            lore.add(messages.get(player, "disc.lore.version", messages.get(player, "gui.versions." + version, new Object[0])));
        } else {
            pdc.remove(VERSION_KEY);
        }
        meta.setLore(lore);
        meta.addItemFlags(new ItemFlag[]{ItemFlag.HIDE_POTION_EFFECTS});
        if (ItemUtils.isDisc(item)) {
            ItemUtils.songLine(meta, item, false);
        }
        item.setItemMeta(meta);
    }

    public static void hideSongLine(ItemMeta meta, ItemStack item) {
        meta.addItemFlags(new ItemFlag[]{ItemFlag.HIDE_POTION_EFFECTS});
        if (ItemUtils.isDisc(item)) {
            ItemUtils.songLine(meta, item, false);
        }
    }

    private static void songLine(ItemMeta meta, ItemStack item, boolean show) {
        try {
            Class<?> type = Class.forName("org.bukkit.inventory.meta.components.JukeboxPlayableComponent");
            Object song = ItemMeta.class.getMethod("getJukeboxPlayable", new Class[0]).invoke((Object)meta, new Object[0]);
            String key = item.getType().name().substring("MUSIC_DISC_".length()).toLowerCase(Locale.ROOT);
            type.getMethod("setSongKey", NamespacedKey.class).invoke(song, NamespacedKey.minecraft((String)key));
            type.getMethod("setShowInTooltip", Boolean.TYPE).invoke(song, show);
            ItemMeta.class.getMethod("setJukeboxPlayable", type).invoke((Object)meta, song);
        }
        catch (ClassNotFoundException | NoSuchMethodException type) {
        }
        catch (ReflectiveOperationException | RuntimeException e) {
            Throwable throwable;
            Main plugin = Main.getInstance();
            if (songLineReported || !plugin.cdiscConfig().isDebug()) {
                return;
            }
            songLineReported = true;
            if (e instanceof InvocationTargetException) {
                InvocationTargetException ite = (InvocationTargetException)e;
                throwable = ite.getCause();
            } else {
                throwable = e;
            }
            Exception cause = throwable;
            plugin.getLogger().warning("Could not change the vanilla song line on a disc: " + String.valueOf(cause));
        }
    }

    private static List<String> discLore(Player player, String title, String author, Hint hint) {
        MessageManager messages = Main.getInstance().getMessageManager();
        ArrayList<String> lore = new ArrayList<String>();
        if (author == null || author.isBlank()) {
            lore.add(messages.get(player, "disc.lore.title_only", title));
        } else {
            lore.add(messages.get(player, "disc.lore.author", author));
            lore.add(messages.get(player, "disc.lore.track", title));
        }
        if (hint != null && hint.live()) {
            lore.add(messages.get(player, "disc.lore.live", new Object[0]));
        } else if (hint != null && hint.lengthMs() > 0L) {
            lore.add(messages.get(player, "disc.lore.length", TimeUtils.format(hint.lengthMs())));
        }
        return lore;
    }

    private static void writeHint(PersistentDataContainer pdc, Hint hint) {
        if (hint == null) {
            pdc.remove(CONTENT_TYPE_KEY);
            pdc.remove(LENGTH_KEY);
            pdc.remove(LIVE_KEY);
            pdc.remove(GEO_KEY);
            pdc.remove(HINT_AT_KEY);
            pdc.remove(PLAN_KEY);
            return;
        }
        if (hint.contentType() != null) {
            pdc.set(CONTENT_TYPE_KEY, PersistentDataType.STRING, (Object)hint.contentType());
        }
        if (hint.lengthMs() > 0L) {
            pdc.set(LENGTH_KEY, PersistentDataType.LONG, (Object)hint.lengthMs());
        }
        pdc.set(LIVE_KEY, PersistentDataType.BYTE, (Object)((byte)(hint.live() ? 1 : 0)));
        if (hint.allowedHere() != null) {
            pdc.set(GEO_KEY, PersistentDataType.BYTE, (Object)((byte)(hint.allowedHere() != false ? 1 : 0)));
        } else {
            pdc.remove(GEO_KEY);
        }
        if (hint.plan() != null) {
            pdc.set(PLAN_KEY, PersistentDataType.STRING, (Object)hint.plan());
        } else {
            pdc.remove(PLAN_KEY);
        }
        pdc.set(HINT_AT_KEY, PersistentDataType.LONG, (Object)System.currentTimeMillis());
    }

    private static Hint readHint(PersistentDataContainer pdc) {
        Long writtenAt = (Long)pdc.get(HINT_AT_KEY, PersistentDataType.LONG);
        if (writtenAt == null) {
            return null;
        }
        Byte geo = (Byte)pdc.get(GEO_KEY, PersistentDataType.BYTE);
        Byte live = (Byte)pdc.get(LIVE_KEY, PersistentDataType.BYTE);
        Long length = (Long)pdc.get(LENGTH_KEY, PersistentDataType.LONG);
        return new Hint((String)pdc.get(CONTENT_TYPE_KEY, PersistentDataType.STRING), length == null ? 0L : length, live != null && live != 0, geo == null ? null : Boolean.valueOf(geo != 0), writtenAt, (String)pdc.get(PLAN_KEY, PersistentDataType.STRING));
    }

    public static DiscData readDiscData(ItemStack item) {
        if (item == null) {
            return null;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return null;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        String query = (String)pdc.get(URL_KEY, PersistentDataType.STRING);
        if (query == null) {
            return null;
        }
        return new DiscData(query, (String)pdc.get(FALLBACK_URL_KEY, PersistentDataType.STRING), (String)pdc.get(TITLE_KEY, PersistentDataType.STRING), (String)pdc.get(AUTHOR_KEY, PersistentDataType.STRING), (String)pdc.get(MUSIC_FETCH_KEY, PersistentDataType.STRING), ItemUtils.readHint(pdc), (String)pdc.get(VERSION_KEY, PersistentDataType.STRING));
    }

    public static boolean dropVersion(ItemStack item) {
        ArrayList lore;
        ItemMeta meta;
        ItemMeta itemMeta = meta = item == null ? null : item.getItemMeta();
        if (meta == null) {
            return false;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        if (!pdc.has(VERSION_KEY, PersistentDataType.STRING)) {
            return false;
        }
        pdc.remove(VERSION_KEY);
        String author = (String)pdc.get(AUTHOR_KEY, PersistentDataType.STRING);
        Hint hint = ItemUtils.isDisc(item) ? ItemUtils.readHint(pdc) : null;
        int line = (author == null || author.isBlank() ? 1 : 2) + (hint != null && (hint.live() || hint.lengthMs() > 0L) ? 1 : 0);
        ArrayList arrayList = lore = meta.hasLore() ? new ArrayList(meta.getLore()) : new ArrayList();
        if (line < lore.size()) {
            lore.remove(line);
            meta.setLore(lore);
        }
        item.setItemMeta(meta);
        return true;
    }

    public static String getMusicFetch(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return null;
        }
        return (String)meta.getPersistentDataContainer().get(MUSIC_FETCH_KEY, PersistentDataType.STRING);
    }

    public static void clearDisc(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        meta.getPersistentDataContainer().remove(URL_KEY);
        meta.getPersistentDataContainer().remove(FALLBACK_URL_KEY);
        meta.getPersistentDataContainer().remove(TITLE_KEY);
        meta.getPersistentDataContainer().remove(AUTHOR_KEY);
        meta.getPersistentDataContainer().remove(MUSIC_FETCH_KEY);
        meta.getPersistentDataContainer().remove(VERSION_KEY);
        ItemUtils.writeHint(meta.getPersistentDataContainer(), null);
        meta.setLore(null);
        meta.removeItemFlags(new ItemFlag[]{ItemFlag.HIDE_POTION_EFFECTS});
        if (ItemUtils.isDisc(item)) {
            ItemUtils.songLine(meta, item, true);
        }
        item.setItemMeta(meta);
    }

    public record Hint(String contentType, long lengthMs, boolean live, Boolean allowedHere, long writtenAt, String plan) {
        public boolean fresh() {
            return this.writtenAt > 0L && System.currentTimeMillis() - this.writtenAt < 1209600000L;
        }
    }

    public record DiscData(String query, String fallback, String title, String author, String fetch, Hint hint, String version) {
    }
}

