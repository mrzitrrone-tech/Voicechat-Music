/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.md_5.bungee.api.chat.BaseComponent
 *  net.md_5.bungee.api.chat.TextComponent
 *  org.bukkit.command.CommandSender
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.command;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.audio.source.DeviceCode;
import dev.valkdz.cdisc.audio.source.music.YandexAccount;
import dev.valkdz.cdisc.audio.source.youtube.YoutubeAccount;
import dev.valkdz.cdisc.util.Chat;
import dev.valkdz.cdisc.util.Tasks;
import java.io.IOException;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

public final class AccountSetup {
    public static final String CONFIRM = "--confirm-rewrite";
    public static final String YANDEX = "yandex";
    private static final String COMMAND = "/cdisc admin oauth-setup";
    private static final char LINK = '\u0001';
    private static final char CODE = '\u0002';
    private static final DeviceCode ASKING = new DeviceCode("", "", 0);
    private final Main plugin;
    private final Map<Service, AtomicReference<DeviceCode>> pending = new EnumMap<Service, AtomicReference<DeviceCode>>(Service.class);

    public AccountSetup(Main plugin) {
        this.plugin = plugin;
        for (Service service : Service.values()) {
            this.pending.put(service, new AtomicReference());
        }
    }

    public void start(CommandSender sender, String[] parts) {
        Service service;
        boolean confirmed = Arrays.asList(parts).contains(CONFIRM);
        Service service2 = service = Arrays.stream(parts).anyMatch(YANDEX::equalsIgnoreCase) ? Service.YANDEX : Service.YOUTUBE;
        if (!confirmed && this.linked(service)) {
            this.alreadyLinked(sender, service);
            return;
        }
        AtomicReference<DeviceCode> slot = this.pending.get((Object)service);
        if (slot.get() != null || !slot.compareAndSet(null, ASKING)) {
            DeviceCode shown = slot.get();
            sender.sendMessage("\u00a7e" + (shown == null || shown == ASKING ? this.message(sender, service.messages + "starting", new Object[0]) : this.message(sender, "cdisc.oauth_busy", shown.userCode(), shown.verificationUrl())));
            return;
        }
        sender.sendMessage("\u00a77" + this.message(sender, service.messages + "starting", new Object[0]));
        Tasks.async((Plugin)this.plugin, () -> {
            try {
                Consumer<DeviceCode> show = code -> {
                    slot.set((DeviceCode)code);
                    this.reply(sender, () -> this.showCode(sender, service, (DeviceCode)code));
                };
                if (service == Service.YANDEX) {
                    this.linkYandex(sender, show);
                } else {
                    this.linkYoutube(sender, show);
                }
            }
            catch (Exception e) {
                this.reply(sender, () -> sender.sendMessage("\u00a7c" + this.message(sender, service.messages + "failed", String.valueOf(e.getMessage()))));
            }
            finally {
                slot.set(null);
            }
        });
    }

    private boolean linked(Service service) {
        if (service == Service.YANDEX) {
            return !this.plugin.cdiscConfig().getYandexMusicAccessToken().isBlank();
        }
        return !this.plugin.cdiscConfig().getYoutubeRefreshToken().isBlank() && !this.youtube().signedOut();
    }

    private void linkYoutube(CommandSender sender, Consumer<DeviceCode> show) throws IOException {
        YoutubeAccount account = this.youtube();
        this.plugin.cdiscConfig().setYoutubeRefreshToken(account.link(show));
        account.warmUp();
        this.reply(sender, () -> {
            sender.sendMessage("\u00a7a" + this.message(sender, "cdisc.oauth_success", new Object[0]));
            if (!this.plugin.cdiscConfig().isYoutubeAccountEnabled()) {
                sender.sendMessage("\u00a7e" + this.message(sender, "cdisc.oauth_switched_off", new Object[0]));
            }
        });
    }

    private void linkYandex(CommandSender sender, Consumer<DeviceCode> show) throws IOException {
        String token = YandexAccount.link(show);
        Tasks.global((Plugin)this.plugin, () -> {
            this.plugin.cdiscConfig().setYandexMusicAccessToken(token);
            this.plugin.getAudioPlayerManager().getTrackLoader().reloadSources();
        });
        this.reply(sender, () -> {
            sender.sendMessage("\u00a7a" + this.message(sender, "cdisc.oauth_yandex_success", new Object[0]));
            if (!this.plugin.cdiscConfig().isYandexMusicEnabled()) {
                sender.sendMessage("\u00a7e" + this.message(sender, "cdisc.oauth_yandex_switched_off", new Object[0]));
            }
        });
    }

