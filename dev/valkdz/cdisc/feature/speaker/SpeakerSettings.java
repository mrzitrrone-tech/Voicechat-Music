/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.NamespacedKey
 *  org.bukkit.block.Block
 *  org.bukkit.block.BlockState
 *  org.bukkit.block.TileState
 *  org.bukkit.persistence.PersistentDataContainer
 *  org.bukkit.persistence.PersistentDataType
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.feature.speaker;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.jukebox.JukeboxListener;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.TileState;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

public record SpeakerSettings(String tag, Channel channel, int volume, boolean particles) {
    public static final int MUTED = 0;
    public static final int MIN_VOLUME = 0;
    public static final int MAX_VOLUME = 100;
    public static final int VOLUME_STEP = 10;
    public static final SpeakerSettings DEFAULT = new SpeakerSettings(null, Channel.STEREO, 100, false);
    private static final NamespacedKey TAG_KEY = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_speaker_tag");
    private static final NamespacedKey CHANNEL_KEY = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_speaker_channel");
    private static final NamespacedKey VOLUME_KEY = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_speaker_volume");
    private static final NamespacedKey PARTICLES_KEY = new NamespacedKey((Plugin)Main.getInstance(), "cdisc_speaker_particles");
    public static final int MAX_TAG_LENGTH = 24;
    private static final Map<Block, SpeakerSettings> lastKnown = new ConcurrentHashMap<Block, SpeakerSettings>();

    public SpeakerSettings withTag(String tag) {
        return new SpeakerSettings(tag, this.channel, this.volume, this.particles);
    }

    public SpeakerSettings withChannel(Channel channel) {
        return new SpeakerSettings(this.tag, channel, this.volume, this.particles);
    }

    public SpeakerSettings withVolume(int volume) {
        return new SpeakerSettings(this.tag, this.channel, SpeakerSettings.clampVolume(volume), this.particles);
    }

    public SpeakerSettings withParticles(boolean particles) {
        return new SpeakerSettings(this.tag, this.channel, this.volume, particles);
    }

    public SpeakerSettings louder() {
        return this.withVolume(SpeakerSettings.clampVolume(this.volume + 10));
    }

    public SpeakerSettings quieter() {
        return this.withVolume(SpeakerSettings.clampVolume(this.volume - 10));
    }

    public boolean isMuted() {
        return this.volume <= 0;
    }

    public static void flush(Block block) {
        SpeakerSettings remembered = lastKnown.get(block);
        if (remembered != null) {
            SpeakerSettings.store(block, remembered);
        }
    }

    public static void forget(Block block) {
        lastKnown.remove(block);
    }

    public static int clampVolume(int volume) {
        return Math.max(0, Math.min(100, volume));
    }

    public boolean isDefault() {
        return (this.tag == null || this.tag.isEmpty()) && this.channel == Channel.STEREO && this.volume == 100 && !this.particles;
    }

    public static SpeakerSettings of(Block block) {
        SpeakerSettings remembered = lastKnown.get(block);
        if (remembered != null) {
            return remembered;
        }
        BlockState blockState = block.getState();
        if (!(blockState instanceof TileState)) {
            return DEFAULT;
        }
        TileState state = (TileState)blockState;
        PersistentDataContainer pdc = state.getPersistentDataContainer();
        String tag = (String)pdc.get(TAG_KEY, PersistentDataType.STRING);
        Channel channel = Channel.parse((String)pdc.get(CHANNEL_KEY, PersistentDataType.STRING), Channel.STEREO);
        Integer volume = (Integer)pdc.get(VOLUME_KEY, PersistentDataType.INTEGER);
        Byte particles = (Byte)pdc.get(PARTICLES_KEY, PersistentDataType.BYTE);
        SpeakerSettings read = new SpeakerSettings(tag, channel, volume == null ? 100 : SpeakerSettings.clampVolume(volume), particles != null && particles != 0);
        lastKnown.put(block, read);
        return read;
    }

    public static void store(Block block, SpeakerSettings settings) {
        lastKnown.put(block, settings);
        BlockState blockState = block.getState();
        if (!(blockState instanceof TileState)) {
            return;
        }
        TileState state = (TileState)blockState;
        PersistentDataContainer pdc = state.getPersistentDataContainer();
        if (settings.tag == null || settings.tag.isEmpty()) {
            pdc.remove(TAG_KEY);
        } else {
            pdc.set(TAG_KEY, PersistentDataType.STRING, (Object)settings.tag);
        }
        pdc.set(CHANNEL_KEY, PersistentDataType.STRING, (Object)settings.channel.name());
        pdc.set(VOLUME_KEY, PersistentDataType.INTEGER, (Object)settings.volume);
        pdc.set(PARTICLES_KEY, PersistentDataType.BYTE, (Object)((byte)(settings.particles ? 1 : 0)));
        JukeboxListener.updateQuietly((BlockState)state);
    }

    public static enum Channel {
        STEREO(true),
        MONO(false),
        LEFT(false),
        RIGHT(false);

        private final boolean stereo;

        private Channel(boolean stereo) {
            this.stereo = stereo;
        }

        public boolean isStereo() {
            return this.stereo;
        }

        public String key() {
            return this.name().toLowerCase(Locale.ROOT);
        }

        public Channel next() {
            Channel[] all = Channel.values();
            return all[(this.ordinal() + 1) % all.length];
        }

        public static Channel parse(String raw, Channel fallback) {
            if (raw == null) {
                return fallback;
            }
            try {
                return Channel.valueOf(raw.toUpperCase(Locale.ROOT));
            }
            catch (IllegalArgumentException e) {
                return fallback;
            }
        }
    }
}

