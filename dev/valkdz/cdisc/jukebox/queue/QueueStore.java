/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.NamespacedKey
 *  org.bukkit.World
 *  org.bukkit.block.Block
 *  org.bukkit.block.BlockState
 *  org.bukkit.block.Jukebox
 *  org.bukkit.configuration.ConfigurationSection
 *  org.bukkit.configuration.file.YamlConfiguration
 *  org.bukkit.inventory.ItemStack
 *  org.bukkit.persistence.PersistentDataContainer
 *  org.bukkit.persistence.PersistentDataType
 *  org.bukkit.plugin.Plugin
 *  org.bukkit.util.io.BukkitObjectOutputStream
 */
package dev.valkdz.cdisc.jukebox.queue;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.jukebox.JukeboxListener;
import dev.valkdz.cdisc.jukebox.queue.DiscQueue;
import dev.valkdz.cdisc.util.Tasks;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.DeflaterOutputStream;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Jukebox;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.io.BukkitObjectOutputStream;

public final class QueueStore {
    private static final String FILE_NAME = "queues.yml";
    private static final int FORMAT = 1;
    private final Main plugin;
    private final NamespacedKey queueKey;
    private final Map<String, Saved> pending = new ConcurrentHashMap<String, Saved>();

    public QueueStore(Main plugin) {
        this.plugin = plugin;
        this.queueKey = new NamespacedKey((Plugin)plugin, "cdisc_queue");
    }

    private static String keyOf(Block block) {
        return block.getWorld().getName() + ";" + block.getX() + ";" + block.getY() + ";" + block.getZ();
    }

