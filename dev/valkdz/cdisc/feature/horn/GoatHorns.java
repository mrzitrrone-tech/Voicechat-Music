/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Material
 *  org.bukkit.NamespacedKey
 *  org.bukkit.entity.Player
 *  org.bukkit.inventory.ItemStack
 *  org.bukkit.inventory.meta.ItemMeta
 *  org.bukkit.persistence.PersistentDataType
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.feature.horn;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.audio.player.AudioTrackInfo;
import dev.valkdz.cdisc.disc.ItemUtils;
import dev.valkdz.cdisc.util.TimeUtils;
import java.util.ArrayList;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

public final class GoatHorns {
    public static final NamespacedKey CLIP_KEY = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_horn_clip_ms");

    private GoatHorns() {
    }

    public static boolean isHorn(ItemStack item) {
        return item != null && item.getType() == Material.GOAT_HORN;
    }

    public static boolean isRecorded(ItemStack item) {
        return GoatHorns.isHorn(item) && ItemUtils.readDiscData(item) != null;
    }

    public static ItemStack inHand(Main plugin, Player player) {
        if (!plugin.cdiscConfig().isGoatHornEnabled()) {
            return null;
        }
        ItemStack main = player.getInventory().getItemInMainHand();
        if (GoatHorns.isHorn(main)) {
            return main;
        }
        ItemStack off = player.getInventory().getItemInOffHand();
        return GoatHorns.isHorn(off) ? off : null;
    }

    public static long maxClipMs(Main plugin) {
        return (long)plugin.cdiscConfig().getGoatHornMaxSeconds() * 1000L;
    }

    private static boolean known(long lengthMs) {
        return lengthMs > 0L && lengthMs != Long.MAX_VALUE;
    }

    public static String refusal(Main plugin, Player player, AudioTrackInfo info) {
        if (info.isStream) {
            return plugin.getMessageManager().get(player, "horn.live_blocked", new Object[0]);
        }
        long max = GoatHorns.maxClipMs(plugin);
        if (!plugin.cdiscConfig().isGoatHornTrimming() && GoatHorns.known(info.length) && info.length > max) {
            return plugin.getMessageManager().get(player, "horn.too_long", TimeUtils.format(info.length), TimeUtils.format(max));
        }
        return null;
    }

    public static long record(Main plugin, Player player, ItemStack item, long lengthMs) {
        long max = GoatHorns.maxClipMs(plugin);
        long clip = GoatHorns.known(lengthMs) ? Math.min(lengthMs, max) : max;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return clip;
        }
        meta.getPersistentDataContainer().set(CLIP_KEY, PersistentDataType.LONG, (Object)clip);
        ArrayList<String> lore = meta.getLore() == null ? new ArrayList<String>() : new ArrayList(meta.getLore());
        lore.add(plugin.getMessageManager().get(player, "disc.lore.length", TimeUtils.format(clip)));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return clip;
    }

    public static boolean trimmed(long lengthMs, long clipMs) {
        return GoatHorns.known(lengthMs) && clipMs < lengthMs;
    }

    public static long clipOf(Main plugin, ItemStack item) {
        long max = GoatHorns.maxClipMs(plugin);
        ItemMeta meta = item.getItemMeta();
        Long stored = meta == null ? null : (Long)meta.getPersistentDataContainer().get(CLIP_KEY, PersistentDataType.LONG);
        return stored == null || stored <= 0L ? max : Math.min(stored, max);
    }

    public static void clear(ItemStack item) {
        ItemUtils.clearDisc(item);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        meta.getPersistentDataContainer().remove(CLIP_KEY);
        item.setItemMeta(meta);
    }
}

