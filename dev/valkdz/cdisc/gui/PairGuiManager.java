/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.Chunk
 *  org.bukkit.Location
 *  org.bukkit.Material
 *  org.bukkit.World
 *  org.bukkit.block.Block
 *  org.bukkit.block.BlockState
 *  org.bukkit.block.Jukebox
 *  org.bukkit.command.CommandSender
 *  org.bukkit.entity.Player
 *  org.bukkit.inventory.Inventory
 *  org.bukkit.inventory.InventoryHolder
 *  org.bukkit.inventory.ItemStack
 *  org.bukkit.inventory.meta.ItemMeta
 */
package dev.valkdz.cdisc.gui;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.speaker.SpeakerGroup;
import dev.valkdz.cdisc.feature.speaker.SpeakerGroupManager;
import dev.valkdz.cdisc.feature.speaker.SpeakerSettings;
import dev.valkdz.cdisc.gui.GuiHeads;
import dev.valkdz.cdisc.gui.Icons;
import dev.valkdz.cdisc.gui.PairGuiHolder;
import dev.valkdz.cdisc.permission.Action;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Jukebox;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

public final class PairGuiManager {
    public static final int SIZE = 27;
    public static final int SLOT_MANAGE_BACK = 0;
    public static final int SLOT_INFO = 2;
    public static final int SLOT_ADD = 4;
    public static final int SLOT_DISSOLVE = 6;
    public static final int SLOT_BACK = 0;
    public static final int SETTINGS_SIZE = 9;
    public static final int SLOT_SETTINGS_BACK = 0;
    public static final int SLOT_NAME = 1;
    public static final int SLOT_CHANNEL = 2;
    public static final int SLOT_VOLUME = 3;
    public static final int SLOT_PARTICLES = 4;
    public static final int SLOT_UNLINK = 5;
    public static final int SLOT_PROMOTE = 6;
    public static final int ROW_START = 9;
    public static final int ROW_CAPACITY = 18;
    private final Map<UUID, Block> awaitingName = new ConcurrentHashMap<UUID, Block>();
    private final Map<UUID, Block> awaitingTag = new ConcurrentHashMap<UUID, Block>();
    private final Main plugin;

    public PairGuiManager(Main plugin) {
        this.plugin = plugin;
    }

    public void promptForName(Player player, Block block) {
        if (!this.plugin.getPermissions().allows((CommandSender)player, Action.PAIR_CREATE)) {
            return;
        }
        if (!this.plugin.getRegionGuard().require(player, block)) {
            return;
        }
        this.awaitingName.put(player.getUniqueId(), block);
        player.closeInventory();
        player.sendMessage(this.plugin.getMessageManager().get(player, "gui.pair.name_prompt", new Object[0]));
    }

    public Block getAwaitingName(Player player) {
        return this.awaitingName.get(player.getUniqueId());
    }

    public void cancelNaming(Player player) {
        this.awaitingName.remove(player.getUniqueId());
        this.awaitingTag.remove(player.getUniqueId());
    }

    public void promptForTag(Player player, Block block) {
        this.awaitingTag.put(player.getUniqueId(), block);
        player.closeInventory();
        player.sendMessage(this.plugin.getMessageManager().get(player, "gui.speaker.tag_prompt", new Object[0]));
    }

    public Block getAwaitingTag(Player player) {
        return this.awaitingTag.get(player.getUniqueId());
    }

    public void openManage(Player player, Block block) {
        if (!this.plugin.getPermissions().allows((CommandSender)player, Action.PAIR_MANAGE)) {
            return;
        }
        if (!this.plugin.getRegionGuard().require(player, block)) {
            return;
        }
        SpeakerGroup group = this.plugin.getSpeakerGroupManager().groupAt(block);
        if (group == null) {
            return;
        }
        Block main = group.main().getBlock();
        PairGuiHolder holder = new PairGuiHolder(PairGuiHolder.Mode.MANAGE, main);
        Inventory inventory = Bukkit.createInventory((InventoryHolder)holder, (int)27, (String)this.plugin.getMessageManager().get(player, "gui.pair.manage_title", group.name()));
        holder.setInventory(inventory);
        ItemStack filler = this.filler(player);
        for (int i = 0; i < 27; ++i) {
            inventory.setItem(i, filler);
        }
        inventory.setItem(0, this.backItem(player));
        inventory.setItem(2, this.infoItem(player, group));
        inventory.setItem(4, this.addItem(player, group));
        inventory.setItem(6, this.dissolveItem(player));
        ArrayList<Block> members = new ArrayList<Block>();
        members.add(main);
        for (Location speaker : group.speakers()) {
            members.add(speaker.getBlock());
        }
        ArrayList<Block> shown = new ArrayList<Block>();
        for (int i = 0; i < members.size() && i < 18; ++i) {
            Block member = (Block)members.get(i);
            shown.add(member);
            inventory.setItem(9 + i, this.memberItem(player, group, member, i == 0));
        }
        holder.setTargets(shown);
        player.openInventory(inventory);
    }

