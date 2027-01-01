/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  de.maxhenkel.voicechat.api.VoicechatApi
 *  de.maxhenkel.voicechat.api.VoicechatPlugin
 *  de.maxhenkel.voicechat.api.VoicechatServerApi
 *  de.maxhenkel.voicechat.api.VolumeCategory
 *  de.maxhenkel.voicechat.api.events.EventRegistration
 *  de.maxhenkel.voicechat.api.events.MicrophonePacketEvent
 *  de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent
 */
package dev.valkdz.cdisc.voice.simplevoicechat;

import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.VolumeCategory;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.voice.simplevoicechat.SvcMicrophoneTap;
import java.awt.image.BufferedImage;
import java.net.URL;
import java.util.Enumeration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import javax.imageio.ImageIO;
import org.jetbrains.annotations.Nullable;

public class VoicechatPluginCDisc
implements VoicechatPlugin {
    private final Main plugin;
    private final AtomicBoolean ready = new AtomicBoolean();

    public VoicechatPluginCDisc(Main plugin) {
        this.plugin = plugin;
    }

    public String getPluginId() {
        return "cdisc";
    }

    public void initialize(VoicechatApi api) {
    }

    public void registerEvents(EventRegistration registration) {
        SvcMicrophoneTap tap = new SvcMicrophoneTap(this.plugin);
        registration.registerEvent(MicrophonePacketEvent.class, tap::onMicrophone, -1000);
        registration.registerEvent(VoicechatServerStartedEvent.class, event -> this.started(event.getVoicechat()));
    }

    void started(VoicechatServerApi api) {
        if (!this.ready.compareAndSet(false, true)) {
            return;
        }
        VolumeCategory category = api.volumeCategoryBuilder().setId(this.plugin.cdiscConfig().getSvcCategoryId()).setName(this.plugin.cdiscConfig().getSvcCategoryName()).setDescription(this.plugin.cdiscConfig().getSvcCategoryDescription()).setIcon(this.getIcon()).build();
        api.registerVolumeCategory(category);
        this.plugin.onSimpleVoiceChatReady(api);
    }

    private int[] @Nullable [] getIcon() {
        try {
            Enumeration<URL> resources = VoicechatPluginCDisc.class.getClassLoader().getResources("cdisc_icon.png");
            while (resources.hasMoreElements()) {
                BufferedImage bufferedImage = ImageIO.read(resources.nextElement().openStream());
                if (bufferedImage.getWidth() != 16 || bufferedImage.getHeight() != 16) continue;
                int[][] image = new int[16][16];
                for (int x = 0; x < bufferedImage.getWidth(); ++x) {
                    for (int y = 0; y < bufferedImage.getHeight(); ++y) {
                        image[x][y] = bufferedImage.getRGB(x, y);
                    }
                }
                return image;
            }
        }
        catch (Exception e) {
            this.plugin.getLogger().log(Level.WARNING, "Couldn't read the voice chat category icon", e);
        }
        return null;
    }
}

