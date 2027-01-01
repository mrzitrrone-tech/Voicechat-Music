/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.ChatColor
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.HumanEntity
 *  org.bukkit.entity.Player
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.EventPriority
 *  org.bukkit.event.Listener
 *  org.bukkit.event.inventory.InventoryClickEvent
 *  org.bukkit.event.player.AsyncPlayerChatEvent
 *  org.bukkit.event.player.PlayerQuitEvent
 *  org.bukkit.inventory.InventoryHolder
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.gui;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.local.LocalTrackSettings;
import dev.valkdz.cdisc.gui.LocalConfigGuiHolder;
import dev.valkdz.cdisc.gui.LocalConfigGuiManager;
import dev.valkdz.cdisc.util.Chat;
import dev.valkdz.cdisc.util.Tasks;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.ChatColor;
import org.bukkit.entity.Entity;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.plugin.Plugin;

public final class LocalConfigGuiListener
implements Listener {
    private final Main plugin;

    public LocalConfigGuiListener(Main plugin) {
        this.plugin = plugin;
    }

    private LocalConfigGuiManager gui() {
        return this.plugin.getLocalConfigGuiManager();
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        InventoryHolder inventoryHolder = e.getInventory().getHolder();
        if (!(inventoryHolder instanceof LocalConfigGuiHolder)) {
            return;
        }
        LocalConfigGuiHolder holder = (LocalConfigGuiHolder)inventoryHolder;
        HumanEntity humanEntity = e.getWhoClicked();
        if (!(humanEntity instanceof Player)) {
            return;
        }
        Player player = (Player)humanEntity;
        e.setCancelled(true);
        int raw = e.getRawSlot();
        if (raw < 0 || raw >= e.getView().getTopInventory().getSize()) {
            return;
        }
        String file = holder.getFile();
        if (!this.gui().mayEdit(player) || !this.gui().exists(file)) {
            player.closeInventory();
            return;
        }
        switch (holder.getMode()) {
            case MAIN: {
                this.handleMain(player, file, raw, e.isRightClick());
                break;
            }
            case LYRICS: {
                this.handleLyrics(player, holder, raw, e.isRightClick(), e.isShiftClick());
            }
        }
    }

    private void handleMain(Player player, String file, int raw, boolean rightClick) {
        LocalTrackSettings updated;
        LocalTrackSettings settings = this.gui().settings(file);
        switch (raw) {
            case 10: {
                this.gui().prompt(player, new LocalConfigGuiManager.Pending(file, LocalConfigGuiManager.Kind.NAME, 0, false));
                LocalTrackSettings localTrackSettings = null;
                break;
            }
            case 14: {
                this.gui().prompt(player, new LocalConfigGuiManager.Pending(file, LocalConfigGuiManager.Kind.PERMISSION, 0, false));
                LocalTrackSettings localTrackSettings = null;
                break;
            }
            case 16: {
                this.gui().openLyrics(player, file, 0, false);
                LocalTrackSettings localTrackSettings = null;
                break;
            }
            case 19: {
                LocalTrackSettings localTrackSettings;
                if (settings.name() == null) {
                    localTrackSettings = null;
                    break;
                }
                localTrackSettings = settings.withName(null);
                break;
            }
            case 21: {
                LocalTrackSettings localTrackSettings;
                if (settings.volume() == null) {
                    localTrackSettings = null;
                    break;
                }
                localTrackSettings = settings.withVolume(null);
                break;
            }
            case 23: {
                LocalTrackSettings localTrackSettings;
                if (settings.permissions().isEmpty()) {
                    localTrackSettings = null;
                    break;
                }
                localTrackSettings = settings.withPermissions(List.of());
                break;
            }
            case 25: {
                LocalTrackSettings localTrackSettings = settings.withLyricsEnabled(!settings.lyricsEnabled());
                break;
            }
            case 12: {
                LocalTrackSettings localTrackSettings = settings.withVolume(LocalConfigGuiListener.stepVolume(this.gui().currentVolume(settings), rightClick ? -1 : 1));
                break;
            }
            case 29: {
                LocalTrackSettings localTrackSettings = this.metaClick(player, file, settings, LocalConfigGuiManager.Kind.TITLE, rightClick);
                break;
            }
            case 38: {
                LocalTrackSettings localTrackSettings = this.metaClick(player, file, settings, LocalConfigGuiManager.Kind.AUTHOR, rightClick);
                break;
            }
            case 33: {
                LocalTrackSettings localTrackSettings = this.metaClick(player, file, settings, LocalConfigGuiManager.Kind.TEXT, rightClick);
                break;
            }
            case 42: {
                LocalTrackSettings.Meta meta = settings.meta();
                LocalTrackSettings localTrackSettings = settings.withMeta(new LocalTrackSettings.Meta(meta.title(), meta.author(), meta.text(), !meta.oneLine()));
                break;
            }
            default: {
                LocalTrackSettings localTrackSettings = updated = null;
            }
        }
        if (updated == null) {
            return;
        }
        if (this.gui().save(player, file, updated)) {
            this.saved(player);
        }
        this.gui().open(player, file);
    }

    private LocalTrackSettings metaClick(Player player, String file, LocalTrackSettings settings, LocalConfigGuiManager.Kind kind, boolean reset) {
        if (!reset) {
            this.gui().prompt(player, new LocalConfigGuiManager.Pending(file, kind, 0, false));
            return null;
        }
        LocalTrackSettings updated = LocalConfigGuiListener.withMeta(settings, kind, null);
        return updated.meta().equals(settings.meta()) ? null : updated;
    }

    private static LocalTrackSettings withMeta(LocalTrackSettings settings, LocalConfigGuiManager.Kind kind, String value) {
        LocalTrackSettings.Meta meta = settings.meta();
        return settings.withMeta(switch (kind) {
            case LocalConfigGuiManager.Kind.TITLE -> new LocalTrackSettings.Meta(value, meta.author(), meta.text(), meta.oneLine());
            case LocalConfigGuiManager.Kind.AUTHOR -> new LocalTrackSettings.Meta(meta.title(), value, meta.text(), meta.oneLine());
            default -> new LocalTrackSettings.Meta(meta.title(), meta.author(), value, meta.oneLine());
        });
    }

    private static int stepVolume(int current, int direction) {
        int step = 10;
        int rounded = Math.round((float)current / (float)step) * step;
        return Math.max(step, Math.min(100, rounded + direction * step));
    }

    private void handleLyrics(Player player, LocalConfigGuiHolder holder, int raw, boolean rightClick, boolean shiftClick) {
        String file = holder.getFile();
        int page = holder.getPage();
        LocalTrackSettings settings = this.gui().settings(file);
        switch (raw) {
            case 45: {
                this.gui().openLyrics(player, file, page - 1, false);
                break;
            }
            case 53: {
                this.gui().openLyrics(player, file, page + 1, false);
                break;
            }
            case 49: {
                this.gui().open(player, file);
                break;
            }
            case 50: {
                if (this.gui().save(player, file, settings.withSyncWithTime(!settings.syncWithTime()))) {
                    this.saved(player);
                }
                this.gui().openLyrics(player, file, page, false);
                break;
            }
            case 48: {
                if (!holder.isClearArmed()) {
                    this.gui().openLyrics(player, file, page, !settings.lines().isEmpty());
                    return;
                }
                if (this.gui().save(player, file, settings.withLines(List.of()))) {
                    Chat.actionBar(player, "\u00a7a" + this.gui().msg(player, "local_config.cleared", new Object[0]));
                }
                this.gui().openLyrics(player, file, 0, false);
                break;
            }
            default: {
                int grid = LocalConfigGuiManager.gridIndex(raw);
                if (grid < 0) {
                    return;
                }
                int index = page * LocalConfigGuiManager.PER_PAGE + grid;
                int count = settings.lines().size();
                if (index > count) {
                    return;
                }
                if (index == count) {
                    this.gui().prompt(player, new LocalConfigGuiManager.Pending(file, LocalConfigGuiManager.Kind.LINE, index, true));
                    break;
                }
                if (shiftClick) {
                    ArrayList<LocalTrackSettings.Line> lines = new ArrayList<LocalTrackSettings.Line>(settings.lines());
                    lines.remove(index);
                    if (this.gui().save(player, file, settings.withLines(lines))) {
                        this.saved(player);
                    }
                    this.gui().openLyrics(player, file, page, false);
                    break;
                }
                this.gui().prompt(player, new LocalConfigGuiManager.Pending(file, LocalConfigGuiManager.Kind.LINE, index, rightClick));
            }
        }
    }

    @EventHandler(priority=EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent e) {
        Player player = e.getPlayer();
        LocalConfigGuiManager.Pending ask = this.gui().pendingOf(player);
        if (ask == null) {
            return;
        }
        e.setCancelled(true);
        this.gui().cancel(player);
        String typed = e.getMessage().trim();
        Tasks.entity((Plugin)this.plugin, (Entity)player, () -> this.answer(player, ask, typed));
    }

    private void answer(Player player, LocalConfigGuiManager.Pending ask, String typed) {
        if (!player.isOnline() || !this.gui().mayEdit(player)) {
            return;
        }
        if (!this.gui().exists(ask.file())) {
            player.sendMessage("\u00a7c" + this.gui().msg(player, "local_config.not_found", ask.file()));
            return;
        }
        if (!typed.equals(".")) {
            LocalTrackSettings settings = this.gui().settings(ask.file());
            LocalTrackSettings updated = switch (ask.kind()) {
                default -> throw new IncompatibleClassChangeError();
                case LocalConfigGuiManager.Kind.NAME -> this.named(player, ask.file(), settings, typed);
                case LocalConfigGuiManager.Kind.PERMISSION -> {
                    List<String> permissions = LocalTrackSettings.splitPermissions(typed);
                    if (permissions.isEmpty()) {
                        yield null;
                    }
                    yield settings.withPermissions(permissions);
                }
                case LocalConfigGuiManager.Kind.LINE -> LocalConfigGuiListener.lined(settings, ask, typed);
                case LocalConfigGuiManager.Kind.TITLE, LocalConfigGuiManager.Kind.AUTHOR, LocalConfigGuiManager.Kind.TEXT -> {
                    String value = ChatColor.stripColor((String)typed).trim();
                    if (value.isEmpty() || value.length() > 128) {
                        player.sendMessage("\u00a7c" + this.gui().msg(player, "local_config.meta_invalid", String.valueOf(128)));
                        yield null;
                    }
                    yield LocalConfigGuiListener.withMeta(settings, ask.kind(), value);
                }
            };
            if (updated != null && this.gui().save(player, ask.file(), updated)) {
                this.saved(player);
            }
        }
        if (ask.kind() == LocalConfigGuiManager.Kind.LINE) {
            this.gui().openLyrics(player, ask.file(), this.gui().pageOf(ask.index()), false);
        } else {
            this.gui().open(player, ask.file());
        }
    }

    private LocalTrackSettings named(Player player, String file, LocalTrackSettings settings, String typed) {
        String name = ChatColor.stripColor((String)typed).trim();
        if (name.isEmpty() || name.length() > 64) {
            player.sendMessage("\u00a7c" + this.gui().msg(player, "local_config.name_invalid", String.valueOf(64)));
            return null;
        }
        String owner = this.gui().library().ownerOfName(name);
        if (owner != null && !owner.equals(file)) {
            player.sendMessage("\u00a7c" + this.gui().msg(player, "local_config.name_taken", owner));
            return null;
        }
        return settings.withName(name);
    }

    private static LocalTrackSettings lined(LocalTrackSettings settings, LocalConfigGuiManager.Pending ask, String typed) {
        LocalTrackSettings.Line line = LocalTrackSettings.parseTyped(typed);
        if (line == null) {
            return null;
        }
        ArrayList<LocalTrackSettings.Line> lines = new ArrayList<LocalTrackSettings.Line>(settings.lines());
        int index = Math.min(ask.index(), lines.size());
        if (ask.insert() || index == lines.size()) {
            lines.add(index, line);
        } else {
            lines.set(index, line);
        }
        return settings.withLines(lines);
    }

    private void saved(Player player) {
        Chat.actionBar(player, "\u00a7a" + this.gui().msg(player, "local_config.saved", new Object[0]));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        this.gui().cancel(e.getPlayer());
    }
}

