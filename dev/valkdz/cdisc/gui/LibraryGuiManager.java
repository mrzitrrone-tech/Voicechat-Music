/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.Material
 *  org.bukkit.NamespacedKey
 *  org.bukkit.Registry
 *  org.bukkit.block.Block
 *  org.bukkit.command.CommandSender
 *  org.bukkit.enchantments.Enchantment
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.event.Event
 *  org.bukkit.inventory.Inventory
 *  org.bukkit.inventory.InventoryHolder
 *  org.bukkit.inventory.ItemFlag
 *  org.bukkit.inventory.ItemStack
 *  org.bukkit.inventory.meta.ItemMeta
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.gui;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.api.event.DiscCreateEvent;
import dev.valkdz.cdisc.disc.ItemUtils;
import dev.valkdz.cdisc.feature.broadcast.BroadcastTrack;
import dev.valkdz.cdisc.feature.library.TrackLibrary;
import dev.valkdz.cdisc.feature.local.LocalMusicLibrary;
import dev.valkdz.cdisc.gui.GuiHeads;
import dev.valkdz.cdisc.gui.Icons;
import dev.valkdz.cdisc.gui.LibraryGuiHolder;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import dev.valkdz.cdisc.jukebox.queue.DiscQueue;
import dev.valkdz.cdisc.permission.Action;
import dev.valkdz.cdisc.permission.PermissionsConfig;
import dev.valkdz.cdisc.util.Tasks;
import dev.valkdz.cdisc.util.TimeUtils;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;

public final class LibraryGuiManager {
    public static final int SIZE = 54;
    public static final int PER_PAGE = 45;
    public static final int SLOT_EXIT = 45;
    public static final int SLOT_PREV = 46;
    public static final int SLOT_WRITE = 49;
    public static final int SLOT_NEXT = 52;
    public static final int SLOT_INFO = 53;
    private static final List<Material> DISCS = LibraryGuiManager.discs();
    private final Main plugin;
    private final Map<UUID, LibraryGuiHolder> open = new ConcurrentHashMap<UUID, LibraryGuiHolder>();

    public LibraryGuiManager(Main plugin) {
        this.plugin = plugin;
    }

    public void open(Player player) {
        LibraryGuiHolder holder = new LibraryGuiHolder(player.getUniqueId());
        TrackLibrary library = this.plugin.getTrackLibrary();
        Inventory inventory = Bukkit.createInventory((InventoryHolder)holder, (int)54, (String)this.message(player, "gui.library.title", String.valueOf(library.tracks(player.getUniqueId()).size()), String.valueOf(library.capacity())));
        holder.setInventory(inventory);
        this.render(player, holder);
        player.openInventory(inventory);
        this.open.put(player.getUniqueId(), holder);
    }

    void closed(Player player, LibraryGuiHolder holder) {
        this.open.remove(player.getUniqueId(), holder);
    }

    public void stop() {
        for (UUID id : List.copyOf(this.open.keySet())) {
            Player player = Bukkit.getPlayer((UUID)id);
            if (player == null || !player.isOnline()) continue;
            Tasks.onEntity((Plugin)this.plugin, (Entity)player, () -> ((Player)player).closeInventory());
        }
        this.open.clear();
    }

