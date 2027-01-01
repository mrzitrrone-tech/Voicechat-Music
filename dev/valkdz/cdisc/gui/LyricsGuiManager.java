/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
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
import dev.valkdz.cdisc.feature.lyrics.HologramStyle;
import dev.valkdz.cdisc.feature.lyrics.LyricsStyle;
import dev.valkdz.cdisc.gui.GuiHeads;
import dev.valkdz.cdisc.gui.Icons;
import dev.valkdz.cdisc.gui.LyricsGuiHolder;
import dev.valkdz.cdisc.permission.Action;
import dev.valkdz.cdisc.util.Tasks;
import java.lang.invoke.CallSite;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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

public class LyricsGuiManager {
    public static final int SIZE = 54;
    public static final int PAGES = 2;
    public static final int SLOT_TITLE = 4;
    public static final int SLOT_BACKGROUND_HEADER = 9;
    public static final int SLOT_BACKGROUND_COLOR = 11;
    public static final int SLOT_BACKGROUND_OPACITY = 12;
    public static final int SLOT_BRIGHTNESS = 14;
    public static final int SLOT_TEXT_HEADER = 18;
    public static final int SLOT_TEXT_COLOR = 19;
    public static final int SLOT_TEXT_OPACITY = 20;
    public static final int SLOT_TEXT_FORMAT_FIRST = 22;
    public static final int SLOT_CURRENT_HEADER = 27;
    public static final int SLOT_CURRENT_COLOR = 28;
    public static final int SLOT_CURRENT_OPACITY = 29;
    public static final int SLOT_CURRENT_FORMAT_FIRST = 31;
    public static final int SLOT_TRACK_HEADER = 36;
    public static final int SLOT_TRACK_COLOR = 37;
    public static final int SLOT_TRACK_OPACITY = 38;
    public static final int SLOT_TRACK_FORMAT_FIRST = 40;
    public static final int SLOT_PLACEMENT_HEADER = 9;
    public static final int SLOT_SIZE = 11;
    public static final int SLOT_HEIGHT = 12;
    public static final int SLOT_LINE_WIDTH = 13;
    public static final int SLOT_LINES_BEFORE = 14;
    public static final int SLOT_LINES_AFTER = 15;
    public static final int SLOT_LOOK_HEADER = 18;
    public static final int SLOT_SHADOW = 20;
    public static final int SLOT_SEE_THROUGH = 21;
    public static final int SLOT_ANIMATION_HEADER = 27;
    public static final int SLOT_FADE_TICKS = 29;
    public static final int SLOT_SLIDE = 30;
    public static final int SLOT_COUNTDOWN = 31;
    public static final int SLOT_RESET = 45;
    public static final int SLOT_RESTORE = 47;
    public static final int SLOT_PAGE = 49;
    public static final int SLOT_BACK = 53;
    public static final int CONFIRM_PAGE = -1;
    public static final int CONFIRM_SIZE = 9;
    public static final int CONFIRM_SLOT_NO = 2;
    public static final int CONFIRM_SLOT_INFO = 4;
    public static final int CONFIRM_SLOT_YES = 6;
    public static final char[] FORMATS = new char[]{'l', 'o', 'n', 'm', 'k'};
    private static final String[] FORMAT_KEYS = new String[]{"bold", "italic", "underline", "strike", "magic"};
    public static final char[] COLORS = new char[]{'f', '7', '8', '0', 'e', '6', 'c', '4', 'a', '2', 'b', '3', '9', '1', 'd', '5'};
    private static final Material[] COLOR_WOOL = new Material[]{Material.WHITE_WOOL, Material.LIGHT_GRAY_WOOL, Material.GRAY_WOOL, Material.BLACK_WOOL, Material.YELLOW_WOOL, Material.ORANGE_WOOL, Material.RED_WOOL, Material.RED_WOOL, Material.LIME_WOOL, Material.GREEN_WOOL, Material.LIGHT_BLUE_WOOL, Material.CYAN_WOOL, Material.BLUE_WOOL, Material.BLUE_WOOL, Material.MAGENTA_WOOL, Material.PURPLE_WOOL};
    public static final int[] COLOR_RGB = new int[]{0xFFFFFF, 0xAAAAAA, 0x555555, 0, 0xFFFF55, 0xFFAA00, 0xFF5555, 0xAA0000, 0x55FF55, 43520, 0x55FFFF, 43690, 0x5555FF, 170, 0xFF55FF, 0xAA00AA};
    public static final int OPACITY_STEP = 25;
    private final Main plugin;

