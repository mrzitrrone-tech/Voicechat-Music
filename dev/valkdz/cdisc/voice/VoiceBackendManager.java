/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.voice;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.voice.MultiVoiceBackend;
import dev.valkdz.cdisc.voice.VoiceBackend;
import dev.valkdz.cdisc.voice.plasmovoice.PlasmoVoiceActivator;
import dev.valkdz.cdisc.voice.simplevoicechat.SimpleVoiceChatActivator;
import dev.valkdz.cdisc.voice.simplevoicechat.SimpleVoiceChatPresence;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

public class VoiceBackendManager {
    private static final String SVC_PLUGIN_NAME = "voicechat";
    private final Main plugin;
    private VoiceBackend backend;
    private MultiVoiceBackend multi;
    private String mode = "none";

    public VoiceBackendManager(Main plugin) {
        this.plugin = plugin;
    }

    public boolean setup() {
        boolean plasmoInstalled;
        String configured = this.plugin.cdiscConfig().getVoiceBackend();
        boolean svcInstalled = this.isPluginPresent(SVC_PLUGIN_NAME) || SimpleVoiceChatPresence.installed();
        boolean bl = plasmoInstalled = this.plugin.getPlasmoAddon() != null;
        if (!svcInstalled && !plasmoInstalled) {
            this.plugin.getLogger().severe("Neither Simple Voice Chat nor Plasmo Voice is installed.");
            this.plugin.getLogger().severe("CDisc Music requires one of them to broadcast jukebox audio. Disabling.");
            this.plugin.disablePlugin();
            return false;
        }
        String chosen = configured;
        if (chosen.equals("auto")) {
            chosen = svcInstalled && plasmoInstalled ? "multi" : (svcInstalled ? "simplevoicechat" : "plasmovoice");
        }
        switch (chosen) {
            case "simplevoicechat": {
                if (!svcInstalled) {
                    this.plugin.getLogger().severe("config.yml requests 'simplevoicechat', but it is not installed. Disabling.");
                    this.plugin.disablePlugin();
                    return false;
                }
                this.mode = "simplevoicechat";
                SimpleVoiceChatActivator.register(this.plugin);
                return true;
            }
            case "plasmovoice": {
                if (!plasmoInstalled) {
                    this.plugin.getLogger().severe("config.yml requests 'plasmovoice', but it is not installed. Disabling.");
                    this.plugin.disablePlugin();
                    return false;
                }
                VoiceBackend plasmo = this.createPlasmo();
                if (plasmo == null) {
                    this.plugin.disablePlugin();
                    return false;
                }
                this.mode = "plasmovoice";
                this.backend = plasmo;
                this.plugin.getLogger().info("CDisc Music is broadcasting through Plasmo Voice.");
                return true;
            }
            case "multi": 
            case "all": 
            case "both": {
                MultiVoiceBackend composite;
                if (!svcInstalled && !plasmoInstalled) {
                    this.plugin.getLogger().severe("config.yml requests 'multi', but no voice plugin is installed. Disabling.");
                    this.plugin.disablePlugin();
                    return false;
                }
                this.multi = composite = new MultiVoiceBackend(new VoiceBackend[0]);
                this.backend = composite;
                this.mode = "multi";
                if (plasmoInstalled) {
                    VoiceBackend plasmo = this.createPlasmo();
                    if (plasmo == null && !svcInstalled) {
                        this.plugin.disablePlugin();
                        return false;
                    }
                    composite.addBackend(plasmo);
                }
                if (svcInstalled) {
                    SimpleVoiceChatActivator.register(this.plugin);
                }
                composite.startListenerAssignment((Plugin)this.plugin);
                this.plugin.getLogger().info("CDisc Music is broadcasting through every installed voice plugin, so clients of either mod can hear it. Set 'voice-backend' in config.yml to 'simplevoicechat' or 'plasmovoice' to use just one.");
                return true;
            }
        }
        this.plugin.getLogger().severe("Unknown voice-backend '" + configured + "' in config.yml. Expected 'auto', 'multi', 'simplevoicechat', or 'plasmovoice'. Disabling.");
        this.plugin.disablePlugin();
        return false;
    }

    private VoiceBackend createPlasmo() {
        try {
            return PlasmoVoiceActivator.createBackend(this.plugin);
        }
        catch (Throwable t) {
            this.plugin.getLogger().severe("Plasmo Voice is installed, but failed to initialize properly (it may not support this server build). CDisc Music cannot broadcast audio through it. Error: " + String.valueOf(t));
            return null;
        }
    }

    public void activateSimpleVoiceChat(Object api, String categoryId) {
        VoiceBackend svc = SimpleVoiceChatActivator.createBackend(api, categoryId);
        if (this.multi != null) {
            this.multi.addBackend(svc);
            this.plugin.getLogger().info("Simple Voice Chat has joined the broadcast.");
            return;
        }
        this.backend = svc;
        this.plugin.getLogger().info("CDisc Music is broadcasting through Simple Voice Chat.");
    }

    public VoiceBackend getBackend() {
        return this.backend;
    }

    public String getMode() {
        return this.mode;
    }

    private boolean isPluginPresent(String name) {
        Plugin p = Bukkit.getPluginManager().getPlugin(name);
        return p != null && p.isEnabled();
    }
}