    void render(Player player, LibraryGuiHolder holder) {
        Inventory inventory = holder.getInventory();
        List<TrackLibrary.Track> tracks = this.plugin.getTrackLibrary().tracks(holder.getOwner());
        int last = Math.max(0, (tracks.size() - 1) / 45);
        holder.setPage(Math.max(0, Math.min(holder.getPage(), last)));
        if (holder.getSelected() != null && tracks.stream().noneMatch(t -> t.query().equals(holder.getSelected()))) {
            holder.setSelected(null);
        }
        int from = holder.getPage() * 45;
        List<TrackLibrary.Track> page = tracks.subList(Math.min(from, tracks.size()), Math.min(from + 45, tracks.size()));
        holder.show(page);
        ItemStack empty = LibraryGuiManager.pane(player, Material.GRAY_STAINED_GLASS_PANE);
        for (int slot = 0; slot < 45; ++slot) {
            inventory.setItem(slot, slot < page.size() ? this.trackItem(player, page.get(slot), page.get(slot).query().equals(holder.getSelected())) : empty);
        }
        ItemStack filler = LibraryGuiManager.pane(player, Material.BLACK_STAINED_GLASS_PANE);
        for (int slot = 45; slot < 54; ++slot) {
            inventory.setItem(slot, filler);
        }
        inventory.setItem(45, LibraryGuiManager.named(Icons.head(player, GuiHeads.EXIT, "ewogICJ0aW1lc3RhbXAiIDogMTc4MzYxMTE4MDE3MywKICAicHJvZmlsZUlkIiA6ICIyMDZlMWZkYjI5Yzk0NGYxOTQ5OTg4NzAwNTQxMGQ2NyIsCiAgInByb2ZpbGVOYW1lIiA6ICJoNHlsMzMiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMjkwZWIzYmFmYWFhNWNjNDAzNDNiYmM5MjFjMjBjM2VkMjc1NGNkODU2OWE3MjNhNDE5OTgxNTNhZGZkZDU1MCIKICAgIH0KICB9Cn0="), this.message(player, "gui.exit.name", new Object[0]), List.of()));
        if (holder.getPage() > 0) {
            inventory.setItem(46, LibraryGuiManager.named(Icons.pick(player, GuiHeads.PAGE_PREV, Material.ARROW), this.message(player, "gui.library.prev", new Object[0]), List.of()));
        }
        if (holder.getPage() < last) {
            inventory.setItem(52, LibraryGuiManager.named(Icons.pick(player, GuiHeads.PAGE_NEXT, Material.ARROW), this.message(player, "gui.library.next", new Object[0]), List.of()));
        }
        inventory.setItem(49, this.writeItem(player, holder, tracks));
        inventory.setItem(53, this.infoItem(player, holder, tracks.size(), last));
    }

    void turn(Player player, LibraryGuiHolder holder, int by) {
        holder.setPage(holder.getPage() + by);
        this.render(player, holder);
    }

    void select(Player player, LibraryGuiHolder holder, TrackLibrary.Track track) {
        holder.setSelected(track.query().equals(holder.getSelected()) ? null : track.query());
        this.render(player, holder);
    }

    void remove(Player player, LibraryGuiHolder holder, TrackLibrary.Track track) {
        if (this.plugin.getTrackLibrary().remove(holder.getOwner(), track.query())) {
            player.sendMessage("\u00a7a" + this.message(player, "library.removed", track.name()));
        }
        this.render(player, holder);
    }

    boolean writeSelected(Player player, LibraryGuiHolder holder, ItemStack disc) {
        TrackLibrary.Track chosen = this.plugin.getTrackLibrary().find(holder.getOwner(), holder.getSelected());
        if (chosen == null) {
            player.sendMessage("\u00a7e" + this.message(player, "library.pick_first", new Object[0]));
            return false;
        }
        return this.write(player, chosen, disc);
    }

    public boolean write(Player player, TrackLibrary.Track track, ItemStack disc) {
        String rejection;
        PermissionsConfig perms = this.plugin.getPermissions();
        if (!perms.require((CommandSender)player, Action.DISC_CREATE)) {
            return false;
        }
        long wait = perms.cooldownRemaining(player);
        if (wait > 0L) {
            player.sendMessage("\u00a7c" + this.message(player, "perms.cooldown", String.valueOf(wait)));
            return false;
        }
        if (!perms.isHostAllowed(player, track.query())) {
            String host = PermissionsConfig.hostOf(track.query());
            player.sendMessage("\u00a7c" + this.message(player, "perms.host_blocked", host == null ? "?" : host));
            return false;
        }
        boolean local = LocalMusicLibrary.isLocalQuery(track.query());
        if (local && !this.plugin.getLocalMusic().mayUse((CommandSender)player, LocalMusicLibrary.stripPrefix(track.query()))) {
            player.sendMessage("\u00a7c" + this.message(player, "local.no_permission", new Object[0]));
            return false;
        }
        String string = rejection = local ? null : perms.trackRejection(player, track.live(), track.lengthMs());
        if (rejection != null) {
            player.sendMessage("\u00a7c" + this.message(player, rejection, TimeUtils.format((long)perms.maxTrackSeconds() * 1000L)));
            return false;
        }
        String author = track.author() == null ? "" : track.author();
        DiscCreateEvent event = new DiscCreateEvent(player, disc, track.fallback() != null ? track.fallback() : track.query(), track.title(), author, track.lengthMs());
        Bukkit.getPluginManager().callEvent((Event)event);
        if (event.isCancelled()) {
            return false;
        }
        ItemUtils.saveTrackToDisc(player, disc, track.query(), track.fallback(), track.title(), author, track.fetch(), track.hint());
        perms.markCreated(player);
        player.sendMessage("\u00a7a" + this.message(player, "library.written", track.name()));
        return true;
    }