    public LyricsGuiManager(Main plugin) {
        this.plugin = plugin;
    }

    public void openPreset(Player player) {
        if (!this.plugin.getPermissions().allows((CommandSender)player, Action.LYRICS_PRESET)) {
            return;
        }
        if (this.plugin.getHologramPresets().isForced(player.getUniqueId())) {
            player.sendMessage("\u00a7c" + this.plugin.getMessageManager().get(player, "command.server_preset.forced", new Object[0]));
            return;
        }
        this.open(player, new LyricsGuiHolder(player.getUniqueId(), 0));
    }

    public void openServerPreset(Player player, String name) {
        this.open(player, new LyricsGuiHolder(player.getUniqueId(), 0, 0, name));
    }

    public void openPage(Player player, LyricsGuiHolder from, int page) {
        this.open(player, new LyricsGuiHolder(from.getOwner(), page, page, from.getServerPreset()));
    }

    private String title(Player player, LyricsGuiHolder holder) {
        return holder.getServerPreset() == null ? this.plugin.getMessageManager().get(player, "gui.lyrics_look.preset_title", new Object[0]) : this.plugin.getMessageManager().get(player, "command.server_preset.title", holder.getServerPreset());
    }

    private void open(Player player, LyricsGuiHolder holder) {
        Inventory inventory = Bukkit.createInventory((InventoryHolder)holder, (int)54, (String)this.title(player, holder));
        holder.setInventory(inventory);
        this.fill(player, holder, inventory);
        player.openInventory(inventory);
        this.updatePreview(player, holder);
    }

    public void openResetConfirm(Player player, LyricsGuiHolder from) {
        LyricsGuiHolder holder = new LyricsGuiHolder(from.getOwner(), -1, from.getPage(), from.getServerPreset());
        Inventory inventory = Bukkit.createInventory((InventoryHolder)holder, (int)9, (String)this.plugin.getMessageManager().get(player, "gui.lyrics_look.confirm_title", new Object[0]));
        holder.setInventory(inventory);
        ItemStack filler = LyricsGuiManager.simple(Icons.pane(player, Material.GRAY_STAINED_GLASS_PANE), " ", List.of());
        for (int slot = 0; slot < 9; ++slot) {
            inventory.setItem(slot, filler);
        }
        inventory.setItem(2, LyricsGuiManager.simple(Material.GREEN_WOOL, this.plugin.getMessageManager().get(player, "gui.lyrics_look.confirm_no", new Object[0]), List.of(this.plugin.getMessageManager().get(player, "gui.lyrics_look.confirm_no_lore", new Object[0]))));
        inventory.setItem(4, LyricsGuiManager.simple(Material.BARRIER, "\u00a7e" + this.plugin.getMessageManager().get(player, "gui.lyrics_look.confirm_title", new Object[0]), List.of("\u00a77" + this.plugin.getMessageManager().get(player, "gui.lyrics_look.reset_lore", new Object[0]))));
        inventory.setItem(6, LyricsGuiManager.simple(Material.RED_WOOL, this.plugin.getMessageManager().get(player, "gui.lyrics_look.confirm_yes", new Object[0]), List.of(this.plugin.getMessageManager().get(player, "gui.lyrics_look.confirm_yes_lore", new Object[0]), this.plugin.getMessageManager().get(player, "gui.lyrics_look.confirm_irreversible", new Object[0]))));
        player.openInventory(inventory);
    }

    public void refresh(Player player) {
        InventoryHolder inventoryHolder = player.getOpenInventory().getTopInventory().getHolder();
        if (!(inventoryHolder instanceof LyricsGuiHolder)) {
            return;
        }
        LyricsGuiHolder holder = (LyricsGuiHolder)inventoryHolder;
        if (holder.getPage() == -1) {
            return;
        }
        this.fill(player, holder, holder.getInventory());
        player.updateInventory();
        this.updatePreview(player, holder);
    }

    private void updatePreview(Player player, LyricsGuiHolder holder) {
        if (holder.getServerPreset() == null && this.plugin.getLyricsDisplay().showsOwnStyleTo(player)) {
            this.plugin.getHologramPreview().hide(player);
            return;
        }
        this.plugin.getHologramPreview().show(player, this.styleOf(holder));
    }

