/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.Location
 *  org.bukkit.Material
 *  org.bukkit.NamespacedKey
 *  org.bukkit.Particle
 *  org.bukkit.block.Block
 *  org.bukkit.command.CommandSender
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.event.inventory.InventoryType
 *  org.bukkit.inventory.InventoryView
 *  org.bukkit.inventory.ItemStack
 *  org.bukkit.inventory.meta.ItemMeta
 *  org.bukkit.persistence.PersistentDataType
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.feature.portable;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.speaker.SpeakerSettings;
import dev.valkdz.cdisc.jukebox.DiscStorage;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import dev.valkdz.cdisc.jukebox.queue.DiscQueue;
import dev.valkdz.cdisc.permission.Action;
import dev.valkdz.cdisc.util.BlockNbt;
import dev.valkdz.cdisc.util.Tasks;
import dev.valkdz.cdisc.voice.anchor.SoundAnchor;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

public final class PortableJukeboxManager {
    public static final NamespacedKey CARRY_ID_KEY = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_portable_id");
    public static final NamespacedKey BLOCK_NBT_KEY = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_portable_block_nbt");
    private final Main plugin;
    private final Map<UUID, List<Carry>> carries = new ConcurrentHashMap<UUID, List<Carry>>();
    private final Map<UUID, Integer> handleSlots = new ConcurrentHashMap<UUID, Integer>();
    private Tasks.Handle particleTask;
    private Tasks.Handle followTask;
    private static final int MAX_SNAPSHOT_CHARS = 20000;

    public PortableJukeboxManager(Main plugin) {
        this.plugin = plugin;
    }

    public void start() {
        long period = Math.max(20L, (long)this.plugin.cdiscConfig().getPortableParticleTicks());
        this.particleTask = Tasks.globalTimer((Plugin)this.plugin, this::emitParticles, period, period);
        this.followTask = Tasks.globalTimer((Plugin)this.plugin, this::followCarriers, 1L, 1L);
    }

    public void stop() {
        if (this.particleTask != null) {
            this.particleTask.cancel();
            this.particleTask = null;
        }
        if (this.followTask != null) {
            this.followTask.cancel();
            this.followTask = null;
        }
        Iterator<Carry> iterator = this.allCarries().iterator();
        while (iterator.hasNext()) {
            Carry carry;
            Player carrier = Bukkit.getPlayer((UUID)(carry = iterator.next()).carrier());
            this.endCarry(carry, carrier == null ? null : this.locateHandle(carrier, carry));
        }
    }

    public boolean isEnabled() {
        return this.plugin.cdiscConfig().isPortableEnabled();
    }

    public Carry carryOf(Player player) {
        List<Carry> held = this.carries.get(player.getUniqueId());
        return held == null || held.isEmpty() ? null : held.get(held.size() - 1);
    }

    public List<Carry> carriesOf(Player player) {
        List<Carry> held = this.carries.get(player.getUniqueId());
        return held == null ? List.of() : List.copyOf(held);
    }

    private List<Carry> allCarries() {
        ArrayList<Carry> out = new ArrayList<Carry>();
        for (List<Carry> held : this.carries.values()) {
            out.addAll(held);
        }
        return out;
    }

    public Carry carryById(String id) {
        if (id == null) {
            return null;
        }
        for (Carry carry : this.allCarries()) {
            if (!carry.id().toString().equals(id)) continue;
            return carry;
        }
        return null;
    }

    public Carry carryOfBlock(Block origin) {
        for (List<Carry> held : this.carries.values()) {
            for (Carry carry : held) {
                if (!carry.origin().equals((Object)origin)) continue;
                return carry;
            }
        }
        return null;
    }

    public boolean isCarried(Block origin) {
        return origin != null && this.carryOfBlock(origin) != null;
    }

    public boolean hasRoom(Player player) {
        return player.getInventory().firstEmpty() >= 0;
    }

