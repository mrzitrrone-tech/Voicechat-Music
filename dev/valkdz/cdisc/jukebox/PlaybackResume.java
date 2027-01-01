/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.Chunk
 *  org.bukkit.Location
 *  org.bukkit.NamespacedKey
 *  org.bukkit.World
 *  org.bukkit.block.Block
 *  org.bukkit.block.BlockState
 *  org.bukkit.block.Jukebox
 *  org.bukkit.configuration.ConfigurationSection
 *  org.bukkit.configuration.file.YamlConfiguration
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.Listener
 *  org.bukkit.event.world.ChunkLoadEvent
 *  org.bukkit.inventory.ItemStack
 *  org.bukkit.inventory.meta.ItemMeta
 *  org.bukkit.persistence.PersistentDataContainer
 *  org.bukkit.persistence.PersistentDataType
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.jukebox;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import dev.valkdz.cdisc.jukebox.queue.RepeatMode;
import dev.valkdz.cdisc.util.Tasks;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Jukebox;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

public final class PlaybackResume
implements Listener {
    private static final String FILE_NAME = "playback.yml";
    private static final long SAVE_PERIOD_TICKS = 600L;
    private final Main plugin;
    private Tasks.Handle saveTask;
    private final AtomicLong versions = new AtomicLong();
    private long written;
    private final Map<String, List<Entry>> pending = new ConcurrentHashMap<String, List<Entry>>();

    public PlaybackResume(Main plugin) {
        this.plugin = plugin;
    }

    public boolean isEnabled() {
        return this.plugin.getConfig().getBoolean("resume-playback", true);
    }

    public void load() {
        File file = new File(this.plugin.getDataFolder(), FILE_NAME);
        if (!file.exists()) {
            return;
        }
        if (!this.isEnabled()) {
            file.delete();
            return;
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration((File)file);
        ConfigurationSection root = cfg.getConfigurationSection("jukeboxes");
        int count = 0;
        int playing = 0;
        if (root != null) {
            for (String key : root.getKeys(false)) {
                String world;
                ConfigurationSection entry = root.getConfigurationSection(key);
                if (entry == null || (world = entry.getString("world")) == null) continue;
                Entry saved = new Entry(world, entry.getInt("x"), entry.getInt("y"), entry.getInt("z"), entry.getLong("position", 0L), PlaybackResume.repeatOf(entry.getString("repeat")), entry.getBoolean("shuffle", false));
                this.pending.computeIfAbsent(saved.chunkKey(), k -> new ArrayList()).add(saved);
                ++count;
                if (!saved.hasTrack()) continue;
                ++playing;
            }
        }
        if (count > 0) {
            this.plugin.getLogger().info("Restoring " + count + " jukebox(es) as their chunks load, " + playing + " of them mid-track.");
        }
    }

    public void resumeLoadedChunks() {
        if (this.pending.isEmpty()) {
            return;
        }
        for (List<Entry> entries : List.copyOf(this.pending.values())) {
            for (Entry entry : List.copyOf(entries)) {
                World world = Bukkit.getWorld((String)entry.world());
                if (world == null || !world.isChunkLoaded(entry.x() >> 4, entry.z() >> 4)) continue;
                Tasks.inRegion((Plugin)this.plugin, new Location(world, (double)entry.x(), (double)entry.y(), (double)entry.z()), () -> this.resume(entry));
            }
        }
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        if (this.pending.isEmpty()) {
            return;
        }
        Chunk chunk = event.getChunk();
        List<Entry> entries = this.pending.remove(chunk.getWorld().getName() + ":" + chunk.getX() + ":" + chunk.getZ());
        if (entries == null) {
            return;
        }
        Location middle = new Location(chunk.getWorld(), (double)((chunk.getX() << 4) + 8), 0.0, (double)((chunk.getZ() << 4) + 8));
        Tasks.regionLater((Plugin)this.plugin, middle, () -> {
            for (Entry entry : entries) {
                this.resume(entry);
            }
        }, 20L);
    }

    private static RepeatMode repeatOf(String name) {
        if (name == null) {
            return RepeatMode.OFF;
        }
        try {
            return RepeatMode.valueOf(name);
        }
        catch (IllegalArgumentException e) {
            return RepeatMode.OFF;
        }
    }

    private void resume(Entry entry) {
        Jukebox jukebox;
        this.pending.computeIfPresent(entry.chunkKey(), (key, list) -> {
            list.remove(entry);
            return list.isEmpty() ? null : list;
        });
        World world = Bukkit.getWorld((String)entry.world());
        if (world == null) {
            return;
        }
        Block block = world.getBlockAt(entry.x(), entry.y(), entry.z());
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        apm.setRepeatMode(block, entry.repeat());
        apm.setShuffle(block, entry.shuffle());
        if (!entry.hasTrack()) {
            return;
        }
        BlockState blockState = block.getState();
        if (!(blockState instanceof Jukebox) || !(jukebox = (Jukebox)blockState).hasRecord()) {
            return;
        }
        if (apm.hasActiveSession(block)) {
            return;
        }
        ItemStack record = jukebox.getRecord();
        ItemMeta meta = record.getItemMeta();
        if (meta == null) {
            return;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        String query = (String)pdc.get(new NamespacedKey("cdisc", "cdisc_url"), PersistentDataType.STRING);
        if (query == null) {
            return;
        }
        String fallback = (String)pdc.get(new NamespacedKey("cdisc", "cdisc_fallback_url"), PersistentDataType.STRING);
        String title = (String)pdc.get(new NamespacedKey("cdisc", "cdisc_title"), PersistentDataType.STRING);
        String author = (String)pdc.get(new NamespacedKey("cdisc", "cdisc_author"), PersistentDataType.STRING);
        String fetch = (String)pdc.get(new NamespacedKey("cdisc", "music_fetch"), PersistentDataType.STRING);
        apm.seedQueue(block, record.clone(), true);
        apm.startPlaying(block, query, fallback, title, author, fetch, entry.positionMs());
    }

    public void start() {
        if (!this.isEnabled()) {
            return;
        }
        this.saveTask = Tasks.globalTimer((Plugin)this.plugin, () -> this.save(true), 600L, 600L);
    }

    public void save() {
        if (this.saveTask != null) {
            this.saveTask.cancel();
            this.saveTask = null;
        }
        this.save(false);
    }

    private void save(boolean async) {
        File file = new File(this.plugin.getDataFolder(), FILE_NAME);
        if (!this.isEnabled()) {
            if (file.exists()) {
                file.delete();
            }
            return;
        }
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        YamlConfiguration cfg = new YamlConfiguration();
        LinkedHashMap<Block, Long> positions = new LinkedHashMap<Block, Long>();
        for (Block block : apm.activeBlocks()) {
            PlaybackManager.PlaybackInfo info = apm.getPlaybackInfo(block);
            if (info == null || info.paused()) continue;
            positions.put(block, info.live() ? 0L : info.position());
        }
        LinkedHashSet blocks = new LinkedHashSet(positions.keySet());
        blocks.addAll(apm.blocksWithPlaybackModes());
        int count = 0;
        for (Block block : blocks) {
            RepeatMode repeat = apm.getRepeatMode(block);
            boolean shuffle = apm.isShuffle(block);
            Long position = (Long)positions.get(block);
            String key = "jukeboxes." + count++;
            cfg.set(key + ".world", (Object)block.getWorld().getName());
            cfg.set(key + ".x", (Object)block.getX());
            cfg.set(key + ".y", (Object)block.getY());
            cfg.set(key + ".z", (Object)block.getZ());
            cfg.set(key + ".position", (Object)(position == null ? -1L : position));
            if (repeat != RepeatMode.OFF) {
                cfg.set(key + ".repeat", (Object)repeat.name());
            }
            if (!shuffle) continue;
            cfg.set(key + ".shuffle", (Object)true);
        }
        for (List<Entry> entries : List.copyOf(this.pending.values())) {
            for (Entry entry : List.copyOf(entries)) {
                String key = "jukeboxes." + count++;
                cfg.set(key + ".world", (Object)entry.world());
                cfg.set(key + ".x", (Object)entry.x());
                cfg.set(key + ".y", (Object)entry.y());
                cfg.set(key + ".z", (Object)entry.z());
                cfg.set(key + ".position", (Object)entry.positionMs());
                if (entry.repeat() != RepeatMode.OFF) {
                    cfg.set(key + ".repeat", (Object)entry.repeat().name());
                }
                if (!entry.shuffle()) continue;
                cfg.set(key + ".shuffle", (Object)true);
            }
        }
        String text = count == 0 ? null : cfg.saveToString();
        long version = this.versions.incrementAndGet();
        if (async && this.plugin.isEnabled()) {
            Tasks.async((Plugin)this.plugin, () -> this.write(file, text, version));
        } else {
            this.write(file, text, version);
        }
    }

    private synchronized void write(File file, String text, long version) {
        if (version < this.written) {
            return;
        }
        this.written = version;
        if (text == null) {
            if (file.exists()) {
                file.delete();
            }
            return;
        }
        try {
            File folder = file.getParentFile();
            if (folder != null) {
                folder.mkdirs();
            }
            File temp = new File(folder, "playback.yml.tmp");
            Files.write(temp.toPath(), text.getBytes(StandardCharsets.UTF_8), new OpenOption[0]);
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        catch (Exception e) {
            this.plugin.getLogger().warning("Couldn't save what was playing: " + e.getMessage());
        }
    }

    private record Entry(String world, int x, int y, int z, long positionMs, RepeatMode repeat, boolean shuffle) {
        String chunkKey() {
            return this.world + ":" + (this.x >> 4) + ":" + (this.z >> 4);
        }

        boolean hasTrack() {
            return this.positionMs >= 0L;
        }
    }
}