    public HologramStyle styleOf(LyricsGuiHolder holder) {
        if (holder.getServerPreset() == null) {
            return this.plugin.getHologramPresets().getOrDefault(holder.getOwner());
        }
        HologramStyle named = this.plugin.getHologramPresets().server(holder.getServerPreset());
        return named != null ? named : this.defaults();
    }

    public boolean stillEditable(Player player, LyricsGuiHolder holder) {
        boolean editable;
        boolean bl = holder.getServerPreset() == null ? !this.plugin.getHologramPresets().isForced(holder.getOwner()) : (editable = this.plugin.getHologramPresets().server(holder.getServerPreset()) != null && this.plugin.getPermissions().allows((CommandSender)player, Action.ADMIN_PRESETS));
        if (!editable) {
            player.closeInventory();
        }
        return editable;
    }

    public void apply(Player player, LyricsGuiHolder holder, HologramStyle style) {
        if (holder.getServerPreset() == null) {
            if (this.coversOwn(holder)) {
                this.plugin.getHologramPresets().unassign(holder.getOwner());
            }
            this.plugin.getHologramPresets().set(holder.getOwner(), style);
            this.plugin.presetChanged(player);
            return;
        }
        this.plugin.getHologramPresets().setServer(holder.getServerPreset(), style);
        this.serverPresetChanged(holder.getServerPreset());
    }

    public void serverPresetChanged(String name) {
        for (Player target : Bukkit.getOnlinePlayers()) {
            if (!this.plugin.getHologramPresets().follows(target.getUniqueId(), name)) continue;
            Tasks.onEntity((Plugin)this.plugin, (Entity)target, () -> this.plugin.presetChanged(target));
        }
    }

    public boolean coversOwn(LyricsGuiHolder holder) {
        return holder.getServerPreset() == null && this.plugin.getHologramPresets().coversOwn(holder.getOwner());
    }

    public void restoreOwn(Player player, LyricsGuiHolder holder) {
        this.plugin.getHologramPresets().unassign(holder.getOwner());
        this.plugin.presetChanged(player);
    }

    public boolean isCustomised(LyricsGuiHolder holder) {
        if (holder.getServerPreset() == null) {
            return this.plugin.getHologramPresets().has(holder.getOwner());
        }
        return !this.styleOf(holder).equals(this.defaults());
    }

    public void reset(Player player, LyricsGuiHolder holder) {
        if (holder.getServerPreset() != null) {
            this.apply(player, holder, this.defaults());
            return;
        }
        this.plugin.getHologramPresets().clear(holder.getOwner());
        this.plugin.presetChanged(player);
    }

    private HologramStyle defaults() {
        return HologramStyle.fromConfig(this.plugin.cdiscConfig());
    }

    private void fill(Player player, LyricsGuiHolder holder, Inventory inventory) {
        HologramStyle style = this.styleOf(holder);
        ItemStack filler = LyricsGuiManager.simple(Icons.pane(player, Material.GRAY_STAINED_GLASS_PANE), " ", List.of());
        for (int slot = 0; slot < 54; ++slot) {
            inventory.setItem(slot, filler);
        }
        inventory.setItem(4, this.titleItem(player, holder, style));
        if (holder.getPage() == 0) {
            this.fillColors(player, inventory, style);
        } else {
            this.fillLayout(player, inventory, style);
        }
        inventory.setItem(45, this.resetItem(player, holder));
        if (this.coversOwn(holder)) {
            inventory.setItem(47, LyricsGuiManager.simple(Material.RECOVERY_COMPASS, "\u00a7a" + this.plugin.getMessageManager().get(player, "gui.lyrics_look.restore_own", new Object[0]), List.of("\u00a77" + this.plugin.getMessageManager().get(player, "gui.lyrics_look.restore_own_lore", new Object[0]))));
        }
        inventory.setItem(49, this.pageItem(player, holder));
        inventory.setItem(53, LyricsGuiManager.simple(Icons.pick(player, GuiHeads.BACK, Material.ARROW), this.plugin.getMessageManager().get(player, "gui.lyrics_look.close", new Object[0]), List.of()));
    }

