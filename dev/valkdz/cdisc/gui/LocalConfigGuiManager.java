/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.md_5.bungee.api.chat.BaseComponent
 *  org.bukkit.Bukkit
 *  org.bukkit.Material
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
import dev.valkdz.cdisc.feature.local.LocalMusicLibrary;
import dev.valkdz.cdisc.feature.local.LocalTrackSettings;
import dev.valkdz.cdisc.gui.LocalConfigGuiHolder;
import dev.valkdz.cdisc.permission.Action;
import dev.valkdz.cdisc.util.Chat;
import dev.valkdz.cdisc.util.Tasks;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.md_5.bungee.api.chat.BaseComponent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;

public final class LocalConfigGuiManager {
    public static final int MAIN_SIZE = 45;
    public static final int SLOT_FILE = 4;
    public static final int SLOT_NAME = 10;
    public static final int SLOT_NAME_RESET = 19;
    public static final int SLOT_VOLUME = 12;
    public static final int SLOT_VOLUME_RESET = 21;
    public static final int SLOT_PERMISSION = 14;
    public static final int SLOT_PERMISSION_RESET = 23;
    public static final int SLOT_LYRICS = 16;
    public static final int SLOT_LYRICS_TOGGLE = 25;
    public static final int SLOT_META_TITLE = 29;
    public static final int SLOT_META_AUTHOR = 38;
    public static final int SLOT_META_TEXT = 33;
    public static final int SLOT_ONE_LINE = 42;
    public static final int LYRICS_SIZE = 54;
    public static final int GRID_ROWS = 4;
    private static final int[] GRID_COLUMNS = new int[]{1, 3, 5, 7};
    public static final int PER_PAGE = 4 * GRID_COLUMNS.length;
    public static final int SEPARATOR_ROW_START = 36;
    public static final int SLOT_PREVIOUS = 45;
    public static final int SLOT_CLEAR = 48;
    public static final int SLOT_DONE = 49;
    public static final int SLOT_SYNC = 50;
    public static final int SLOT_NEXT = 53;
    public static final int VOLUME_STEP = 10;
    public static final int MAX_NAME_LENGTH = 64;
    public static final int MAX_META_LENGTH = 128;
    private static final int LORE_WIDTH = 40;
    private static final int TITLE_FILE_LENGTH = 24;
    private final Map<UUID, Pending> pending = new ConcurrentHashMap<UUID, Pending>();
    private final Main plugin;

    public LocalConfigGuiManager(Main plugin) {
        this.plugin = plugin;
    }

    public LocalMusicLibrary library() {
        return this.plugin.getLocalMusic();
    }

    public boolean mayEdit(Player player) {
        return this.plugin.getPermissions().allows((CommandSender)player, Action.ADMIN_LOCAL_FILES);
    }

    public boolean exists(String file) {
        LocalMusicLibrary library = this.library();
        return library != null && library.isEnabled() && library.index().contains(file);
    }

    public LocalTrackSettings settings(String file) {
        LocalTrackSettings own = this.library().settingsOf(file);
        return own == null ? LocalTrackSettings.EMPTY : own;
    }

    public boolean save(Player player, String file, LocalTrackSettings updated) {
        try {
            this.library().saveSettings(file, updated, failure -> Tasks.entity((Plugin)this.plugin, (Entity)player, () -> this.saveFailed(player, file, (Exception)failure)));
            return true;
        }
        catch (IOException | RuntimeException e) {
            this.saveFailed(player, file, e);
            return false;
        }
    }

    private void saveFailed(Player player, String file, Exception e) {
        if (!player.isOnline()) {
            return;
        }
        player.sendMessage(this.msg(player, "local_config.save_failed", file + ".jsonc", String.valueOf(e.getMessage())));
    }

    public int pageCount(LocalTrackSettings settings) {
        return settings.lines().size() / PER_PAGE + 1;
    }

    public int pageOf(int index) {
        return Math.max(0, index) / PER_PAGE;
    }

