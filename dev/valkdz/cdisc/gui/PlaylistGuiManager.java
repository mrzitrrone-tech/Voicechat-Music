/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.Material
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
import dev.valkdz.cdisc.audio.player.AudioLoadResultHandler;
import dev.valkdz.cdisc.audio.player.AudioPlaylist;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.LoadException;
import dev.valkdz.cdisc.disc.ItemUtils;
import dev.valkdz.cdisc.gui.PlaylistGuiHolder;
import dev.valkdz.cdisc.util.Chat;
import dev.valkdz.cdisc.util.Tasks;
import dev.valkdz.cdisc.util.TimeUtils;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;

public final class PlaylistGuiManager {
    public static final int SIZE = 54;
    public static final int SLOTS_PER_PAGE = 45;
    public static final int SLOT_EXIT = 45;
    public static final int SLOT_PREV = 48;
    public static final int SLOT_INFO = 49;
    public static final int SLOT_NEXT = 50;
    private final Main plugin;
    private final Map<UUID, PlaylistGuiHolder> openScreens = new ConcurrentHashMap<UUID, PlaylistGuiHolder>();

    public PlaylistGuiManager(Main plugin) {
        this.plugin = plugin;
    }

    public void stop() {
        for (UUID id : List.copyOf(this.openScreens.keySet())) {
            Player player = Bukkit.getPlayer((UUID)id);
            if (player == null || !player.isOnline()) continue;
            Tasks.onEntity((Plugin)this.plugin, (Entity)player, () -> ((Player)player).closeInventory());
        }
        this.openScreens.clear();
    }

    void forget(Player player) {
        this.openScreens.remove(player.getUniqueId());
    }