    private void fillColors(Player player, Inventory inventory, HologramStyle style) {
        int i;
        inventory.setItem(9, this.header(player, Material.BLACK_STAINED_GLASS_PANE, "gui.lyrics_look.header_background"));
        inventory.setItem(11, this.rgbColorItem(player, style.backgroundColor()));
        inventory.setItem(12, this.opacityItem(player, Material.BLACK_STAINED_GLASS, "gui.lyrics_look.background_opacity", style.backgroundOpacity()));
        inventory.setItem(14, this.brightnessItem(player, style.brightness()));
        inventory.setItem(18, this.header(player, Material.PAPER, "gui.lyrics_look.header_text"));
        inventory.setItem(19, this.colorItem(player, style.textPrefix(), "gui.lyrics_look.color_text"));
        inventory.setItem(20, this.opacityItem(player, Material.GLASS, "gui.lyrics_look.text_opacity", style.textOpacity()));
        for (i = 0; i < FORMATS.length; ++i) {
            inventory.setItem(22 + i, this.formatItem(player, style.textPrefix(), i));
        }
        inventory.setItem(27, this.header(player, Material.NAME_TAG, "gui.lyrics_look.header_current"));
        inventory.setItem(28, this.colorItem(player, style.currentPrefix(), "gui.lyrics_look.color_current"));
        inventory.setItem(29, this.opacityItem(player, Material.GLASS, "gui.lyrics_look.current_opacity", style.currentOpacity()));
        for (i = 0; i < FORMATS.length; ++i) {
            inventory.setItem(31 + i, this.formatItem(player, style.currentPrefix(), i));
        }
        inventory.setItem(36, this.header(player, Material.JUKEBOX, "gui.lyrics_look.header_track"));
        inventory.setItem(37, this.colorItem(player, style.trackPrefix(), "gui.lyrics_look.color_track"));
        inventory.setItem(38, this.opacityItem(player, Material.GLASS, "gui.lyrics_look.track_opacity", style.trackOpacity()));
        for (i = 0; i < FORMATS.length; ++i) {
            inventory.setItem(40 + i, this.formatItem(player, style.trackPrefix(), i));
        }
    }

    private void fillLayout(Player player, Inventory inventory, HologramStyle style) {
        inventory.setItem(9, this.header(player, Material.SCAFFOLDING, "gui.lyrics_look.header_placement"));
        inventory.setItem(11, this.numberItem(player, Material.SPYGLASS, "gui.lyrics_look.size", String.valueOf(style.size()), "hint_cycle"));
        inventory.setItem(12, this.numberItem(player, Material.LADDER, "gui.lyrics_look.height", String.format(Locale.ROOT, "%.1f", style.height()), "hint_adjust"));
        inventory.setItem(13, this.numberItem(player, Material.STRING, "gui.lyrics_look.line_width", String.valueOf(style.lineWidth()), "hint_adjust"));
        inventory.setItem(14, this.numberItem(player, Material.BOOK, "gui.lyrics_look.lines_before", String.valueOf(style.linesBefore()), "hint_cycle"));
        inventory.setItem(15, this.numberItem(player, Material.WRITABLE_BOOK, "gui.lyrics_look.lines_after", String.valueOf(style.linesAfter()), "hint_cycle"));
        inventory.setItem(18, this.header(player, Material.ITEM_FRAME, "gui.lyrics_look.header_look"));
        inventory.setItem(20, this.toggleItem(player, "gui.lyrics_look.shadow", style.shadow(), null));
        inventory.setItem(21, this.toggleItem(player, "gui.lyrics_look.see_through", style.seeThrough(), null));
        inventory.setItem(27, this.header(player, Material.CLOCK, "gui.lyrics_look.header_animation"));
        inventory.setItem(29, this.numberItem(player, Material.CLOCK, "gui.lyrics_look.fade_ticks", String.valueOf(style.fadeTicks()), "hint_adjust"));
        inventory.setItem(30, this.toggleItem(player, "gui.lyrics_look.slide", style.slide(), null));
        inventory.setItem(31, this.toggleItem(player, "gui.lyrics_look.countdown", style.countdown(), null));
    }