    public static int gridIndex(int slot) {
        int row = slot / 9;
        int column = slot % 9;
        if (row >= 4) {
            return -1;
        }
        for (int c = 0; c < GRID_COLUMNS.length; ++c) {
            if (GRID_COLUMNS[c] != column) continue;
            return c * 4 + row;
        }
        return -1;
    }

    private static int gridSlot(int index) {
        return index % 4 * 9 + GRID_COLUMNS[index / 4];
    }

    public void open(Player player, String file) {
        if (!this.mayEdit(player)) {
            return;
        }
        LocalTrackSettings settings = this.settings(file);
        LocalConfigGuiHolder holder = new LocalConfigGuiHolder(LocalConfigGuiHolder.Mode.MAIN, file, 0, false);
        Inventory inventory = Bukkit.createInventory((InventoryHolder)holder, (int)45, (String)this.msg(player, "local_config.title", LocalConfigGuiManager.shortName(file)));
        holder.setInventory(inventory);
        ItemStack filler = LocalConfigGuiManager.item(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < 45; ++i) {
            inventory.setItem(i, filler);
        }
        inventory.setItem(4, LocalConfigGuiManager.item(Material.MUSIC_DISC_CAT, "\u00a7f" + file, List.of(this.msg(player, "local_config.file_lore", file + ".jsonc"))));
        inventory.setItem(10, LocalConfigGuiManager.item(Material.NAME_TAG, settings.name() == null ? this.msg(player, "local_config.name_none", new Object[0]) : this.msg(player, "local_config.name", settings.name()), List.of(this.msg(player, "local_config.name_hint", new Object[0]))));
        inventory.setItem(19, this.resetItem(player, "local_config.reset_name"));
        inventory.setItem(12, this.volumeItem(player, settings));
        inventory.setItem(21, this.resetItem(player, "local_config.reset_volume"));
        inventory.setItem(14, LocalConfigGuiManager.item(Material.TRIPWIRE_HOOK, settings.permissions().isEmpty() ? this.msg(player, "local_config.permission_none", new Object[0]) : this.msg(player, "local_config.permission", String.join((CharSequence)", ", settings.permissions())), List.of(this.msg(player, "local_config.permission_hint", new Object[0]))));
        inventory.setItem(23, this.resetItem(player, "local_config.reset_permission"));
        inventory.setItem(16, LocalConfigGuiManager.item(Material.WRITABLE_BOOK, this.msg(player, "local_config.lyrics", String.valueOf(settings.lines().size())), List.of(this.msg(player, "local_config.lyrics_hint", new Object[0]))));
        inventory.setItem(25, LocalConfigGuiManager.item(settings.lyricsEnabled() ? Material.LIME_DYE : Material.GRAY_DYE, this.msg(player, settings.lyricsEnabled() ? "local_config.lyrics_on" : "local_config.lyrics_off", new Object[0]), List.of(this.msg(player, "local_config.toggle_hint", new Object[0]))));
        LocalTrackSettings.Meta meta = settings.meta();
        boolean oneLine = meta.showsOneLine();
        inventory.setItem(29, this.metaItem(player, Material.OAK_SIGN, meta.title(), "local_config.meta_title", "local_config.meta_title_none", !oneLine));
        inventory.setItem(38, this.metaItem(player, Material.PLAYER_HEAD, meta.author(), "local_config.meta_author", "local_config.meta_author_none", !oneLine));
        inventory.setItem(33, this.metaItem(player, Material.BIRCH_SIGN, meta.text(), "local_config.meta_text", "local_config.meta_text_none", oneLine));
        ArrayList<String> modeLore = new ArrayList<String>();
        if (meta.oneLine() && meta.text() == null) {
            modeLore.add(this.msg(player, "local_config.one_line_needs_text", new Object[0]));
        }
        modeLore.add(this.msg(player, "local_config.meta_note", new Object[0]));
        modeLore.add(this.msg(player, "local_config.toggle_hint", new Object[0]));
        inventory.setItem(42, LocalConfigGuiManager.item(meta.oneLine() ? Material.REPEATER : Material.COMPARATOR, this.msg(player, meta.oneLine() ? "local_config.one_line_on" : "local_config.one_line_off", new Object[0]), modeLore));
        player.openInventory(inventory);
    }

