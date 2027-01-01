/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.Material
 *  org.bukkit.block.Block
 *  org.bukkit.command.CommandSender
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.inventory.Inventory
 *  org.bukkit.inventory.InventoryHolder
 *  org.bukkit.inventory.ItemStack
 *  org.bukkit.inventory.meta.ItemMeta
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.gui;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.disc.ItemUtils;
import dev.valkdz.cdisc.feature.speaker.SpeakerGroup;
import dev.valkdz.cdisc.gui.ConfirmGuiHolder;
import dev.valkdz.cdisc.gui.GuiHeads;
import dev.valkdz.cdisc.gui.Icons;
import dev.valkdz.cdisc.gui.QueueGuiHolder;
import dev.valkdz.cdisc.gui.ScreenPreferences;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import dev.valkdz.cdisc.jukebox.queue.DiscQueue;
import dev.valkdz.cdisc.jukebox.queue.PlayedPolicy;
import dev.valkdz.cdisc.permission.Action;
import dev.valkdz.cdisc.util.Tasks;
import java.util.ArrayList;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;

public class QueueGuiManager {
    public static final int SIZE = 54;
    public static final int SLOT_EXIT = 9;
    public static final int SLOT_NEXT = 18;
    public static final int SLOT_CURRENT = 27;
    public static final int SLOT_POLICY = 36;
    public static final int SLOT_PAIR = 45;
    public static final int CONFIRM_SIZE = 9;
    public static final int CONFIRM_SLOT_YES = 2;
    public static final int CONFIRM_SLOT_DISC = 4;
    public static final int CONFIRM_SLOT_NO = 6;
    private static final Set<Integer> FILLER_SLOTS = Set.of(Integer.valueOf(0), Integer.valueOf(1), Integer.valueOf(10), Integer.valueOf(19), Integer.valueOf(28), Integer.valueOf(37), Integer.valueOf(46));
    public static final int[] QUEUE_SLOTS = QueueGuiManager.buildQueueSlots();
    private final Map<Block, Set<Player>> openViewers = new ConcurrentHashMap<Block, Set<Player>>();
    private final Main plugin;

    private static int[] buildQueueSlots() {
        int[] out = new int[42];
        int i = 0;
        for (int row = 0; row < 6; ++row) {
            for (int col = 2; col < 9; ++col) {
                out[i++] = row * 9 + col;
            }
        }
        return out;
    }

    public QueueGuiManager(Main plugin) {
        this.plugin = plugin;
    }