    private ItemStack titleItem(Player player, LyricsGuiHolder holder, HologramStyle style) {
        LyricsStyle colours = style.lyricsStyle();
        ArrayList<String> lore = new ArrayList<String>();
        lore.add("\u00a77" + this.plugin.getMessageManager().get(player, holder.getServerPreset() == null ? "gui.lyrics_look.preset_lore" : "command.server_preset.lore", new Object[0]));
        lore.add("");
        lore.add(LyricsStyle.paint(colours.other(), this.plugin.getMessageManager().get(player, "gui.lyrics_look.sample_other", new Object[0])));
        lore.add(LyricsStyle.paint(colours.current(), this.plugin.getMessageManager().get(player, "gui.lyrics_look.sample_current", new Object[0])));
        lore.add(LyricsStyle.paint(colours.other(), this.plugin.getMessageManager().get(player, "gui.lyrics_look.sample_other", new Object[0])));
        lore.add("");
        lore.add(LyricsStyle.paint(style.trackColor(), this.plugin.getMessageManager().get(player, "gui.lyrics_look.sample_track", new Object[0])));
        return LyricsGuiManager.simple(Material.PLAYER_HEAD, this.title(player, holder), lore);
    }

    private ItemStack pageItem(Player player, LyricsGuiHolder holder) {
        List<CallSite> lore = List.of("\u00a78" + this.plugin.getMessageManager().get(player, "gui.lyrics_look.hint_toggle", new Object[0]));
        return LyricsGuiManager.simple(Material.COMPASS, "\u00a7f" + this.plugin.getMessageManager().get(player, holder.getPage() == 0 ? "gui.lyrics_look.page_layout" : "gui.lyrics_look.page_colors", new Object[0]), lore);
    }

    private ItemStack header(Player player, Material material, String key) {
        return LyricsGuiManager.simple(material, "\u00a7e\u00a7l" + this.plugin.getMessageManager().get(player, key, new Object[0]), List.of());
    }

    private ItemStack opacityItem(Player player, Material material, String key, int opacity) {
        List<CallSite> lore = List.of("\u00a77" + this.plugin.getMessageManager().get(player, "gui.lyrics_look.value", LyricsGuiManager.percent(opacity), opacity), "", "\u00a78" + this.plugin.getMessageManager().get(player, "gui.lyrics_look.hint_adjust", new Object[0]));
        return LyricsGuiManager.simple(material, "\u00a7f" + this.plugin.getMessageManager().get(player, key, new Object[0]), lore);
    }

    private ItemStack numberItem(Player player, Material material, String key, String value, String hint) {
        List<CallSite> lore = List.of("\u00a77" + this.plugin.getMessageManager().get(player, "gui.lyrics_look.value_plain", value), "", "\u00a78" + this.plugin.getMessageManager().get(player, "gui.lyrics_look." + hint, new Object[0]));
        return LyricsGuiManager.simple(material, "\u00a7f" + this.plugin.getMessageManager().get(player, key, new Object[0]), lore);
    }

    private ItemStack toggleItem(Player player, String key, boolean on, String noteKey) {
        ArrayList<String> lore = new ArrayList<String>();
        lore.add("\u00a77" + this.onOff(player, on));
        lore.add("");
        if (noteKey != null) {
            lore.add("\u00a78" + this.plugin.getMessageManager().get(player, noteKey, new Object[0]));
        }
        lore.add("\u00a78" + this.plugin.getMessageManager().get(player, "gui.lyrics_look.hint_toggle", new Object[0]));
        return LyricsGuiManager.simple(on ? Material.LIME_DYE : Material.GRAY_DYE, (on ? "\u00a7a" : "\u00a78") + this.plugin.getMessageManager().get(player, key, new Object[0]), lore);
    }

    private String onOff(Player player, boolean on) {
        return this.plugin.getMessageManager().get(player, on ? "gui.lyrics_look.state_on" : "gui.lyrics_look.state_off", new Object[0]);
    }

    private ItemStack brightnessItem(Player player, int brightness) {
        String value = brightness < 0 ? this.plugin.getMessageManager().get(player, "gui.lyrics_look.brightness_world", new Object[0]) : String.valueOf(brightness);
        List<CallSite> lore = List.of("\u00a77" + this.plugin.getMessageManager().get(player, "gui.lyrics_look.value_plain", value), "", "\u00a78" + this.plugin.getMessageManager().get(player, "gui.lyrics_look.brightness_note", new Object[0]), "\u00a78" + this.plugin.getMessageManager().get(player, "gui.lyrics_look.hint_cycle", new Object[0]));
        return LyricsGuiManager.simple(brightness < 0 ? Material.GLOWSTONE_DUST : Material.GLOWSTONE, "\u00a7f" + this.plugin.getMessageManager().get(player, "gui.lyrics_look.brightness", new Object[0]), lore);
    }