    private ItemStack metaItem(Player player, Material material, String value, String setKey, String unsetKey, boolean shown) {
        return LocalConfigGuiManager.item(material, value == null ? this.msg(player, unsetKey, new Object[0]) : this.msg(player, setKey, value), List.of(this.msg(player, shown ? "local_config.meta_shown" : "local_config.meta_hidden", new Object[0]), this.msg(player, "local_config.meta_hint", new Object[0])));
    }

    public int currentVolume(LocalTrackSettings settings) {
        return settings.volume() != null ? settings.volume().intValue() : this.plugin.cdiscConfig().getVolume();
    }

    private ItemStack volumeItem(Player player, LocalTrackSettings settings) {
        int volume = this.currentVolume(settings);
        ItemStack item = LocalConfigGuiManager.item(Material.NOTE_BLOCK, settings.volume() == null ? this.msg(player, "local_config.volume_default", String.valueOf(volume)) : this.msg(player, "local_config.volume", String.valueOf(volume)), List.of(this.msg(player, "local_config.volume_hint", new Object[0])));
        item.setAmount(Math.max(1, Math.min(10, Math.round((float)volume / 10.0f))));
        return item;
    }

    public void openLyrics(Player player, String file, int page, boolean clearArmed) {
        if (!this.mayEdit(player)) {
            return;
        }
        LocalTrackSettings settings = this.settings(file);
        List<LocalTrackSettings.Line> lines = settings.lines();
        int shown = Math.max(0, Math.min(page, this.pageCount(settings) - 1));
        LocalConfigGuiHolder holder = new LocalConfigGuiHolder(LocalConfigGuiHolder.Mode.LYRICS, file, shown, clearArmed);
        Inventory inventory = Bukkit.createInventory((InventoryHolder)holder, (int)54, (String)this.msg(player, "local_config.lyrics_title", String.valueOf(shown + 1), String.valueOf(this.pageCount(settings))));
        holder.setInventory(inventory);
        int first = shown * PER_PAGE;
        for (int i = 0; i < PER_PAGE; ++i) {
            int index = first + i;
            if (index < lines.size()) {
                inventory.setItem(LocalConfigGuiManager.gridSlot(i), this.lineItem(player, index, lines.get(index)));
                continue;
            }
            if (index != lines.size()) continue;
            inventory.setItem(LocalConfigGuiManager.gridSlot(i), LocalConfigGuiManager.item(Material.LIME_DYE, this.msg(player, "local_config.add", new Object[0]), List.of(this.msg(player, "local_config.add_hint", new Object[0]))));
        }
        ItemStack separator = LocalConfigGuiManager.item(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 36; i < 45; ++i) {
            inventory.setItem(i, separator);
        }
        if (shown > 0) {
            inventory.setItem(45, LocalConfigGuiManager.item(Material.WHITE_STAINED_GLASS_PANE, this.msg(player, "local_config.previous_page", new Object[0]), List.of()));
        }
        if (shown < this.pageCount(settings) - 1) {
            inventory.setItem(53, LocalConfigGuiManager.item(Material.WHITE_STAINED_GLASS_PANE, this.msg(player, "local_config.next_page", new Object[0]), List.of()));
        }
        inventory.setItem(48, LocalConfigGuiManager.item(Material.RED_CONCRETE, this.msg(player, clearArmed ? "local_config.clear_confirm" : "local_config.clear", new Object[0]), List.of()));
        inventory.setItem(49, LocalConfigGuiManager.item(Material.LIME_CONCRETE, this.msg(player, "local_config.done", new Object[0]), List.of()));
        inventory.setItem(50, LocalConfigGuiManager.item(Material.CLOCK, this.msg(player, settings.syncWithTime() ? "local_config.sync_on" : "local_config.sync_off", new Object[0]), List.of(this.msg(player, "local_config.toggle_hint", new Object[0]))));
        player.openInventory(inventory);
    }