    public void load() {
        File file = new File(this.plugin.getDataFolder(), FILE_NAME);
        if (!file.exists()) {
            return;
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration((File)file);
        ConfigurationSection root = cfg.getConfigurationSection("queues");
        if (root == null) {
            return;
        }
        int count = 0;
        int discs = 0;
        for (String id : root.getKeys(false)) {
            ConfigurationSection entry = root.getConfigurationSection(id);
            if (entry == null) continue;
            String world = entry.getString("world");
            String data = entry.getString("data");
            if (world == null || data == null) continue;
            int x = entry.getInt("x");
            int y = entry.getInt("y");
            int z = entry.getInt("z");
            int filled = entry.getInt("discs", 0);
            this.pending.put(world + ";" + x + ";" + y + ";" + z, new Saved(world, x, y, z, filled, data));
            ++count;
            discs += filled;
        }
        if (count > 0) {
            this.plugin.getLogger().info("Loaded " + discs + " queued disc(s) across " + count + " jukebox(es); they move into the jukeboxes as their chunks load.");
        }
    }

    public DiscQueue take(Block block) {
        Saved saved = this.pending.remove(QueueStore.keyOf(block));
        if (saved == null) {
            return null;
        }
        DiscQueue queue = this.decode(QueueStore.bytesOf(saved.data()));
        if (queue == null) {
            this.plugin.getLogger().warning("[CDisc] Dropping an unreadable saved queue at " + QueueStore.keyOf(block) + ".");
        }
        return queue;
    }

    public DiscQueue readBlock(Block block) {
        if (!QueueStore.loaded(block)) {
            return null;
        }
        BlockState blockState = block.getState();
        if (!(blockState instanceof Jukebox)) {
            return null;
        }
        Jukebox jukebox = (Jukebox)blockState;
        byte[] data = (byte[])jukebox.getPersistentDataContainer().get(this.queueKey, PersistentDataType.BYTE_ARRAY);
        if (data == null) {
            return null;
        }
        DiscQueue queue = this.decode(data);
        if (queue == null) {
            this.plugin.getLogger().warning("[CDisc] Dropping an unreadable queue kept in the jukebox at " + QueueStore.keyOf(block) + ".");
        }
        return queue;
    }

    public boolean clearBlock(Block block) {
        if (!QueueStore.loaded(block)) {
            return false;
        }
        if (!QueueStore.onOwner(block)) {
            if (!this.plugin.isEnabled()) {
                return false;
            }
            Tasks.region((Plugin)this.plugin, block, () -> this.clearBlock(block));
            return true;
        }
        BlockState blockState = block.getState();
        if (!(blockState instanceof Jukebox)) {
            return true;
        }
        Jukebox jukebox = (Jukebox)blockState;
        PersistentDataContainer pdc = jukebox.getPersistentDataContainer();
        if (!pdc.has(this.queueKey, PersistentDataType.BYTE_ARRAY)) {
            return true;
        }
        pdc.remove(this.queueKey);
        JukeboxListener.updateQuietly((BlockState)jukebox);
        return true;
    }

    public void forget(Block block) {
        this.pending.remove(QueueStore.keyOf(block));
    }

    public boolean migratePending() {
        if (this.pending.isEmpty()) {
            return false;
        }
        boolean moved = false;
        for (Map.Entry<String, Saved> entry : this.pending.entrySet()) {
            byte[] data;
            Saved saved = entry.getValue();
            World world = Bukkit.getWorld((String)saved.world());
            if (world == null || !world.isChunkLoaded(saved.x() >> 4, saved.z() >> 4) || (data = QueueStore.bytesOf(saved.data())) == null || !this.writeBlock(world.getBlockAt(saved.x(), saved.y(), saved.z()), data)) continue;
            this.pending.remove(entry.getKey());
            moved = true;
        }
        return moved;
    }

    public void save(Map<Block, DiscQueue> live, boolean async) {
        YamlConfiguration cfg = new YamlConfiguration();
        int count = 0;
        for (Map.Entry<Block, DiscQueue> entry : live.entrySet()) {
            byte[] encoded;
            Block block = entry.getKey();
            DiscQueue queue = entry.getValue();
            if (queue.isEmpty() && this.clearBlock(block) || (encoded = this.encode(queue)) == null || this.writeBlock(block, encoded)) continue;
            String path = "queues." + count++;
            cfg.set(path + ".world", (Object)block.getWorld().getName());
            cfg.set(path + ".x", (Object)block.getX());
            cfg.set(path + ".y", (Object)block.getY());
            cfg.set(path + ".z", (Object)block.getZ());
            cfg.set(path + ".discs", (Object)queue.filledCount());
            cfg.set(path + ".data", (Object)Base64.getEncoder().encodeToString(encoded));
        }
        for (Saved saved : this.pending.values()) {
            String path = "queues." + count++;
            cfg.set(path + ".world", (Object)saved.world());
            cfg.set(path + ".x", (Object)saved.x());
            cfg.set(path + ".y", (Object)saved.y());
            cfg.set(path + ".z", (Object)saved.z());
            cfg.set(path + ".discs", (Object)saved.discs());
            cfg.set(path + ".data", (Object)saved.data());
        }
        String text = cfg.saveToString();
        int written = count;
        if (async && this.plugin.isEnabled()) {
            Tasks.async((Plugin)this.plugin, () -> this.write(text, written));
        } else {
            this.write(text, written);
        }
    }

    private boolean writeBlock(Block block, byte[] encoded) {
        if (!QueueStore.loaded(block)) {
            return false;
        }
        if (!QueueStore.onOwner(block)) {
            if (!this.plugin.isEnabled()) {
                return false;
            }
            Tasks.region((Plugin)this.plugin, block, () -> this.writeBlock(block, encoded));
            return true;
        }
        BlockState blockState = block.getState();
        if (!(blockState instanceof Jukebox)) {
            return false;
        }
        Jukebox jukebox = (Jukebox)blockState;
        PersistentDataContainer pdc = jukebox.getPersistentDataContainer();
        if (Arrays.equals(encoded, (byte[])pdc.get(this.queueKey, PersistentDataType.BYTE_ARRAY))) {
            return true;
        }
        pdc.set(this.queueKey, PersistentDataType.BYTE_ARRAY, (Object)encoded);
        JukeboxListener.updateQuietly((BlockState)jukebox);
        return true;
    }

    private static boolean onOwner(Block block) {
        return !Tasks.isFolia() || Tasks.owns(block.getLocation());
    }

    private static boolean loaded(Block block) {
        return block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4);
    }