    public void open(Player player, Block block) {
        if (!this.plugin.getPermissions().allows((CommandSender)player, Action.QUEUE_OPEN)) {
            return;
        }
        if (!this.plugin.getRegionGuard().require(player, block)) {
            return;
        }
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        if (!apm.hasActiveSession(block) && apm.getQueue(block) == null && block.getType() != Material.JUKEBOX) {
            return;
        }
        if (this.plugin.getJukeboxViewers().heldByOther(block, player)) {
            player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, "gui.queue.busy", new Object[0]));
            return;
        }
        int gen = apm.getGeneration(block);
        this.plugin.getScreenPreferences().setLast(player.getUniqueId(), ScreenPreferences.Screen.QUEUE);
        QueueGuiHolder holder = new QueueGuiHolder(block, gen);
        String title = this.plugin.getMessageManager().get(player, "gui.queue.title", new Object[0]);
        Inventory inventory = Bukkit.createInventory((InventoryHolder)holder, (int)54, (String)title);
        holder.setInventory(inventory);
        DiscQueue queue = apm.getOrCreateQueue(block);
        this.render(player, inventory, block, queue);
        player.openInventory(inventory);
        this.plugin.getJukeboxViewers().claim(block, player);
        this.openViewers.computeIfAbsent(block, b -> ConcurrentHashMap.newKeySet()).add(player);
    }

    public void onClosed(Player player, Block block, Inventory inventory) {
        this.persist(inventory, block);
        Set<Player> viewers = this.openViewers.get(block);
        if (viewers != null) {
            viewers.remove(player);
            if (viewers.isEmpty()) {
                this.openViewers.remove(block);
            }
        }
        this.plugin.getJukeboxViewers().release(block, player);
    }

    public void onConfirmClosed(Player player, Block block) {
        this.plugin.getJukeboxViewers().release(block, player);
    }

    public void forceCloseFor(Block block) {
        this.plugin.getJukeboxViewers().clear(block);
        Set<Player> viewers = this.openViewers.remove(block);
        if (viewers == null) {
            return;
        }
        for (Player p : viewers) {
            if (!p.isOnline()) continue;
            Tasks.onEntity((Plugin)this.plugin, (Entity)p, () -> ((Player)p).closeInventory());
        }
    }

    public void persist(Inventory inventory, Block block) {
        InventoryHolder inventoryHolder = inventory.getHolder();
        if (!(inventoryHolder instanceof QueueGuiHolder)) {
            return;
        }
        QueueGuiHolder holder = (QueueGuiHolder)inventoryHolder;
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        DiscQueue queue = apm.getQueue(block);
        if (queue == null) {
            return;
        }
        ItemStack[] shown = holder.shown();
        int current = queue.getCurrentIndex();
        ItemStack takenCurrent = null;
        for (int i = 0; i < QUEUE_SLOTS.length; ++i) {
            ItemStack now = QueueGuiManager.copyOf(inventory.getItem(QUEUE_SLOTS[i]));
            if (Objects.equals(now, shown[i])) continue;
            if (!Objects.equals(queue.getSlot(i), shown[i])) {
                if (now != null) {
                    block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 1.1, 0.5), now);
                }
                shown[i] = QueueGuiManager.copyOf(queue.getSlot(i));
                inventory.setItem(QUEUE_SLOTS[i], shown[i]);
                continue;
            }
            if (now != null && !ItemUtils.isCdiscDisc(now)) {
                block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 1.1, 0.5), now);
                inventory.setItem(QUEUE_SLOTS[i], null);
                now = null;
            }
            if (i == current && shown[i] != null) {
                takenCurrent = shown[i];
            }
            queue.setSlot(i, now);
            shown[i] = QueueGuiManager.copyOf(now);
        }
        if (takenCurrent != null) {
            apm.releaseCurrentDisc(block, takenCurrent);
        }
    }

    public void schedulePersist(Block block, Inventory inventory) {
        Tasks.region((Plugin)this.plugin, block, () -> this.persist(inventory, block));
    }

    private static ItemStack copyOf(ItemStack item) {
        return item == null || item.getType().isAir() ? null : item.clone();
    }

    private void paintCells(Inventory inventory, DiscQueue queue) {
        InventoryHolder inventoryHolder = inventory.getHolder();
        if (!(inventoryHolder instanceof QueueGuiHolder)) {
            return;
        }
        QueueGuiHolder holder = (QueueGuiHolder)inventoryHolder;
        for (int i = 0; i < QUEUE_SLOTS.length; ++i) {
            holder.shown()[i] = QueueGuiManager.copyOf(queue.getSlot(i));
            inventory.setItem(QUEUE_SLOTS[i], holder.shown()[i]);
        }
    }

    public boolean hasViewer(Block block) {
        Set<Player> viewers = this.openViewers.get(block);
        return viewers != null && !viewers.isEmpty();
    }

    public void refreshOpen(Block block) {
        Set<Player> viewers = this.openViewers.get(block);
        if (viewers == null || viewers.isEmpty()) {
            return;
        }
        DiscQueue queue = this.plugin.getAudioPlayerManager().getOrCreateQueue(block);
        for (Player p : viewers) {
            QueueGuiHolder holder;
            Inventory inv;
            InventoryHolder inventoryHolder;
            if (!p.isOnline() || !((inventoryHolder = (inv = p.getOpenInventory().getTopInventory()).getHolder()) instanceof QueueGuiHolder) || !(holder = (QueueGuiHolder)inventoryHolder).getBlock().equals((Object)block)) continue;
            this.persist(inv, block);
            this.paintCells(inv, queue);
            this.renderControls(p, inv, queue, block);
        }
    }

    public void openPlayConfirm(Player player, Block block, int queueIndex) {
        if (!this.plugin.getPermissions().allows((CommandSender)player, Action.QUEUE_PLAY)) {
            return;
        }
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        DiscQueue queue = apm.getQueue(block);
        if (queue == null) {
            return;
        }
        ItemStack disc = queue.getSlot(queueIndex);
        if (disc == null) {
            return;
        }
        ConfirmGuiHolder holder = new ConfirmGuiHolder(block, apm.getGeneration(block), queueIndex);
        String title = this.plugin.getMessageManager().get(player, "gui.queue.confirm.title", new Object[0]);
        Inventory inv = Bukkit.createInventory((InventoryHolder)holder, (int)9, (String)title);
        holder.setInventory(inv);
        ItemStack filler = this.filler(player);
        for (int i = 0; i < 9; ++i) {
            inv.setItem(i, filler);
        }
        inv.setItem(2, this.namedItem(Material.LIME_WOOL, this.plugin.getMessageManager().get(player, "gui.queue.confirm.accept", new Object[0])));
        inv.setItem(6, this.namedItem(Material.RED_WOOL, this.plugin.getMessageManager().get(player, "gui.queue.confirm.decline", new Object[0])));
        inv.setItem(4, disc.clone());
        player.openInventory(inv);
        this.plugin.getJukeboxViewers().claim(block, player);
    }

    private ItemStack namedItem(Material material, String name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            item.setItemMeta(meta);
        }
        return item;
    }

    public void refreshControls(Player player, Block block) {
        QueueGuiHolder holder;
        Inventory inv = player.getOpenInventory().getTopInventory();
        InventoryHolder inventoryHolder = inv.getHolder();
        if (!(inventoryHolder instanceof QueueGuiHolder) || !(holder = (QueueGuiHolder)inventoryHolder).getBlock().equals((Object)block)) {
            return;
        }
        DiscQueue queue = this.plugin.getAudioPlayerManager().getOrCreateQueue(block);
        this.renderControls(player, inv, queue, block);
    }

    private void render(Player player, Inventory inventory, Block block, DiscQueue queue) {
        ItemStack filler = this.filler(player);
        for (int slot : FILLER_SLOTS) {
            inventory.setItem(slot, filler);
        }
        this.paintCells(inventory, queue);
        this.renderControls(player, inventory, queue, block);
    }

    private void renderControls(Player player, Inventory inventory, DiscQueue queue) {
        inventory.setItem(9, this.exitItem(player));
        inventory.setItem(27, this.currentItem(player, queue));
        inventory.setItem(18, this.nextItem(player, queue));
        inventory.setItem(36, this.policyItem(player, queue));
    }

    private void renderControls(Player player, Inventory inventory, DiscQueue queue, Block block) {
        this.renderControls(player, inventory, queue);
        inventory.setItem(45, this.pairItem(player, block));
    }

    private ItemStack pairItem(Player player, Block block) {
        if (!this.plugin.cdiscConfig().isSpeakerGroupEnabled()) {
            return this.filler(player);
        }
        SpeakerGroup group = this.plugin.getSpeakerGroupManager().groupAt(block);
        ItemStack item = Icons.pick(player, GuiHeads.PAIR, Material.JUKEBOX);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        ArrayList<String> lore = new ArrayList<String>();
        if (group == null) {
            meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.pair.button.unpaired", new Object[0]));
            lore.add(this.plugin.getMessageManager().get(player, "gui.pair.button.unpaired_hint", new Object[0]));
        } else {
            meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.pair.button.paired", group.name()));
            lore.add(this.plugin.getMessageManager().get(player, group.isMain(block.getLocation()) ? "gui.pair.role_main" : "gui.pair.role_speaker", new Object[0]));
            lore.add(this.plugin.getMessageManager().get(player, "gui.pair.button.members", String.valueOf(group.size())));
            lore.add(this.plugin.getMessageManager().get(player, "gui.pair.button.paired_hint", new Object[0]));
        }
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack exitItem(Player player) {
        ItemStack item = Icons.head(player, GuiHeads.BACK, "ewogICJ0aW1lc3RhbXAiIDogMTc4MzYxMTE4MDE3MywKICAicHJvZmlsZUlkIiA6ICIyMDZlMWZkYjI5Yzk0NGYxOTQ5OTg4NzAwNTQxMGQ2NyIsCiAgInByb2ZpbGVOYW1lIiA6ICJoNHlsMzMiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMjkwZWIzYmFmYWFhNWNjNDAzNDNiYmM5MjFjMjBjM2VkMjc1NGNkODU2OWE3MjNhNDE5OTgxNTNhZGZkZDU1MCIKICAgIH0KICB9Cn0=");
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.queue.exit.name", new Object[0]));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack currentItem(Player player, DiscQueue queue) {
        ItemStack disc = queue.getCurrent();
        if (disc == null) {
            return this.placeholder(Icons.pick(player, GuiHeads.NONE, Material.RED_STAINED_GLASS_PANE), this.plugin.getMessageManager().get(player, "gui.queue.current.none", new Object[0]));
        }
        return this.discDisplay(player, disc, "gui.queue.current.name", queue.getCurrentIndex());
    }

    private ItemStack nextItem(Player player, DiscQueue queue) {
        int next;
        int cur = queue.getCurrentIndex();
        int n = next = cur >= 0 ? queue.nextFilledAfter(cur) : queue.firstFilled();
        if (next < 0) {
            return this.placeholder(Icons.pick(player, GuiHeads.NONE, Material.LIME_STAINED_GLASS_PANE), this.plugin.getMessageManager().get(player, "gui.queue.next.none", new Object[0]));
        }
        return this.discDisplay(player, queue.getSlot(next), "gui.queue.next.name", next);
    }

    private ItemStack policyItem(Player player, DiscQueue queue) {
        PlayedPolicy policy = queue.getPolicy();
        ItemStack item = Icons.pick(player, switch (policy) {
            default -> throw new IncompatibleClassChangeError();
            case PlayedPolicy.NOTHING -> GuiHeads.POLICY_KEEP;
            case PlayedPolicy.EJECT -> GuiHeads.POLICY_EJECT;
            case PlayedPolicy.MOVE_TO_END -> GuiHeads.POLICY_MOVE;
        }, Material.COMPARATOR);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "gui.queue.policy.name", new Object[0]));
        ArrayList<String> lore = new ArrayList<String>();
        lore.add(this.policyLine(player, "gui.queue.policy.nothing", policy == PlayedPolicy.NOTHING));
        lore.add(this.policyLine(player, "gui.queue.policy.eject", policy == PlayedPolicy.EJECT));
        lore.add(this.policyLine(player, "gui.queue.policy.move_to_end", policy == PlayedPolicy.MOVE_TO_END));
        lore.add(this.plugin.getMessageManager().get(player, "gui.queue.policy.hint", new Object[0]));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private String policyLine(Player player, String key, boolean active) {
        String prefix = active ? "\u00a7a\u25b6 \u00a7f" : "\u00a78\u2022 \u00a77";
        return prefix + this.plugin.getMessageManager().get(player, key, new Object[0]);
    }

    private ItemStack discDisplay(Player player, ItemStack disc, String nameKey, int index) {
        ItemStack item = disc.clone();
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        ArrayList<String> lore = meta.hasLore() ? new ArrayList<String>(meta.getLore()) : new ArrayList();
        lore.add(this.plugin.getMessageManager().get(player, "gui.queue.lore_position", String.valueOf(index + 1)));
        meta.setDisplayName(this.plugin.getMessageManager().get(player, nameKey, new Object[0]));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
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

    public static boolean isFillerSlot(int rawSlot) {
        return FILLER_SLOTS.contains(rawSlot);
    }

    public static boolean isControlSlot(int rawSlot) {
        return rawSlot == 9 || rawSlot == 18 || rawSlot == 27 || rawSlot == 36 || rawSlot == 45;
    }

    public static boolean isQueueSlot(int rawSlot) {
        if (rawSlot < 0 || rawSlot >= 54) {
            return false;
        }
        return !QueueGuiManager.isFillerSlot(rawSlot) && !QueueGuiManager.isControlSlot(rawSlot);
    }

    public static int queueIndexOf(int rawSlot) {
        for (int i = 0; i < QUEUE_SLOTS.length; ++i) {
            if (QUEUE_SLOTS[i] != rawSlot) continue;
            return i;
        }
        return -1;
    }
}