    private ItemStack lineItem(Player player, int index, LocalTrackSettings.Line line) {
        String number = String.valueOf(index + 1);
        String title = line.timed() ? this.msg(player, "local_config.line", number, LocalTrackSettings.formatTime(line.timeMs())) : this.msg(player, "local_config.line_untimed", number);
        ArrayList<String> lore = new ArrayList<String>(LocalConfigGuiManager.wrap(line.text().isEmpty() ? "\u00a78\u2026" : line.text()));
        lore.add("");
        lore.add(this.msg(player, "local_config.line_hint", new Object[0]));
        ItemStack item = LocalConfigGuiManager.item(line.timed() ? Material.PAPER : Material.MAP, title, lore);
        item.setAmount(Math.min(64, index + 1));
        return item;
    }

    private static List<String> wrap(String text) {
        ArrayList<String> out = new ArrayList<String>();
        StringBuilder current = new StringBuilder();
        for (String word : text.split(" ")) {
            if (current.length() > 0 && current.length() + word.length() + 1 > 40) {
                out.add("\u00a7f" + String.valueOf(current));
                current.setLength(0);
            }
            if (current.length() > 0) {
                current.append(' ');
            }
            current.append(word);
        }
        if (current.length() > 0) {
            out.add("\u00a7f" + String.valueOf(current));
        }
        return out;
    }

    public void prompt(Player player, Pending ask) {
        this.pending.put(player.getUniqueId(), ask);
        player.closeInventory();
        switch (ask.kind().ordinal()) {
            case 0: {
                player.sendMessage(this.msg(player, "local_config.name_prompt", new Object[0]));
                String now = this.settings(ask.file()).name();
                if (now == null) break;
                this.offerCurrent(player, now);
                break;
            }
            case 1: {
                player.sendMessage(this.msg(player, "local_config.permission_prompt", new Object[0]));
                List<String> now = this.settings(ask.file()).permissions();
                if (now.isEmpty()) break;
                this.offerCurrent(player, String.join((CharSequence)", ", now));
                break;
            }
            case 3: 
            case 4: 
            case 5: {
                LocalTrackSettings.Meta meta = this.settings(ask.file()).meta();
                String now = switch (ask.kind().ordinal()) {
                    case 3 -> meta.title();
                    case 4 -> meta.author();
                    default -> meta.text();
                };
                player.sendMessage(this.msg(player, switch (ask.kind().ordinal()) {
                    case 3 -> "local_config.title_prompt";
                    case 4 -> "local_config.author_prompt";
                    default -> "local_config.text_prompt";
                }, new Object[0]));
                if (now == null) break;
                this.offerCurrent(player, now);
                break;
            }
            case 2: {
                player.sendMessage(this.msg(player, "local_config.line_prompt", new Object[0]));
                List<LocalTrackSettings.Line> lines = this.settings(ask.file()).lines();
                if (ask.insert() || ask.index() >= lines.size()) break;
                this.offerCurrent(player, lines.get(ask.index()).asTyped());
            }
        }
    }

    private void offerCurrent(Player player, String value) {
        Chat.send(player, new BaseComponent[]{Chat.suggest(this.msg(player, "local_config.current", value), value, this.msg(player, "local_config.current_hover", new Object[0]))});
    }

    public Pending pendingOf(Player player) {
        return this.pending.get(player.getUniqueId());
    }

    public void cancel(Player player) {
        this.pending.remove(player.getUniqueId());
    }

    private ItemStack resetItem(Player player, String key) {
        return LocalConfigGuiManager.item(Material.BARRIER, this.msg(player, key, new Object[0]), List.of());
    }

    private static ItemStack item(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            if (!lore.isEmpty()) {
                meta.setLore(lore);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private static String shortName(String file) {
        int slash = file.lastIndexOf(47);
        String name = slash < 0 ? file : file.substring(slash + 1);
        return name.length() <= 24 ? name : name.substring(0, 23) + "\u2026";
    }

    public String msg(Player player, String key, Object ... args) {
        return this.plugin.getMessageManager().get(player, key, args);
    }

    public record Pending(String file, Kind kind, int index, boolean insert) {
    }

    public static enum Kind {
        NAME,
        PERMISSION,
        LINE,
        TITLE,
        AUTHOR,
        TEXT;

    }
}