    public boolean pickUp(Player player, Block block) {
        if (!this.isEnabled() || !this.hasRoom(player)) {
            return false;
        }
        if (!this.plugin.getPermissions().allows((CommandSender)player, Action.PLAYER_PORTABLE)) {
            return false;
        }
        if (this.carriesOf(player).size() >= this.plugin.cdiscConfig().getPortableMaxPerPlayer()) {
            return false;
        }
        if (this.plugin.getSpeakerGroupManager().groupAt(block) != null) {
            return false;
        }
        if (!this.plugin.getRegionGuard().require(player, block)) {
            return false;
        }
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        SoundAnchor anchor = apm.getAnchor(block);
        if (anchor == null || !anchor.isAlive()) {
            return false;
        }
        this.plugin.getQueueGuiManager().forceCloseFor(block);
        this.plugin.getPlayerGuiManager().forceCloseFor(block);
        String blockNbt = this.captureNbt(block);
        UUID id = UUID.randomUUID();
        ItemStack item = this.buildItem(player, id, blockNbt);
        this.plugin.getJukeboxListener().clearPhysicalRecord(block);
        block.setType(Material.AIR, false);
        player.getInventory().addItem(new ItemStack[]{item});
        anchor.setTeleportSmoothing(2);
        anchor.followAt(this.audioPointFor(player));
        this.plugin.getAudioPlayerManager().setPrivateListener(block, player.getUniqueId());
        this.carries.computeIfAbsent(player.getUniqueId(), k -> new CopyOnWriteArrayList()).add(new Carry(id, player.getUniqueId(), block, anchor, blockNbt));
        return true;
    }

    private void followIntoWorld(Carry carry, Player carrier) {
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        apm.rebindAnchor(carry.origin(), this.audioPointFor(carrier));
        apm.setPrivateListener(carry.origin(), carrier.getUniqueId());
        SoundAnchor anchor = carry.anchor();
        if (anchor != null) {
            anchor.setTeleportSmoothing(2);
        }
    }

    private Location audioPointFor(Player carrier) {
        return carrier.getLocation();
    }

    private void followCarriers() {
        if (this.carries.isEmpty()) {
            return;
        }
        for (Carry carry : this.allCarries()) {
            Player carrier = Bukkit.getPlayer((UUID)carry.carrier());
            if (carrier == null || !carrier.isOnline()) continue;
            Tasks.onEntity((Plugin)this.plugin, (Entity)carrier, () -> this.followCarrier(carry, carrier));
        }
    }

    private void followCarrier(Carry carry, Player carrier) {
        this.endIfHandleGone(carrier, carry);
        List<Carry> held = this.carries.get(carry.carrier());
        if (held == null || !held.contains(carry)) {
            return;
        }
        SoundAnchor anchor = carry.anchor();
        if (anchor == null || !anchor.isAlive()) {
            return;
        }
        if (!anchor.inWorld(carrier.getWorld())) {
            this.followIntoWorld(carry, carrier);
            return;
        }
        anchor.followAt(this.audioPointFor(carrier));
    }

    public void placeBack(Carry carry, Block target) {
        ItemStack current;
        List<Carry> held = this.carries.get(carry.carrier());
        if (held != null) {
            held.remove(carry);
            if (held.isEmpty()) {
                this.carries.remove(carry.carrier());
            }
        }
        this.handleSlots.remove(carry.id());
        Location at = target.getLocation().add(0.5, 0.5, 0.5);
        this.plugin.getAudioPlayerManager().rebindAnchor(carry.origin(), at);
        SoundAnchor anchor = carry.anchor();
        if (anchor != null && anchor.isAlive()) {
            anchor.setTeleportSmoothing(0);
            anchor.parkAt(at);
        }
        this.plugin.getJukeboxListener().markCustomDisc(target);
        this.restoreNbt(target, carry.blockNbt());
        if (!target.equals((Object)carry.origin())) {
            SpeakerSettings.store(target, SpeakerSettings.of(carry.origin()));
        } else {
            SpeakerSettings.flush(target);
        }
        if (!target.equals((Object)carry.origin())) {
            this.plugin.getAudioPlayerManager().relocateSession(carry.origin(), target);
        }
        this.plugin.getAudioPlayerManager().setPrivateListener(target, null);
        DiscQueue queue = this.plugin.getAudioPlayerManager().getQueue(target);
        ItemStack itemStack = current = queue == null ? null : queue.getCurrent();
        if (current != null && this.plugin.getAudioPlayerManager().hasActiveSession(target)) {
            this.plugin.getJukeboxListener().swapDiscVisual(target, current);
            this.plugin.getJukeboxListener().markCustomDisc(target);
        }
    }

