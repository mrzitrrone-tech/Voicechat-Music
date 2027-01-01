/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.md_5.bungee.api.chat.BaseComponent
 *  org.bukkit.command.CommandSender
 *  org.bukkit.entity.Player
 */
package dev.valkdz.cdisc.command;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.lyrics.HologramStyle;
import dev.valkdz.cdisc.feature.lyrics.PresetOffers;
import dev.valkdz.cdisc.permission.Action;
import dev.valkdz.cdisc.util.Chat;
import java.util.List;
import java.util.Locale;
import net.md_5.bungee.api.chat.BaseComponent;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class PresetSubcommand {
    public static final List<String> SUBS = List.of("share", "accept", "deny");
    private final Main plugin;

    public PresetSubcommand(Main plugin) {
        this.plugin = plugin;
    }

    public void handle(Player player, String[] args) {
        if (!this.plugin.cdiscConfig().isLyricsEnabled()) {
            player.sendMessage("\u00a7c" + this.message(player, "gui.lyrics_look.disabled", new Object[0]));
            return;
        }
        if (args.length < 2) {
            this.plugin.getLyricsGuiManager().openPreset(player);
            return;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "share": {
                if (!this.plugin.getPermissions().require((CommandSender)player, Action.LYRICS_SHARE)) break;
                this.share(player, args);
                break;
            }
            case "accept": {
                this.accept(player);
                break;
            }
            case "deny": {
                this.deny(player);
                break;
            }
            default: {
                player.sendMessage("\u00a7c" + this.message(player, "command.preset.usage", new Object[0]));
            }
        }
    }

    private void share(Player from, String[] args) {
        if (args.length < 3) {
            this.shareUsage(from);
            return;
        }
        HologramStyle mine = this.plugin.getHologramPresets().get(from.getUniqueId());
        if (mine == null) {
            from.sendMessage("\u00a7c" + this.message(from, "command.preset.none_of_yours", new Object[0]));
            return;
        }
        Player to = this.plugin.getServer().getPlayerExact(args[2]);
        if (to == null) {
            from.sendMessage("\u00a7c" + this.message(from, "command.preset.no_such_player", args[2]));
            return;
        }
        if (to.equals((Object)from)) {
            from.sendMessage("\u00a7c" + this.message(from, "command.preset.yourself", new Object[0]));
            return;
        }
        boolean replaced = this.plugin.getPresetOffers().offer(to.getUniqueId(), from.getUniqueId(), from.getName(), mine);
        from.sendMessage("\u00a7a" + this.message(from, "command.preset.sent", to.getName(), PresetOffers.lifetimeSeconds()));
        if (replaced) {
            from.sendMessage("\u00a77" + this.message(from, "command.preset.replaced", to.getName()));
        }
        this.ask(to, from.getName());
    }

    private void ask(Player to, String fromName) {
        to.sendMessage("");
        to.sendMessage("\u00a7e" + this.message(to, "command.preset.offer", fromName));
        Chat.send(to, new BaseComponent[]{Chat.command("\u00a7a[" + this.message(to, "command.preset.accept_button", new Object[0]) + "]", "/cdisc preset accept", this.message(to, "command.preset.accept_hover", new Object[0])), Chat.block("\u00a77 "), Chat.command("\u00a7c[" + this.message(to, "command.preset.deny_button", new Object[0]) + "]", "/cdisc preset deny", this.message(to, "command.preset.deny_hover", new Object[0]))});
        to.sendMessage("\u00a78" + this.message(to, "command.preset.offer_note", PresetOffers.lifetimeSeconds()));
    }

    private void accept(Player player) {
        if (this.plugin.getHologramPresets().isForced(player.getUniqueId())) {
            player.sendMessage("\u00a7c" + this.message(player, "command.server_preset.forced", new Object[0]));
            return;
        }
        PresetOffers.Offer offer = this.plugin.getPresetOffers().claim(player.getUniqueId());
        if (offer == null) {
            player.sendMessage("\u00a7c" + this.message(player, "command.preset.nothing_waiting", new Object[0]));
            return;
        }
        this.plugin.getHologramPresets().set(player.getUniqueId(), offer.style());
        this.plugin.presetChanged(player);
        player.sendMessage("\u00a7a" + this.message(player, "command.preset.accepted", offer.fromName()));
        Player from = this.plugin.getServer().getPlayer(offer.from());
        if (from != null) {
            from.sendMessage("\u00a7a" + this.message(from, "command.preset.they_accepted", player.getName()));
        }
    }

    private void deny(Player player) {
        PresetOffers.Offer offer = this.plugin.getPresetOffers().claim(player.getUniqueId());
        if (offer == null) {
            player.sendMessage("\u00a7c" + this.message(player, "command.preset.nothing_waiting", new Object[0]));
            return;
        }
        player.sendMessage("\u00a77" + this.message(player, "command.preset.denied", offer.fromName()));
        Player from = this.plugin.getServer().getPlayer(offer.from());
        if (from != null) {
            from.sendMessage("\u00a77" + this.message(from, "command.preset.they_denied", player.getName()));
        }
    }

    public List<String> complete(Player player, String[] args) {
        if (args.length == 2) {
            return SUBS.stream().filter(s -> s.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 3 && args[1].equalsIgnoreCase("share")) {
            return this.plugin.getServer().getOnlinePlayers().stream().filter(online -> !online.equals((Object)player)).map(Player::getName).filter(name -> name.toLowerCase(Locale.ROOT).startsWith(args[2].toLowerCase(Locale.ROOT))).sorted().toList();
        }
        return List.of();
    }

    private void shareUsage(Player player) {
        player.sendMessage("\u00a7c" + this.message(player, "command.preset.share_usage", new Object[0]));
    }

    private String message(Player player, String path, Object ... args) {
        return this.plugin.getMessageManager().get(player, path, args);
    }
}