    private void write(String text, int count) {
        File file = new File(this.plugin.getDataFolder(), FILE_NAME);
        if (count == 0) {
            if (file.exists() && !file.delete()) {
                this.plugin.getLogger().warning("[CDisc] Couldn't clear queues.yml.");
            }
            return;
        }
        try {
            File folder = file.getParentFile();
            if (folder != null) {
                folder.mkdirs();
            }
            File temp = new File(file.getParentFile(), "queues.yml.tmp");
            Files.write(temp.toPath(), text.getBytes(StandardCharsets.UTF_8), new OpenOption[0]);
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        catch (Exception e) {
            this.plugin.getLogger().warning("[CDisc] Couldn't save the jukebox queues: " + e.getMessage());
        }
    }

    private byte[] encode(DiscQueue queue) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DeflaterOutputStream deflated = new DeflaterOutputStream(bytes);
             BukkitObjectOutputStream out = new BukkitObjectOutputStream((OutputStream)deflated);){
            out.writeInt(1);
            out.writeInt(queue.getCurrentIndex());
            out.writeUTF(queue.getPolicy().name());
            out.writeInt(queue.filledCount());
            for (int i = 0; i < 42; ++i) {
                ItemStack disc = queue.getSlot(i);
                if (disc == null) continue;
                out.writeInt(i);
                out.writeObject((Object)disc);
            }
            out.writeBoolean(queue.isCrossfade());
        }
        catch (Exception e) {
            this.plugin.getLogger().warning("[CDisc] Couldn't encode a jukebox queue: " + e.getMessage());
            return null;
        }
        return bytes.toByteArray();
    }

    private static byte[] bytesOf(String encoded) {
        try {
            return Base64.getDecoder().decode(encoded);
        }
        catch (IllegalArgumentException e) {
            return null;
        }
    }

    /*
     * Exception decompiling
     */
    private DiscQueue decode(byte[] encoded) {
        /*
         * This method has failed to decompile.  When submitting a bug report, please provide this stack trace, and (if you hold appropriate legal rights) the relevant class file.
         * 
         * org.benf.cfr.reader.util.ConfusedCFRException: Started 4 blocks at once
         *     at org.benf.cfr.reader.bytecode.analysis.opgraph.Op04StructuredStatement.getStartingBlocks(Op04StructuredStatement.java:412)
         *     at org.benf.cfr.reader.bytecode.analysis.opgraph.Op04StructuredStatement.buildNestedBlocks(Op04StructuredStatement.java:487)
         *     at org.benf.cfr.reader.bytecode.analysis.opgraph.Op03SimpleStatement.createInitialStructuredBlock(Op03SimpleStatement.java:736)
         *     at org.benf.cfr.reader.bytecode.CodeAnalyser.getAnalysisInner(CodeAnalyser.java:850)
         *     at org.benf.cfr.reader.bytecode.CodeAnalyser.getAnalysisOrWrapFail(CodeAnalyser.java:278)
         *     at org.benf.cfr.reader.bytecode.CodeAnalyser.getAnalysis(CodeAnalyser.java:201)
         *     at org.benf.cfr.reader.entities.attributes.AttributeCode.analyse(AttributeCode.java:94)
         *     at org.benf.cfr.reader.entities.Method.analyse(Method.java:531)
         *     at org.benf.cfr.reader.entities.ClassFile.analyseMid(ClassFile.java:1055)
         *     at org.benf.cfr.reader.entities.ClassFile.analyseTop(ClassFile.java:942)
         *     at org.benf.cfr.reader.Driver.doJarVersionTypes(Driver.java:257)
         *     at org.benf.cfr.reader.Driver.doJar(Driver.java:139)
         *     at org.benf.cfr.reader.CfrDriverImpl.analyse(CfrDriverImpl.java:76)
         *     at org.benf.cfr.reader.Main.main(Main.java:54)
         */
        throw new IllegalStateException("Decompilation failed");
    }

    private record Saved(String world, int x, int y, int z, int discs, String data) {
    }
}

