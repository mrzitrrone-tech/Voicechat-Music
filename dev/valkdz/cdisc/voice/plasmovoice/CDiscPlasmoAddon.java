/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  su.plo.voice.api.addon.AddonInitializer
 *  su.plo.voice.api.addon.InjectPlasmoVoice
 *  su.plo.voice.api.addon.annotation.Addon
 *  su.plo.voice.api.server.PlasmoVoiceServer
 *  su.plo.voice.api.server.audio.line.ServerSourceLine
 */
package dev.valkdz.cdisc.voice.plasmovoice;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.config.Config;
import java.io.IOException;
import java.io.InputStream;
import java.util.logging.Level;
import java.util.logging.Logger;
import su.plo.voice.api.addon.AddonInitializer;
import su.plo.voice.api.addon.InjectPlasmoVoice;
import su.plo.voice.api.addon.annotation.Addon;
import su.plo.voice.api.server.PlasmoVoiceServer;
import su.plo.voice.api.server.audio.line.ServerSourceLine;

@Addon(id="cdisc-music", name="CDisc Music", version="1.0.0", authors={"valkdz"})
public final class CDiscPlasmoAddon
implements AddonInitializer {
    @InjectPlasmoVoice
    private PlasmoVoiceServer voiceServer;
    private final Main plugin;
    private ServerSourceLine sourceLine;
    private final String lineName;

    public CDiscPlasmoAddon(String lineName, Main plugin) {
        this.lineName = lineName;
        this.plugin = plugin;
    }

    public void onAddonInitialize() {
        Config config = this.plugin.cdiscConfig();
        try (InputStream icon = this.getClass().getClassLoader().getResourceAsStream("cdisc_icon.png");){
            if (icon != null) {
                this.sourceLine = (ServerSourceLine)this.voiceServer.getSourceLineManager().createBuilder((Object)this, this.lineName, config.getPlasmoSourcelineName(), icon, 10).build();
            } else {
                Logger.getLogger("CDisc").warning("cdisc_icon.png not found on classpath, falling back to vanilla music disc icon");
                this.sourceLine = (ServerSourceLine)this.voiceServer.getSourceLineManager().createBuilder((Object)this, this.lineName, "cdisc.music.sourceline", "minecraft:textures/item/music_disc_13.png", 10).build();
            }
        }
        catch (IOException e) {
            Logger.getLogger("CDisc").log(Level.WARNING, "Failed to load cdisc_icon.png for the Plasmo Voice source line", e);
        }
    }

    public PlasmoVoiceServer getVoiceServer() {
        return this.voiceServer;
    }

    public ServerSourceLine getSourceLine() {
        return this.sourceLine;
    }
}

