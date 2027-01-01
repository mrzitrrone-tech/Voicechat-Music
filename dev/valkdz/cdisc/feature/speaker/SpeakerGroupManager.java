/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.Location
 *  org.bukkit.World
 *  org.bukkit.block.Block
 *  org.bukkit.block.BlockState
 *  org.bukkit.block.Jukebox
 *  org.bukkit.command.CommandSender
 *  org.bukkit.configuration.ConfigurationSection
 *  org.bukkit.configuration.file.FileConfiguration
 *  org.bukkit.configuration.file.YamlConfiguration
 *  org.bukkit.entity.Player
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.feature.speaker;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.speaker.SpeakerGroup;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import dev.valkdz.cdisc.jukebox.queue.DiscQueue;
import dev.valkdz.cdisc.permission.Perms;
import dev.valkdz.cdisc.util.Tasks;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Jukebox;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

public final class SpeakerGroupManager {
    private final Main plugin;
    private final File file;
    private final Map<UUID, SpeakerGroup> groups = new ConcurrentHashMap<UUID, SpeakerGroup>();
    private final Map<String, SpeakerGroup> byBlock = new ConcurrentHashMap<String, SpeakerGroup>();
    private final AtomicReference<FileConfiguration> unsaved = new AtomicReference();
    private final Object saveLock = new Object();

