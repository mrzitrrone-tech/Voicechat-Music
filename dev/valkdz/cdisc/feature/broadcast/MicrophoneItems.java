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
package dev.valkdz.cdisc.feature.broadcast;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.broadcast.Microphone;
import java.util.List;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

public final class MicrophoneItems {
    public static final NamespacedKey MIC_KEY = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_mic");
    public static final NamespacedKey HOST_KEY = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_broadcast_host");

    private MicrophoneItems() {
    }

    public static ItemStack create(Main plugin, Player owner, Microphone mic, String stationName) {
        ItemStack item = new ItemStack(Material.LEVER);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(plugin.getMessageManager().get(owner, "broadcast.item.name", mic.color().chat(), MicrophoneItems.label(plugin, owner, mic)));
        meta.setLore(List.of(plugin.getMessageManager().get(owner, "broadcast.item.station", stationName), plugin.getMessageManager().get(owner, "broadcast.item.hint", new Object[0])));
        meta.getPersistentDataContainer().set(MIC_KEY, PersistentDataType.STRING, (Object)mic.id().toString());
        item.setItemMeta(meta);
        return item;
    }

    public static String label(Main plugin, Player viewer, Microphone mic) {
        return plugin.getMessageManager().get(viewer, mic.color().messageKey(), new Object[0]);
    }

    public static UUID micIdOf(ItemStack item) {
        String raw;
        if (item == null || item.getType() != Material.LEVER || !item.hasItemMeta()) {
            return null;
        }
        ItemMeta meta = item.getItemMeta();
        String string = raw = meta == null ? null : (String)meta.getPersistentDataContainer().get(MIC_KEY, PersistentDataType.STRING);
        if (raw == null) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        }
        catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static boolean isMicrophone(ItemStack item) {
        return MicrophoneItems.micIdOf(item) != null;
    }

    public static void setHost(ItemStack disc, UUID host) {
        ItemMeta meta = disc.getItemMeta();
        if (meta == null) {
            return;
        }
        meta.getPersistentDataContainer().set(HOST_KEY, PersistentDataType.STRING, (Object)host.toString());
        disc.setItemMeta(meta);
    }

    public static UUID hostOf(ItemStack disc) {
        String raw;
        if (disc == null || !disc.hasItemMeta()) {
            return null;
        }
        ItemMeta meta = disc.getItemMeta();
        String string = raw = meta == null ? null : (String)meta.getPersistentDataContainer().get(HOST_KEY, PersistentDataType.STRING);
        if (raw == null) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        }
        catch (IllegalArgumentException e) {
            return null;
        }
    }
}