    public void announce(Player player, TrackLibrary.Added added, TrackLibrary.Track track) {
        switch (added) {
            case ADDED: {
                player.sendMessage("\u00a7a" + this.message(player, "library.added", track.name()));
                break;
            }
            case ALREADY: {
                player.sendMessage("\u00a7e" + this.message(player, "library.already", track.name()));
                break;
            }
            case FULL: {
                player.sendMessage("\u00a7c" + this.message(player, "library.full", String.valueOf(this.plugin.getTrackLibrary().capacity())));
            }
        }
        this.refreshOpen(player.getUniqueId());
    }

    public void refreshOpen(UUID owner) {
        LibraryGuiHolder holder = this.open.get(owner);
        Player player = Bukkit.getPlayer((UUID)owner);
        if (holder != null && player != null) {
            Tasks.onEntity((Plugin)this.plugin, (Entity)player, () -> this.render(player, holder));
        }
    }

    public TrackLibrary.Track playing(Block block) {
        boolean live;
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        DiscQueue queue = apm.getQueue(block);
        ItemStack current = queue == null ? null : queue.getCurrent();
        ItemUtils.DiscData data = ItemUtils.readDiscData(current);
        if (data == null || ItemUtils.isLocked(current) || BroadcastTrack.isAddress(data.query())) {
            return null;
        }
        PlaybackManager.PlaybackInfo info = apm.getPlaybackInfo(block);
        boolean bl = info != null ? info.live() : (live = data.hint() != null && data.hint().live());
        long length = live ? 0L : (info != null ? info.duration() : (data.hint() != null ? data.hint().lengthMs() : 0L));
        return new TrackLibrary.Track(data.query(), data.fallback(), data.title() == null ? "No name" : data.title(), data.author(), data.fetch(), Math.max(0L, length), live, System.currentTimeMillis(), current.getType().name());
    }

    public ItemStack starItem(Player player, Block block) {
        TrackLibrary.Track track;
        TrackLibrary library = this.plugin.getTrackLibrary();
        TrackLibrary.Track track2 = track = library == null || !library.isEnabled() ? null : this.playing(block);
        if (track == null) {
            return null;
        }
        boolean liked = library.contains(player.getUniqueId(), track.query());
        ItemStack item = liked ? Icons.pick(player, GuiHeads.STAR_ON, Material.NETHER_STAR) : Icons.pick(player, GuiHeads.STAR_OFF, Material.FIREWORK_STAR);
        return LibraryGuiManager.named(item, this.message(player, liked ? "gui.star.liked" : "gui.star.unliked", new Object[0]), List.of(this.message(player, liked ? "gui.star.liked_lore" : "gui.star.unliked_lore", new Object[0])));
    }

    public void toggleStar(Player player, Block block) {
        TrackLibrary.Track track;
        if (!this.plugin.getPermissions().allows((CommandSender)player, Action.DISC_LIBRARY)) {
            return;
        }
        TrackLibrary library = this.plugin.getTrackLibrary();
        TrackLibrary.Track track2 = track = library == null || !library.isEnabled() ? null : this.playing(block);
        if (track == null) {
            return;
        }
        if (library.remove(player.getUniqueId(), track.query())) {
            player.sendMessage("\u00a7e" + this.message(player, "library.removed", track.name()));
            this.refreshOpen(player.getUniqueId());
            return;
        }
        this.announce(player, library.add(player.getUniqueId(), track), track);
    }

    public static TrackLibrary.Track named(List<TrackLibrary.Track> tracks, String name) {
        String wanted = name.trim().toLowerCase(Locale.ROOT);
        TrackLibrary.Track prefix = null;
        int prefixes = 0;
        for (TrackLibrary.Track track : tracks) {
            String own = track.name().toLowerCase(Locale.ROOT);
            if (own.equals(wanted)) {
                return track;
            }
            if (!own.startsWith(wanted)) continue;
            prefix = track;
            ++prefixes;
        }
        return prefixes == 1 ? prefix : null;
    }