    public SpeakerGroupManager(Main plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "speakers.yml");
        this.load();
    }

    public SpeakerGroup groupAt(Block block) {
        return block == null ? null : this.byBlock.get(SpeakerGroupManager.key(block.getLocation()));
    }

    public boolean isSpeaker(Block block) {
        SpeakerGroup group = this.groupAt(block);
        return group != null && !group.isMain(block.getLocation());
    }

    public boolean isMain(Block block) {
        SpeakerGroup group = this.groupAt(block);
        return group != null && group.isMain(block.getLocation());
    }

    public SpeakerGroup byId(UUID id) {
        return this.groups.get(id);
    }

    public boolean canManage(Player player, SpeakerGroup group) {
        if (group == null) {
            return true;
        }
        if (Perms.isAdmin((CommandSender)player)) {
            return true;
        }
        if (!this.plugin.cdiscConfig().isSpeakerProtectionEnabled()) {
            return true;
        }
        UUID owner = group.owner();
        return owner == null || owner.equals(player.getUniqueId());
    }

    public boolean canManageAt(Player player, Block block) {
        return this.canManage(player, this.groupAt(block));
    }

    public SpeakerGroup byName(String name) {
        for (SpeakerGroup group : this.groups.values()) {
            if (!group.name().equalsIgnoreCase(name)) continue;
            return group;
        }
        return null;
    }

    public Collection<SpeakerGroup> all() {
        return new ArrayList<SpeakerGroup>(this.groups.values());
    }

    public List<SpeakerGroup> ownedBy(UUID owner) {
        ArrayList<SpeakerGroup> result = new ArrayList<SpeakerGroup>();
        for (SpeakerGroup group : this.groups.values()) {
            if (!owner.equals(group.owner())) continue;
            result.add(group);
        }
        return result;
    }

    public SpeakerGroup create(String name, UUID owner, Block main) {
        SpeakerGroup group = new SpeakerGroup(UUID.randomUUID(), name, owner, main.getLocation());
        this.groups.put(group.id(), group);
        this.byBlock.put(SpeakerGroupManager.key(main.getLocation()), group);
        this.save();
        return group;
    }

    public PairResult canAdd(SpeakerGroup group, Block speaker) {
        if (!this.plugin.cdiscConfig().isSpeakerGroupEnabled()) {
            return PairResult.DISABLED;
        }
        if (this.groupAt(speaker) != null) {
            return PairResult.ALREADY_PAIRED;
        }
        if (this.busy(speaker)) {
            return PairResult.BUSY;
        }
        Location main = group.main();
        if (main.getWorld() == null || !main.getWorld().equals((Object)speaker.getWorld())) {
            return PairResult.DIFFERENT_WORLD;
        }
        int max = this.plugin.cdiscConfig().getSpeakerMaxDistance();
        if (main.distanceSquared(speaker.getLocation()) > (double)max * (double)max) {
            return PairResult.TOO_FAR;
        }
        if (group.size() >= this.plugin.cdiscConfig().getSpeakerMaxPerGroup()) {
            return PairResult.GROUP_FULL;
        }
        return PairResult.OK;
    }

    private boolean busy(Block speaker) {
        Jukebox jukebox;
        PlaybackManager audio = this.plugin.getAudioPlayerManager();
        if (audio.hasActiveSession(speaker)) {
            return true;
        }
        DiscQueue queue = audio.getQueue(speaker);
        if (queue != null && !queue.isEmpty()) {
            return true;
        }
        BlockState blockState = speaker.getState();
        return blockState instanceof Jukebox && (jukebox = (Jukebox)blockState).hasRecord();
    }

    public boolean addSpeaker(SpeakerGroup group, Block speaker) {
        if (this.canAdd(group, speaker) != PairResult.OK) {
            return false;
        }
        if (!group.addSpeaker(speaker.getLocation())) {
            return false;
        }
        this.byBlock.put(SpeakerGroupManager.key(speaker.getLocation()), group);
        this.save();
        return true;
    }

    public boolean removeSpeaker(SpeakerGroup group, Block speaker) {
        if (!group.removeSpeaker(speaker.getLocation())) {
            return false;
        }
        this.byBlock.remove(SpeakerGroupManager.key(speaker.getLocation()));
        this.save();
        return true;
    }

    public boolean promote(SpeakerGroup group, Block target) {
        if (!group.promote(target.getLocation())) {
            return false;
        }
        this.save();
        return true;
    }

    public void dissolve(SpeakerGroup group) {
        this.groups.remove(group.id());
        this.byBlock.remove(SpeakerGroupManager.key(group.main()));
        for (Location speaker : group.speakers()) {
            this.byBlock.remove(SpeakerGroupManager.key(speaker));
        }
        this.save();
    }

    public boolean onMemberRemoved(Block block) {
        SpeakerGroup group = this.groupAt(block);
        if (group == null) {
            return false;
        }
        if (group.isMain(block.getLocation())) {
            this.dissolve(group);
            return true;
        }
        this.removeSpeaker(group, block);
        return false;
    }

    private void load() {
        this.flush();
        this.groups.clear();
        this.byBlock.clear();
        if (!this.file.exists()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration((File)this.file);
        ConfigurationSection root = yaml.getConfigurationSection("groups");
        if (root == null) {
            return;
        }
        for (String rawId : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(rawId);
            if (section == null) continue;
            try {
                Location main = SpeakerGroupManager.parse(section.getString("main"));
                if (main == null) {
                    this.plugin.getLogger().warning("Speaker group '" + section.getString("name") + "' refers to a missing world, dropping it");
                    continue;
                }
                String ownerRaw = section.getString("owner");
                SpeakerGroup group = new SpeakerGroup(UUID.fromString(rawId), section.getString("name", "?"), ownerRaw == null ? null : UUID.fromString(ownerRaw), main);
                for (String rawSpeaker : section.getStringList("speakers")) {
                    Location speaker = SpeakerGroupManager.parse(rawSpeaker);
                    if (speaker == null) continue;
                    group.addSpeaker(speaker);
                }
                this.groups.put(group.id(), group);
                this.byBlock.put(SpeakerGroupManager.key(group.main()), group);
                for (Location speaker : group.speakers()) {
                    this.byBlock.put(SpeakerGroupManager.key(speaker), group);
                }
            }
            catch (IllegalArgumentException e) {
                this.plugin.getLogger().warning("Skipping malformed speaker group '" + rawId + "': " + String.valueOf(e));
            }
        }
        if (!this.groups.isEmpty()) {
            this.plugin.getLogger().info("Loaded " + this.groups.size() + " speaker group(s).");
        }
    }

    public void save() {
        if (this.unsaved.getAndSet(this.snapshot()) != null) {
            return;
        }
        if (!this.plugin.isEnabled()) {
            this.flush();
            return;
        }
        Tasks.async((Plugin)this.plugin, this::flush);
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public void flush() {
        Object object = this.saveLock;
        synchronized (object) {
            FileConfiguration yaml = this.unsaved.getAndSet(null);
            if (yaml != null) {
                this.write(yaml);
            }
        }
    }

    private FileConfiguration snapshot() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (SpeakerGroup group : this.groups.values()) {
            String path = "groups." + String.valueOf(group.id());
            yaml.set(path + ".name", (Object)group.name());
            yaml.set(path + ".owner", group.owner() == null ? null : group.owner().toString());
            yaml.set(path + ".main", (Object)SpeakerGroupManager.serialize(group.main()));
            ArrayList<String> speakers = new ArrayList<String>();
            for (Location speaker : group.speakers()) {
                speakers.add(SpeakerGroupManager.serialize(speaker));
            }
            yaml.set(path + ".speakers", speakers);
        }
        return yaml;
    }

    private void write(FileConfiguration yaml) {
        try {
            if (!this.plugin.getDataFolder().exists() && !this.plugin.getDataFolder().mkdirs()) {
                this.plugin.getLogger().warning("Could not create the plugin folder, speaker groups not saved");
                return;
            }
            yaml.save(this.file);
        }
        catch (IOException e) {
            this.plugin.getLogger().severe("Failed to save speaker groups: " + String.valueOf(e));
        }
    }

    public void reload() {
        this.load();
    }

    static boolean sameBlock(Location a, Location b) {
        if (a == null || b == null) {
            return false;
        }
        if (a.getWorld() == null || b.getWorld() == null) {
            return false;
        }
        return a.getWorld().equals((Object)b.getWorld()) && a.getBlockX() == b.getBlockX() && a.getBlockY() == b.getBlockY() && a.getBlockZ() == b.getBlockZ();
    }

    private static String key(Location location) {
        World world = location.getWorld();
        return (world == null ? "?" : world.getName()) + ":" + location.getBlockX() + ":" + location.getBlockY() + ":" + location.getBlockZ();
    }

    private static String serialize(Location location) {
        return SpeakerGroupManager.key(location);
    }

    private static Location parse(String raw) {
        if (raw == null) {
            return null;
        }
        int z = raw.lastIndexOf(58);
        if (z < 0) {
            return null;
        }
        int y = raw.lastIndexOf(58, z - 1);
        if (y < 0) {
            return null;
        }
        int x = raw.lastIndexOf(58, y - 1);
        if (x < 0) {
            return null;
        }
        World world = Bukkit.getWorld((String)raw.substring(0, x));
        if (world == null) {
            return null;
        }
        return new Location(world, (double)Integer.parseInt(raw.substring(x + 1, y)), (double)Integer.parseInt(raw.substring(y + 1, z)), (double)Integer.parseInt(raw.substring(z + 1)));
    }

    public static enum PairResult {
        OK,
        DISABLED,
        ALREADY_PAIRED,
        DIFFERENT_WORLD,
        TOO_FAR,
        GROUP_FULL,
        BUSY;

    }
}