    public void endCarry(Carry carry, ItemStack handle) {
        this.settle(carry, handle, true);
    }

    public void onSessionEnded(Block origin) {
        for (Carry carry : this.allCarries()) {
            if (!carry.origin().equals((Object)origin)) continue;
            Player carrier = Bukkit.getPlayer((UUID)carry.carrier());
            this.settle(carry, carrier == null ? null : this.locateHandle(carrier, carry), false);
        }
    }

    private void settle(Carry carry, ItemStack handle, boolean stopPlayback) {
        List<Carry> held = this.carries.get(carry.carrier());
        if (held == null || !held.remove(carry)) {
            return;
        }
        if (held.isEmpty()) {
            this.carries.remove(carry.carrier());
        }
        this.handleSlots.remove(carry.id());
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        Block origin = carry.origin();
        List<ItemStack> discs = apm.drainQueue(origin);
        if (stopPlayback) {
            apm.stopPlaying(origin, apm.getGeneration(origin));
        }
        Player carrier = Bukkit.getPlayer((UUID)carry.carrier());
        if (handle != null) {
            this.materialize(handle, discs, carrier);
            return;
        }
        this.dropRecovered(carrier, origin, discs);
    }

    private void dropRecovered(Player carrier, Block origin, List<ItemStack> discs) {
        if (discs.isEmpty()) {
            return;
        }
        if (carrier != null && carrier.isOnline()) {
            for (ItemStack disc : discs) {
                carrier.getWorld().dropItemNaturally(carrier.getLocation(), disc);
            }
            return;
        }
        if (origin.getWorld().isChunkLoaded(origin.getX() >> 4, origin.getZ() >> 4)) {
            for (ItemStack disc : discs) {
                origin.getWorld().dropItemNaturally(origin.getLocation().add(0.5, 0.5, 0.5), disc);
            }
        } else {
            this.plugin.getLogger().warning("[CDisc] Couldn't return " + discs.size() + " disc(s) of a carried jukebox to an offline carrier; its chunk isn't loaded.");
        }
    }

    private void materialize(ItemStack handle, List<ItemStack> discs, Player viewer) {
        PortableJukeboxManager.clearHandle(handle);
        if (discs.isEmpty()) {
            return;
        }
        DiscStorage.store(handle, discs);
        ItemMeta meta = handle.getItemMeta();
        if (meta != null) {
            meta.setLore(List.of(this.plugin.getMessageManager().get(viewer, "jukebox.stored_discs", discs.size())));
            handle.setItemMeta(meta);
        }
    }

    public ItemStack findHandle(Player player, Carry carry) {
        ItemStack there;
        if (player == null) {
            return null;
        }
        String wanted = carry.id().toString();
        Integer lastSeen = this.handleSlots.get(carry.id());
        if (lastSeen != null && wanted.equals(PortableJukeboxManager.handleIdOf(there = player.getInventory().getItem(lastSeen.intValue())))) {
            return there;
        }
        ItemStack[] contents = player.getInventory().getContents();
        for (int slot = 0; slot < contents.length; ++slot) {
            if (!wanted.equals(PortableJukeboxManager.handleIdOf(contents[slot]))) continue;
            this.handleSlots.put(carry.id(), slot);
            return contents[slot];
        }
        this.handleSlots.remove(carry.id());
        return null;
    }

    private ItemStack findHandleIn(ItemStack[] contents, Carry carry) {
        if (contents == null) {
            return null;
        }
        String wanted = carry.id().toString();
        for (ItemStack item : contents) {
            if (!wanted.equals(PortableJukeboxManager.handleIdOf(item))) continue;
            return item;
        }
        return null;
    }

    public ItemStack locateHandle(Player player, Carry carry) {
        ItemStack handle = this.findHandle(player, carry);
        if (handle != null || player == null) {
            return handle;
        }
        ItemStack cursor = player.getItemOnCursor();
        if (carry.id().toString().equals(PortableJukeboxManager.handleIdOf(cursor))) {
            return cursor;
        }
        return this.findHandleIn(player.getOpenInventory().getTopInventory().getContents(), carry);
    }

