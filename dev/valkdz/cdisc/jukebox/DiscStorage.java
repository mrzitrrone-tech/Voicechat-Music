/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.NamespacedKey
 *  org.bukkit.inventory.ItemStack
 *  org.bukkit.inventory.meta.ItemMeta
 *  org.bukkit.persistence.PersistentDataContainer
 *  org.bukkit.persistence.PersistentDataType
 *  org.bukkit.plugin.Plugin
 *  org.bukkit.util.io.BukkitObjectInputStream
 *  org.bukkit.util.io.BukkitObjectOutputStream
 */
package dev.valkdz.cdisc.jukebox;

import dev.valkdz.cdisc.Main;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;

public final class DiscStorage {
    public static final NamespacedKey STORED_DISCS_KEY = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_stored_discs");

    private DiscStorage() {
    }

    public static void store(ItemStack jukebox, List<ItemStack> discs) {
        ItemMeta meta = jukebox.getItemMeta();
        if (meta == null) {
            return;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        if (discs.isEmpty()) {
            pdc.remove(STORED_DISCS_KEY);
        } else {
            byte[] encoded = DiscStorage.encode(discs);
            if (encoded == null) {
                return;
            }
            pdc.set(STORED_DISCS_KEY, PersistentDataType.BYTE_ARRAY, (Object)encoded);
        }
        jukebox.setItemMeta(meta);
    }

    public static List<ItemStack> read(ItemStack jukebox) {
        if (jukebox == null) {
            return new ArrayList<ItemStack>();
        }
        ItemMeta meta = jukebox.getItemMeta();
        if (meta == null) {
            return new ArrayList<ItemStack>();
        }
        byte[] encoded = (byte[])meta.getPersistentDataContainer().get(STORED_DISCS_KEY, PersistentDataType.BYTE_ARRAY);
        if (encoded == null) {
            return new ArrayList<ItemStack>();
        }
        ArrayList decoded = DiscStorage.decode(encoded);
        return decoded == null ? new ArrayList() : decoded;
    }

    public static boolean hasStoredDiscs(ItemStack jukebox) {
        if (jukebox == null) {
            return false;
        }
        ItemMeta meta = jukebox.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(STORED_DISCS_KEY, PersistentDataType.BYTE_ARRAY);
    }

    /*
     * Enabled aggressive exception aggregation
     */
    private static byte[] encode(List<ItemStack> discs) {
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();){
            Object object;
            try (BukkitObjectOutputStream out = new BukkitObjectOutputStream((OutputStream)bytes);){
                out.writeInt(discs.size());
                for (ItemStack disc : discs) {
                    out.writeObject((Object)disc);
                }
                out.flush();
                object = bytes.toByteArray();
            }
            return object;
        }
        catch (Exception e) {
            Main.getInstance().getLogger().warning("[CDisc] Could not store discs in the jukebox item: " + e.getMessage());
            return null;
        }
    }

    /*
     * Enabled aggressive exception aggregation
     */
    private static List<ItemStack> decode(byte[] encoded) {
        try (ByteArrayInputStream bytes = new ByteArrayInputStream(encoded);){
            ArrayList<ItemStack> arrayList;
            try (BukkitObjectInputStream in = new BukkitObjectInputStream((InputStream)bytes);){
                int count = in.readInt();
                ArrayList<ItemStack> discs = new ArrayList<ItemStack>(Math.max(0, count));
                for (int i = 0; i < count; ++i) {
                    Object read = in.readObject();
                    if (!(read instanceof ItemStack)) continue;
                    ItemStack disc = (ItemStack)read;
                    discs.add(disc);
                }
                arrayList = discs;
            }
            return arrayList;
        }
        catch (Exception e) {
            Main.getInstance().getLogger().warning("[CDisc] Could not read discs out of a jukebox item: " + e.getMessage());
            return null;
        }
    }
}