    private ItemStack rgbColorItem(Player player, int rgb) {
        int index = LyricsGuiManager.indexOfRgb(rgb);
        List<CallSite> lore = List.of("\u00a77" + this.plugin.getMessageManager().get(player, "gui.lyrics_look.value_plain", "\u00a7" + (index < 0 ? (char)'f' : COLORS[index]) + this.colorName(player, index)), "", "\u00a78" + this.plugin.getMessageManager().get(player, "gui.lyrics_look.hint_cycle", new Object[0]));
        return LyricsGuiManager.simple(index < 0 ? Material.BLACK_WOOL : COLOR_WOOL[index], "\u00a7f" + this.plugin.getMessageManager().get(player, "gui.lyrics_look.background_color", new Object[0]), lore);
    }

    private ItemStack colorItem(Player player, String prefix, String key) {
        int index = LyricsGuiManager.indexOfColor(LyricsStyle.colorCode(prefix));
        List<CallSite> lore = List.of("\u00a77" + this.plugin.getMessageManager().get(player, "gui.lyrics_look.value_plain", "\u00a7" + (index < 0 ? (char)'f' : COLORS[index]) + this.colorName(player, index)), "", "\u00a78" + this.plugin.getMessageManager().get(player, "gui.lyrics_look.hint_cycle", new Object[0]));
        return LyricsGuiManager.simple(index < 0 ? Material.WHITE_WOOL : COLOR_WOOL[index], "\u00a7f" + this.plugin.getMessageManager().get(player, key, new Object[0]), lore);
    }

    private String colorName(Player player, int index) {
        return this.plugin.getMessageManager().get(player, (String)(index < 0 ? "gui.lyrics_look.color_custom" : "gui.lyrics_look.color_" + COLORS[index]), new Object[0]);
    }

    private ItemStack formatItem(Player player, String prefix, int index) {
        char code = FORMATS[index];
        boolean on = LyricsStyle.hasFormat(prefix, code);
        String label = this.plugin.getMessageManager().get(player, "gui.lyrics_look.format_" + FORMAT_KEYS[index], new Object[0]);
        List<CallSite> lore = List.of("\u00a77" + this.onOff(player, on), "", "\u00a78" + this.plugin.getMessageManager().get(player, "gui.lyrics_look.hint_toggle", new Object[0]));
        String worn = on && code != 'k' ? "\u00a7a\u00a7" + code : (on ? "\u00a7a" : "\u00a78");
        return LyricsGuiManager.simple(on ? Material.LIME_DYE : Material.GRAY_DYE, worn + label, lore);
    }

    private ItemStack resetItem(Player player, LyricsGuiHolder holder) {
        boolean customised = this.isCustomised(holder);
        List<CallSite> lore = List.of("\u00a77" + this.plugin.getMessageManager().get(player, customised ? "gui.lyrics_look.reset_lore" : "gui.lyrics_look.reset_already", new Object[0]));
        return LyricsGuiManager.simple(customised ? Material.BARRIER : Material.STRUCTURE_VOID, "\u00a7c" + this.plugin.getMessageManager().get(player, "gui.lyrics_look.reset", new Object[0]), lore);
    }

    public static int indexOfColor(char code) {
        for (int i = 0; i < COLORS.length; ++i) {
            if (COLORS[i] != code) continue;
            return i;
        }
        return -1;
    }

    public static int indexOfRgb(int rgb) {
        for (int i = 0; i < COLOR_RGB.length; ++i) {
            if (COLOR_RGB[i] != (rgb & 0xFFFFFF)) continue;
            return i;
        }
        return -1;
    }

    private static int percent(int opacity) {
        return Math.round((float)opacity * 100.0f / 255.0f);
    }

    private static ItemStack simple(Material material, String name, List<String> lore) {
        return LyricsGuiManager.simple(new ItemStack(material), name, lore);
    }

    private static ItemStack simple(ItemStack item, String name, List<String> lore) {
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
}

