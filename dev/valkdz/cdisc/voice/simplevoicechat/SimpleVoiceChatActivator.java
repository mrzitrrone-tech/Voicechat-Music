/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  de.maxhenkel.voicechat.api.BukkitVoicechatService
 *  de.maxhenkel.voicechat.api.VoicechatPlugin
 *  de.maxhenkel.voicechat.api.VoicechatServerApi
 *  org.bukkit.Bukkit
 */
package dev.valkdz.cdisc.voice.simplevoicechat;

import de.maxhenkel.voicechat.api.BukkitVoicechatService;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.voice.VoiceBackend;
import dev.valkdz.cdisc.voice.simplevoicechat.ForgeVoicechat;
import dev.valkdz.cdisc.voice.simplevoicechat.SimpleVoiceChatBackend;
import dev.valkdz.cdisc.voice.simplevoicechat.VoicechatPluginCDisc;
import java.util.logging.Level;
import org.bukkit.Bukkit;

public final class SimpleVoiceChatActivator {
    private static volatile boolean forge;

    private SimpleVoiceChatActivator() {
    }

    public static void register(Main plugin) {
        if (Bukkit.getPluginManager().getPlugin("voicechat") == null) {
            SimpleVoiceChatActivator.registerWithMod(plugin);
            return;
        }
        forge = false;
        BukkitVoicechatService service = (BukkitVoicechatService)Bukkit.getServicesManager().load(BukkitVoicechatService.class);
        if (service == null) {
            plugin.getLogger().warning("Simple Voice Chat is installed, but no service was found!");
            return;
        }
        service.registerPlugin((VoicechatPlugin)new VoicechatPluginCDisc(plugin));
    }

    private static void registerWithMod(Main plugin) {
        forge = true;
        try {
            ForgeVoicechat.join(new VoicechatPluginCDisc(plugin));
            plugin.getLogger().info("Simple Voice Chat runs here as a mod; CDisc joined it directly.");
        }
        catch (LinkageError | ReflectiveOperationException | RuntimeException e) {
            plugin.getLogger().log(Level.SEVERE, "Simple Voice Chat is installed as a mod, but CDisc could not join it. Put its Bukkit/Paper build in plugins/ instead.", e);
        }
    }

    public static VoiceBackend createBackend(Object api, String categoryId) {
        return new SimpleVoiceChatBackend((VoicechatServerApi)api, categoryId, forge);
    }
}