    public void openPicker(Player player, Block main) {
        if (!this.plugin.getPermissions().allows((CommandSender)player, Action.PAIR_MANAGE)) {
            return;
        }
        if (!this.plugin.getRegionGuard().require(player, main)) {
            return;
        }
        SpeakerGroup group = this.plugin.getSpeakerGroupManager().groupAt(main);
        if (group == null) {
            return;
        }
        PairGuiHolder holder = new PairGuiHolder(PairGuiHolder.Mode.PICKER, main);
        Inventory inventory = Bukkit.createInventory((InventoryHolder)holder, (int)27, (String)this.plugin.getMessageManager().get(player, "gui.pair.picker_title", new Object[0]));
        holder.setInventory(inventory);
        ItemStack filler = this.filler(player);
        for (int i = 0; i < 27; ++i) {
            inventory.setItem(i, filler);
        }
        inventory.setItem(0, this.backItem(player));
        List<Block> candidates = this.findCandidates(group);
        for (int i = 0; i < candidates.size(); ++i) {
            inventory.setItem(9 + i, this.candidateItem(player, group, candidates.get(i)));
        }
        holder.setTargets(candidates);
        if (candidates.isEmpty()) {
            inventory.setItem(13, this.placeholder(Icons.pick(player, GuiHeads.NONE, Material.BARRIER), this.plugin.getMessageManager().get(player, "gui.pair.picker_empty", new Object[0])));
        }
        player.openInventory(inventory);
    }

    public void openSettings(Player player, Block main, Block subject) {
        boolean isMain;
        boolean standalone;
        if (!this.plugin.getPermissions().allows((CommandSender)player, Action.PAIR_SETTINGS)) {
            return;
        }
        if (!this.plugin.getRegionGuard().require(player, main)) {
            return;
        }
        SpeakerGroup group = this.plugin.getSpeakerGroupManager().groupAt(main);
        boolean bl = standalone = group == null;
        if (standalone && !main.equals((Object)subject)) {
            return;
        }
        SpeakerSettings settings = SpeakerSettings.of(subject);
        boolean bl2 = isMain = standalone || group.isMain(subject.getLocation());
        String roleKey = standalone ? "gui.speaker.standalone" : (isMain ? "gui.pair.member.main" : "gui.pair.member.speaker");
        PairGuiHolder holder = new PairGuiHolder(PairGuiHolder.Mode.SETTINGS, main, subject);
        Inventory inventory = Bukkit.createInventory((InventoryHolder)holder, (int)9, (String)this.plugin.getMessageManager().get(player, "gui.speaker.title", this.displayName(player, settings, roleKey)));
        holder.setInventory(inventory);
        ItemStack filler = this.filler(player);
        for (int i = 0; i < 9; ++i) {
            inventory.setItem(i, filler);
        }
        inventory.setItem(0, this.backItem(player));
        inventory.setItem(1, this.nameItem(player, subject, settings, roleKey));
        inventory.setItem(2, this.channelItem(player, settings));
        inventory.setItem(3, this.volumeItem(player, settings));
        inventory.setItem(4, this.particlesItem(player, settings));
        if (!isMain) {
            inventory.setItem(5, this.unlinkItem(player));
            inventory.setItem(6, this.promoteItem(player));
        }
        player.openInventory(inventory);
    }