    private YoutubeAccount youtube() {
        return this.plugin.getAudioPlayerManager().getTrackLoader().youtubeAccount();
    }

    private void alreadyLinked(CommandSender sender, Service service) {
        String said = "\u00a7a" + this.message(sender, service.messages + "already", new Object[0]);
        if (!(sender instanceof Player)) {
            sender.sendMessage(said);
            sender.sendMessage("\u00a77" + this.message(sender, service.messages + "rewrite_console", new Object[0]));
            return;
        }
        Player player = (Player)sender;
        TextComponent line = new TextComponent();
        AccountSetup.append(line, said + " ");
        line.addExtra((BaseComponent)Chat.command("\u00a7e\u00a7l" + this.message((CommandSender)player, "cdisc.oauth_rewrite_button", new Object[0]), service.command + " --confirm-rewrite", "\u00a77" + this.message((CommandSender)player, "cdisc.oauth_rewrite_hover", new Object[0])));
        player.spigot().sendMessage((BaseComponent)line);
    }

    private void showCode(CommandSender sender, Service service, DeviceCode code) {
        int minutes = Math.max(1, code.expiresInSeconds() / 60);
        String format = service.messages + "code";
        if (!(sender instanceof Player)) {
            sender.sendMessage("\u00a7a" + this.message(sender, format, code.verificationUrl(), code.userCode(), minutes));
            if (service == Service.YOUTUBE) {
                sender.sendMessage("\u00a7e" + this.message(sender, "cdisc.oauth_spare", new Object[0]));
            }
            return;
        }
        Player player = (Player)sender;
        String text = this.message((CommandSender)player, format, String.valueOf('\u0001'), String.valueOf('\u0002'), minutes);
        player.spigot().sendMessage((BaseComponent)AccountSetup.compose(text, (BaseComponent)Chat.link("\u00a7b\u00a7n" + code.verificationUrl(), code.verificationUrl(), "\u00a77" + this.message((CommandSender)player, "cdisc.oauth_link_hover", new Object[0])), (BaseComponent)Chat.copyable("\u00a7e\u00a7l" + code.userCode(), code.userCode(), "\u00a77" + this.message((CommandSender)player, "cdisc.oauth_code_hover", new Object[0]))));
        player.sendMessage("\u00a77" + this.message((CommandSender)player, "cdisc.oauth_click_hint", new Object[0]));
        if (service == Service.YOUTUBE) {
            player.sendMessage("\u00a7e" + this.message((CommandSender)player, "cdisc.oauth_spare", new Object[0]));
        }
    }

    static String template(String format) {
        return String.format(format, String.valueOf('\u0001'), String.valueOf('\u0002'), 30);
    }

    static TextComponent compose(String text, BaseComponent link, BaseComponent code) {
        TextComponent line = new TextComponent();
        StringBuilder run = new StringBuilder();
        for (char c : text.toCharArray()) {
            if (c != '\u0001' && c != '\u0002') {
                run.append(c);
                continue;
            }
            AccountSetup.append(line, "\u00a7a" + String.valueOf(run));
            run.setLength(0);
            line.addExtra(c == '\u0001' ? link : code);
        }
        AccountSetup.append(line, "\u00a7a" + String.valueOf(run));
        return line;
    }

    private static void append(TextComponent line, String legacy) {
        if (legacy.length() <= 2) {
            return;
        }
        for (BaseComponent part : Chat.of(legacy)) {
            line.addExtra(part);
        }
    }

    private void reply(CommandSender sender, Runnable work) {
        if (sender instanceof Player) {
            Player player = (Player)sender;
            Tasks.entity((Plugin)this.plugin, (Entity)player, work);
        } else {
            Tasks.global((Plugin)this.plugin, work);
        }
    }

    private String message(CommandSender sender, String path, Object ... args) {
        Player p;
        return this.plugin.getMessageManager().get(sender instanceof Player ? (p = (Player)sender) : null, path, args);
    }

    static enum Service {
        YOUTUBE("cdisc.oauth_", "/cdisc admin oauth-setup"),
        YANDEX("cdisc.oauth_yandex_", "/cdisc admin oauth-setup yandex");

        final String messages;
        final String command;

        private Service(String messages, String command) {
            this.messages = messages;
            this.command = command;
        }
    }
}