    private ItemStack trackItem(Player player, TrackLibrary.Track track, boolean selected) {
        ItemStack item = new ItemStack(LibraryGuiManager.discOf(track));
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName((selected ? "\u00a7a\u25b6 " : "\u00a7f") + LibraryGuiManager.trim(Normalizer.normalize(track.title(), Normalizer.Form.NFC), 40));
        ArrayList<Object> lore = new ArrayList<Object>();
        if (track.author() != null && !track.author().isBlank()) {
            lore.add("\u00a77" + LibraryGuiManager.trim(Normalizer.normalize(track.author(), Normalizer.Form.NFC), 40));
        }
        if (track.live()) {
            lore.add("\u00a78" + this.message(player, "command.player.info_live", new Object[0]));
        } else if (track.lengthMs() > 0L) {
            lore.add("\u00a78" + TimeUtils.format(track.lengthMs()));
        }
        lore.add("");
        lore.add(this.message(player, selected ? "gui.library.selected" : "gui.library.select", new Object[0]));
        lore.add(this.message(player, "gui.library.remove", new Object[0]));
        meta.setLore(lore);
        if (selected) {
            LibraryGuiManager.glint(meta);
        }
        ItemUtils.hideSongLine(meta, item);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack writeItem(Player player, LibraryGuiHolder holder, List<TrackLibrary.Track> tracks) {
        TrackLibrary.Track chosen = tracks.stream().filter(t -> Objects.equals(t.query(), holder.getSelected())).findFirst().orElse(null);
        ArrayList<String> lore = new ArrayList<String>();
        lore.add(chosen == null ? this.message(player, "gui.library.write_none", new Object[0]) : this.message(player, "gui.library.write_chosen", LibraryGuiManager.trim(chosen.name(), 40)));
        lore.add(this.message(player, "gui.library.write_hint", new Object[0]));
        return LibraryGuiManager.named(Icons.pick(player, GuiHeads.LIBRARY_WRITE, Material.JUKEBOX), this.message(player, "gui.library.write_name", new Object[0]), lore);
    }

    private ItemStack infoItem(Player player, LibraryGuiHolder holder, int count, int lastPage) {
        ArrayList<String> lore = new ArrayList<String>();
        lore.add(this.message(player, "gui.library.count", String.valueOf(count), String.valueOf(this.plugin.getTrackLibrary().capacity())));
        if (lastPage > 0) {
            lore.add(this.message(player, "gui.library.page", String.valueOf(holder.getPage() + 1), String.valueOf(lastPage + 1)));
        }
        lore.add(this.message(player, count == 0 ? "gui.library.empty" : "gui.library.hint", new Object[0]));
        return LibraryGuiManager.named(Icons.head(player, GuiHeads.INFO, "ewogICJ0aW1lc3RhbXAiIDogMTc4MzYxMTE1NDk1NSwKICAicHJvZmlsZUlkIiA6ICI2N2M1NzUxMzY1Mzg0MWJjYTQ1MTkwY2IyZGFiMWEwOSIsCiAgInByb2ZpbGVOYW1lIiA6ICJuaXRlc3RhbGtlcjg3IiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzc4N2M5YjYxNmY2YTBhMDVhNjQwZTQ5ZGEzNjQ0OThkNmYwMGY2ZjE2NTcyYWM1OTA5N2M5NDBiYzBiOWJjM2QiCiAgICB9CiAgfQp9"), this.message(player, "gui.library.name", new Object[0]), lore);
    }

    private static ItemStack named(ItemStack item, String name, List<String> lore) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName(name);
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack pane(Player player, Material material) {
        return LibraryGuiManager.named(new ItemStack(Icons.pane(player, material)), " ", List.of());
    }

    private static void glint(ItemMeta meta) {
        Enchantment shine = (Enchantment)Registry.ENCHANTMENT.get(NamespacedKey.minecraft((String)"unbreaking"));
        if (shine == null) {
            return;
        }
        meta.addEnchant(shine, 1, true);
        meta.addItemFlags(new ItemFlag[]{ItemFlag.HIDE_ENCHANTS});
    }

    static Material discOf(TrackLibrary.Track track) {
        Material own = track.disc() == null ? null : Material.matchMaterial((String)track.disc());
        return own != null && DISCS.contains(own) ? own : DISCS.get(Math.floorMod(track.query().hashCode(), DISCS.size()));
    }

    private static List<Material> discs() {
        ArrayList<Material> discs = new ArrayList<Material>();
        for (Material material : Material.values()) {
            if (!material.name().startsWith("MUSIC_DISC_") || material.name().startsWith("LEGACY_")) continue;
            discs.add(material);
        }
        return discs.isEmpty() ? List.of(Material.JUKEBOX) : List.copyOf(discs);
    }

    private static String trim(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1) + "\u2026";
    }

    private String message(Player player, String key, Object ... args) {
        return this.plugin.getMessageManager().get(player, key, args);
    }
}