    private ItemStack nameItem(Player player, Block block, SpeakerSettings settings, String roleKey) {
        ItemStack item = Icons.pick(player, GuiHeads.RENAME, Material.NAME_TAG);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.displayName(player, settings, roleKey));
        meta.setLore(List.of(this.plugin.getMessageManager().get(player, "gui.pair.member.at", PairGuiManager.describe(block.getLocation())), this.plugin.getMessageManager().get(player, "gui.speaker.tag_hint", new Object[0])));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack channelItem(Player player, SpeakerSettings settings) {
        ItemStack item = Icons.pick(player, GuiHeads.CHANNELS, Material.BREWING_STAND);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.speaker.channel", new Object[0]));
        ArrayList<Object> lore = new ArrayList<Object>();
        for (SpeakerSettings.Channel option : SpeakerSettings.Channel.values()) {
            String label = this.plugin.getMessageManager().get(player, "gui.channels.mode." + option.key(), new Object[0]);
            lore.add((option == settings.channel() ? "\u00a7a\u25b6 \u00a7f" : "\u00a78\u2022 \u00a77") + label);
        }
        lore.add(this.plugin.getMessageManager().get(player, "gui.speaker.channel_hint", new Object[0]));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack volumeItem(Player player, SpeakerSettings settings) {
        boolean muted = settings.isMuted();
        ItemStack item = Icons.pick(player, muted ? GuiHeads.VOLUME_MUTE : (settings.volume() * 2 < 100 ? GuiHeads.VOLUME_LOW : GuiHeads.VOLUME_HIGH), muted ? Material.BARRIER : Material.NOTE_BLOCK);
        item.setAmount(muted ? 1 : Math.max(1, settings.volume() / 10));
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(muted ? this.plugin.getMessageManager().get(player, "gui.speaker.muted", new Object[0]) : this.plugin.getMessageManager().get(player, "gui.speaker.volume", String.valueOf(settings.volume())));
        meta.setLore(List.of(this.plugin.getMessageManager().get(player, "gui.speaker.volume_hint", new Object[0])));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack particlesItem(Player player, SpeakerSettings settings) {
        ItemStack item = settings.particles() ? Icons.pick(player, GuiHeads.PARTICLES_ON, Material.LIME_WOOL) : Icons.pick(player, GuiHeads.PARTICLES_OFF, Material.GRAY_WOOL);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.speaker.particles", new Object[0]));
        meta.setLore(List.of(this.plugin.getMessageManager().get(player, settings.particles() ? "gui.speaker.particles_on" : "gui.speaker.particles_off", new Object[0])));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack promoteItem(Player player) {
        ItemStack item = Icons.pick(player, GuiHeads.PROMOTE, Material.JUKEBOX);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.speaker.promote", new Object[0]));
        meta.setLore(List.of(this.plugin.getMessageManager().get(player, "gui.speaker.promote_hint", new Object[0])));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack unlinkItem(Player player) {
        ItemStack item = Icons.pick(player, GuiHeads.UNLINK, Material.RED_WOOL);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.speaker.unlink", new Object[0]));
        meta.setLore(List.of(this.plugin.getMessageManager().get(player, "gui.speaker.unlink_hint", new Object[0])));
        item.setItemMeta(meta);
        return item;
    }

    private List<Block> findCandidates(SpeakerGroup group) {
        ArrayList<Block> found = new ArrayList<Block>();
        Location main = group.main();
        World world = main.getWorld();
        if (world == null) {
            return found;
        }
        int range = this.plugin.cdiscConfig().getSpeakerMaxDistance();
        double rangeSq = (double)range * (double)range;
        int chunkRadius = (range >> 4) + 1;
        int centreX = main.getBlockX() >> 4;
        int centreZ = main.getBlockZ() >> 4;
        SpeakerGroupManager groups = this.plugin.getSpeakerGroupManager();
        for (int cx = centreX - chunkRadius; cx <= centreX + chunkRadius; ++cx) {
            for (int cz = centreZ - chunkRadius; cz <= centreZ + chunkRadius; ++cz) {
                if (!world.isChunkLoaded(cx, cz)) continue;
                Chunk chunk = world.getChunkAt(cx, cz);
                for (BlockState state : chunk.getTileEntities()) {
                    Block block;
                    if (!(state instanceof Jukebox) || (block = state.getBlock()).getLocation().distanceSquared(main) > rangeSq || groups.groupAt(block) != null) continue;
                    found.add(block);
                    if (found.size() < 18) continue;
                    return found;
                }
            }
        }
        return found;
    }

    private ItemStack infoItem(Player player, SpeakerGroup group) {
        ItemStack item = Icons.pick(player, GuiHeads.PAIR, Material.NOTE_BLOCK);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.pair.info.name", group.name()));
        ArrayList<String> lore = new ArrayList<String>();
        lore.add(this.plugin.getMessageManager().get(player, "gui.pair.info.members", String.valueOf(group.size()), String.valueOf(this.plugin.cdiscConfig().getSpeakerMaxPerGroup())));
        lore.add(this.plugin.getMessageManager().get(player, "gui.pair.info.main", PairGuiManager.describe(group.main())));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack addItem(Player player, SpeakerGroup group) {
        boolean full = group.size() >= this.plugin.cdiscConfig().getSpeakerMaxPerGroup();
        ItemStack item = full ? Icons.pick(player, GuiHeads.ADD_FULL, Material.BARRIER) : Icons.pick(player, GuiHeads.ADD, Material.LIME_WOOL);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, full ? "gui.pair.add.full" : "gui.pair.add.name", new Object[0]));
        meta.setLore(List.of(this.plugin.getMessageManager().get(player, "gui.pair.add.hint", String.valueOf(this.plugin.cdiscConfig().getSpeakerMaxDistance()))));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack dissolveItem(Player player) {
        ItemStack item = Icons.pick(player, GuiHeads.DISSOLVE, Material.RED_WOOL);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.pair.dissolve.name", new Object[0]));
        meta.setLore(List.of(this.plugin.getMessageManager().get(player, "gui.pair.dissolve.hint", new Object[0])));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack memberItem(Player player, SpeakerGroup group, Block block, boolean isMain) {
        SpeakerSettings settings = SpeakerSettings.of(block);
        ItemStack item = new ItemStack(isMain ? Material.JUKEBOX : Material.NOTE_BLOCK);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.displayName(player, settings, isMain ? "gui.pair.member.main" : "gui.pair.member.speaker"));
        ArrayList<String> lore = new ArrayList<String>();
        if (settings.tag() != null && !settings.tag().isEmpty()) {
            lore.add(this.plugin.getMessageManager().get(player, isMain ? "gui.pair.member.role_main" : "gui.pair.member.role_speaker", new Object[0]));
        }
        lore.add(this.plugin.getMessageManager().get(player, "gui.pair.member.at", PairGuiManager.describe(block.getLocation())));
        lore.add(this.plugin.getMessageManager().get(player, "gui.pair.member.channel", this.plugin.getMessageManager().get(player, "gui.channels.mode." + settings.channel().key(), new Object[0])));
        lore.add(settings.isMuted() ? this.plugin.getMessageManager().get(player, "gui.speaker.muted", new Object[0]) : this.plugin.getMessageManager().get(player, "gui.pair.member.volume", String.valueOf(settings.volume())));
        lore.add(this.plugin.getMessageManager().get(player, "gui.pair.member.settings_hint", new Object[0]));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack candidateItem(Player player, SpeakerGroup group, Block block) {
        SpeakerSettings settings = SpeakerSettings.of(block);
        ItemStack item = new ItemStack(Material.JUKEBOX);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.displayName(player, settings, "gui.pair.candidate.name"));
        ArrayList<String> lore = new ArrayList<String>();
        lore.add(this.plugin.getMessageManager().get(player, "gui.pair.member.at", PairGuiManager.describe(block.getLocation())));
        lore.add(this.plugin.getMessageManager().get(player, "gui.pair.candidate.distance", String.valueOf((int)block.getLocation().distance(group.main()))));
        lore.add(this.plugin.getMessageManager().get(player, "gui.pair.candidate.hint", new Object[0]));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private String displayName(Player player, SpeakerSettings settings, String fallbackKey) {
        String tag = settings.tag();
        if (tag != null && !tag.isEmpty()) {
            return "\u00a7f" + tag;
        }
        return this.plugin.getMessageManager().get(player, fallbackKey, new Object[0]);
    }

    private ItemStack backItem(Player player) {
        return this.placeholder(Icons.pick(player, GuiHeads.BACK, Material.ARROW), this.plugin.getMessageManager().get(player, "gui.pair.back", new Object[0]));
    }

    private ItemStack filler(Player player) {
        return this.placeholder(Icons.pane(player, Material.BLACK_STAINED_GLASS_PANE), " ");
    }

    private ItemStack placeholder(Material material, String name) {
        return this.placeholder(new ItemStack(material), name);
    }

    private ItemStack placeholder(ItemStack item, String name) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            item.setItemMeta(meta);
        }
        return item;
    }

    private static String describe(Location location) {
        return location.getBlockX() + ", " + location.getBlockY() + ", " + location.getBlockZ();
    }
}