    public void openFor(final Player player, final String query) {
        String resolved = this.plugin.getAudioPlayerManager().getTrackLoader().resolvePlaylistQuery(query);
        if (resolved == null) {
            player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, "lavaplayer.track.invalid_query", new Object[0]));
            return;
        }
        player.sendMessage("\u00a7e" + this.plugin.getMessageManager().get(player, "playlist.loading", new Object[0]));
        this.plugin.getAudioPlayerManager().getTrackLoader().loadItem(resolved, new AudioLoadResultHandler(){
            final /* synthetic */ PlaylistGuiManager this$0;
            {
                this.this$0 = this$0;
            }

            @Override
            public void playlistLoaded(AudioPlaylist playlist) {
                ArrayList<AudioTrack> tracks = new ArrayList<AudioTrack>(playlist.getTracks());
                if (tracks.isEmpty()) {
                    this.this$0.reply(player, "\u00a7c", "playlist.empty", new String[0]);
                    return;
                }
                int found = tracks.size();
                String refusal = null;
                Iterator it = tracks.iterator();
                while (it.hasNext()) {
                    AudioTrack track = (AudioTrack)it.next();
                    String why = this.this$0.plugin.getPermissions().trackRejection(player, track.getInfo().isStream, track.getInfo().length);
                    if (why == null) continue;
                    if (refusal == null) {
                        refusal = why;
                    }
                    it.remove();
                }
                if (tracks.isEmpty()) {
                    this.this$0.reply(player, "\u00a7c", "perms.track_too_long".equals(refusal) ? "playlist.all_too_long" : refusal, TimeUtils.format((long)this.this$0.plugin.getPermissions().maxTrackSeconds() * 1000L));
                    return;
                }
                int omitted = found - tracks.size();
                if (omitted > 0) {
                    this.this$0.reply(player, "\u00a7e", "playlist.some_too_long", String.valueOf(omitted));
                }
                String name = playlist.getName() == null ? "?" : playlist.getName();
                Tasks.entity((Plugin)this.this$0.plugin, (Entity)player, () -> this.this$0.open(player, query, name, tracks));
            }

            @Override
            public void trackLoaded(AudioTrack track) {
                this.this$0.reply(player, "\u00a7c", "playlist.not_a_playlist", new String[0]);
            }

            @Override
            public void noMatches() {
                this.this$0.reply(player, "\u00a7c", "lavaplayer.track.notfound", new String[0]);
            }

            @Override
            public void loadFailed(LoadException e) {
                this.this$0.reply(player, "\u00a7c", "playlist.load_failed", new String[0]);
            }
        });
    }

    private void reply(Player player, String colour, String key, String ... args) {
        Tasks.entity((Plugin)this.plugin, (Entity)player, () -> player.sendMessage(colour + this.plugin.getMessageManager().get(player, key, args)));
    }

    private void open(Player player, String query, String name, List<AudioTrack> tracks) {
        PlaylistGuiHolder holder = new PlaylistGuiHolder(query, name, tracks);
        Inventory inventory = Bukkit.createInventory((InventoryHolder)holder, (int)54, (String)this.plugin.getMessageManager().get(player, "playlist.title", PlaylistGuiManager.trim(name)));
        holder.setInventory(inventory);
        this.render(player, holder, inventory);
        player.openInventory(inventory);
        this.openScreens.put(player.getUniqueId(), holder);
    }

    public void render(Player player, PlaylistGuiHolder holder, Inventory inventory) {
        ItemStack blocked = this.placeholder(Material.GRAY_STAINED_GLASS_PANE, " ");
        int slots = holder.slotsOnPage();
        for (int slot = 0; slot < 45; ++slot) {
            if (slot >= slots) {
                inventory.setItem(slot, blocked);
                continue;
            }
            inventory.setItem(slot, holder.placedAt(holder.trackIndexAt(slot)));
        }
        ItemStack filler = this.placeholder(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int slot = 45; slot < 54; ++slot) {
            inventory.setItem(slot, filler);
        }
        inventory.setItem(45, this.placeholder(Material.BARRIER, this.plugin.getMessageManager().get(player, "playlist.exit", new Object[0])));
        inventory.setItem(49, this.infoItem(player, holder));
        if (holder.hasPages()) {
            inventory.setItem(48, this.pageItem(player, "playlist.prev", holder.getPage() > 0));
            inventory.setItem(50, this.pageItem(player, "playlist.next", holder.getPage() < holder.lastPage()));
        }
    }

    public void harvest(PlaylistGuiHolder holder, Inventory inventory) {
        int slots = holder.slotsOnPage();
        for (int slot = 0; slot < slots; ++slot) {
            holder.place(holder.trackIndexAt(slot), inventory.getItem(slot));
        }
    }

    public void writeAndReturn(Player player, PlaylistGuiHolder holder) {
        this.forget(player);
        Map<Integer, ItemStack> placed = holder.allPlaced();
        if (placed.isEmpty()) {
            return;
        }
        List<AudioTrack> tracks = holder.getTracks();
        ArrayList<ItemStack> returning = new ArrayList<ItemStack>();
        int written = 0;
        int total = placed.size();
        for (Map.Entry<Integer, ItemStack> entry : placed.entrySet()) {
            int index = entry.getKey();
            ItemStack disc = entry.getValue();
            if (disc == null || index < 0 || index >= tracks.size()) continue;
            AudioTrack track = tracks.get(index);
            String author = track.getInfo().author == null ? "Unknown" : track.getInfo().author;
            String title = track.getInfo().title == null ? "No name" : track.getInfo().title;
            String uri = track.getInfo().uri == null ? holder.getQuery() : track.getInfo().uri;
            ItemUtils.saveTrackToDisc(player, disc, uri, null, Normalizer.normalize(title, Normalizer.Form.NFC), Normalizer.normalize(author, Normalizer.Form.NFC), null);
            Chat.actionBar(player, this.plugin.getMessageManager().get(player, "playlist.progress", String.valueOf(++written), String.valueOf(total)), 255, 200, 60);
            returning.add(disc);
        }
        placed.clear();
        this.giveBack(player, returning);
        int missing = tracks.size() - written;
        player.sendMessage("\u00a7a" + this.plugin.getMessageManager().get(player, "playlist.done", String.valueOf(written), String.valueOf(tracks.size())));
        if (missing > 0) {
            player.sendMessage("\u00a7e" + this.plugin.getMessageManager().get(player, "playlist.missing", String.valueOf(missing)));
        }
    }

    private void giveBack(Player player, List<ItemStack> discs) {
        if (discs.isEmpty()) {
            return;
        }
        if (!this.plugin.isEnabled()) {
            this.handOver(player, discs);
            return;
        }
        Tasks.entity((Plugin)this.plugin, (Entity)player, () -> this.handOver(player, discs));
    }

    private void handOver(Player player, List<ItemStack> discs) {
        int dropped = 0;
        for (ItemStack disc : discs) {
            for (ItemStack leftover : player.getInventory().addItem(new ItemStack[]{disc}).values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), leftover);
                ++dropped;
            }
        }
        if (dropped > 0) {
            player.sendMessage("\u00a7e" + this.plugin.getMessageManager().get(player, "playlist.dropped", String.valueOf(dropped)));
        }
    }

    private ItemStack infoItem(Player player, PlaylistGuiHolder holder) {
        ItemStack item = new ItemStack(Material.BOOK);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName("\u00a76" + PlaylistGuiManager.trim(holder.getPlaylistName()));
        ArrayList<String> lore = new ArrayList<String>();
        lore.add(this.plugin.getMessageManager().get(player, "playlist.info.tracks", String.valueOf(holder.getTracks().size())));
        if (holder.hasPages()) {
            lore.add(this.plugin.getMessageManager().get(player, "playlist.info.page", String.valueOf(holder.getPage() + 1), String.valueOf(holder.lastPage() + 1)));
        }
        lore.add(this.plugin.getMessageManager().get(player, "playlist.info.hint", new Object[0]));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack pageItem(Player player, String key, boolean enabled) {
        ItemStack item = new ItemStack(enabled ? Material.ARROW : Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.setDisplayName((enabled ? "\u00a7f" : "\u00a78") + this.plugin.getMessageManager().get(player, key, new Object[0]));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack placeholder(Material material, String name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            item.setItemMeta(meta);
        }
        return item;
    }

    private static String trim(String name) {
        return name.length() <= 24 ? name : name.substring(0, 21) + "...";
    }

    public static boolean isBlankDisc(ItemStack item) {
        return ItemUtils.isDisc(item) && !ItemUtils.isCdiscDisc(item);
    }
}