    private void endIfHandleGone(Player carrier, Carry carry) {
        if (this.findHandle(carrier, carry) != null) {
            return;
        }
        if (carry.id().toString().equals(PortableJukeboxManager.handleIdOf(carrier.getItemOnCursor()))) {
            return;
        }
        InventoryView view = carrier.getOpenInventory();
        ItemStack stashed = this.findHandleIn(view.getTopInventory().getContents(), carry);
        if (stashed != null) {
            if (view.getType() == InventoryType.CRAFTING) {
                return;
            }
            this.settle(carry, stashed, true);
            return;
        }
        this.settle(carry, null, true);
    }

    public static void clearHandle(ItemStack item) {
        if (item == null) {
            return;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        meta.getPersistentDataContainer().remove(CARRY_ID_KEY);
        meta.getPersistentDataContainer().remove(BLOCK_NBT_KEY);
        meta.setLore(null);
        item.setItemMeta(meta);
    }

    public static String handleIdOf(ItemStack item) {
        if (item == null || item.getType() != Material.JUKEBOX) {
            return null;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return null;
        }
        return (String)meta.getPersistentDataContainer().get(CARRY_ID_KEY, PersistentDataType.STRING);
    }

    public static String blockNbtOf(ItemStack item) {
        if (item == null) {
            return null;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return null;
        }
        return (String)meta.getPersistentDataContainer().get(BLOCK_NBT_KEY, PersistentDataType.STRING);
    }

    private ItemStack buildItem(Player player, UUID id, String blockNbt) {
        ItemStack item = new ItemStack(Material.JUKEBOX);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.getPersistentDataContainer().set(CARRY_ID_KEY, PersistentDataType.STRING, (Object)id.toString());
        if (blockNbt != null) {
            meta.getPersistentDataContainer().set(BLOCK_NBT_KEY, PersistentDataType.STRING, (Object)blockNbt);
        }
        meta.setDisplayName(this.plugin.getMessageManager().get(player, "portable.item.name", new Object[0]));
        meta.setLore(List.of(this.plugin.getMessageManager().get(player, "portable.item.lore", new Object[0])));
        item.setItemMeta(meta);
        return item;
    }

    private void emitParticles() {
        if (this.carries.isEmpty()) {
            return;
        }
        for (Carry carry : this.allCarries()) {
            Player carrier = Bukkit.getPlayer((UUID)carry.carrier());
            if (carrier == null || !carrier.isOnline()) continue;
            Tasks.onEntity((Plugin)this.plugin, (Entity)carrier, () -> carrier.getWorld().spawnParticle(Particle.NOTE, carrier.getLocation().add(0.0, 2.2, 0.0), 1, 0.2, 0.1, 0.2, 1.0));
        }
    }

    private String captureNbt(Block block) {
        try {
            String snapshot = BlockNbt.read(block);
            if (snapshot != null && snapshot.length() > 20000) {
                this.plugin.getLogger().warning("Jukebox NBT snapshot was " + snapshot.length() + " chars, over the 20000 limit \u2014 carrying it without one. Keys: " + PortableJukeboxManager.topLevelKeys(snapshot));
                return null;
            }
            return snapshot;
        }
        catch (Exception e) {
            this.plugin.getLogger().warning("[CDisc] Could not snapshot jukebox NBT before pickup: " + e.getMessage());
            return null;
        }
    }

    private static String topLevelKeys(String snapshot) {
        try {
            return String.join((CharSequence)", ", BlockNbt.keys(snapshot));
        }
        catch (Exception e) {
            return "?";
        }
    }

    private void restoreNbt(Block block, String snapshot) {
        if (snapshot == null || snapshot.isBlank()) {
            return;
        }
        try {
            BlockNbt.merge(block, snapshot);
        }
        catch (Exception e) {
            this.plugin.getLogger().warning("[CDisc] Could not restore jukebox NBT on placement: " + e.getMessage() + " \u2014 the jukebox works, but block data set by other plugins may be lost.");
        }
    }

    public record Carry(UUID id, UUID carrier, Block origin, SoundAnchor anchor, String blockNbt) {
    }
}

