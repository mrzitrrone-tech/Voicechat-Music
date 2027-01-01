/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  de.maxhenkel.voicechat.api.ServerPlayer
 *  de.maxhenkel.voicechat.api.VoicechatConnection
 *  de.maxhenkel.voicechat.api.VoicechatServerApi
 *  de.maxhenkel.voicechat.api.audiochannel.AudioChannel
 *  de.maxhenkel.voicechat.api.audiochannel.EntityAudioChannel
 *  de.maxhenkel.voicechat.api.audiochannel.LocationalAudioChannel
 *  de.maxhenkel.voicechat.api.audiochannel.StaticAudioChannel
 *  de.maxhenkel.voicechat.api.opus.OpusEncoder
 *  de.maxhenkel.voicechat.api.opus.OpusEncoderMode
 *  org.bukkit.World
 *  org.bukkit.block.Block
 *  org.bukkit.entity.Entity
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.voice.simplevoicechat;

import de.maxhenkel.voicechat.api.ServerPlayer;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.audiochannel.AudioChannel;
import de.maxhenkel.voicechat.api.audiochannel.EntityAudioChannel;
import de.maxhenkel.voicechat.api.audiochannel.LocationalAudioChannel;
import de.maxhenkel.voicechat.api.audiochannel.StaticAudioChannel;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoderMode;
import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.speaker.SpeakerSettings;
import dev.valkdz.cdisc.util.Tasks;
import dev.valkdz.cdisc.voice.PcmShaper;
import dev.valkdz.cdisc.voice.VoiceBackend;
import dev.valkdz.cdisc.voice.VoiceSession;
import dev.valkdz.cdisc.voice.simplevoicechat.ForgeVoicechat;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

public class SimpleVoiceChatBackend
implements VoiceBackend {
    private final VoicechatServerApi api;
    private final String categoryId;
    private final boolean mod;

    public SimpleVoiceChatBackend(VoicechatServerApi api, String categoryId, boolean mod) {
        this.mod = mod;
        this.api = api;
        this.categoryId = categoryId;
    }

    @Override
    public String name() {
        return "Simple Voice Chat";
    }

    @Override
    public boolean wantsPcm() {
        return true;
    }

    @Override
    public boolean serves(UUID player) {
        try {
            VoicechatConnection connection = this.api.getConnectionOf(player);
            return connection != null && connection.isInstalled() && connection.isConnected() && !connection.isDisabled();
        }
        catch (Exception e) {
            return false;
        }
    }

    @Override
    public VoiceSession createSession(Block block, World world, float distance) {
        LocationalAudioChannel channel = this.api.createLocationalAudioChannel(UUID.randomUUID(), this.api.fromServerLevel(this.mod ? ForgeVoicechat.handleOf(world) : world), this.api.createPosition((double)block.getX() + 0.5, (double)block.getY() + 0.5, (double)block.getZ() + 0.5));
        if (channel == null) {
            return null;
        }
        if (this.categoryId != null && !this.categoryId.isEmpty()) {
            channel.setCategory(this.categoryId);
        }
        channel.setDistance(distance);
        return new LocationalSession(this.api, this.categoryId, channel);
    }

    @Override
    public VoiceSession createEntitySession(Entity anchor, float distance) {
        EntityAudioChannel channel = this.api.createEntityAudioChannel(UUID.randomUUID(), this.api.fromEntity(this.mod ? ForgeVoicechat.handleOf(anchor) : anchor));
        if (channel == null) {
            return null;
        }
        if (this.categoryId != null && !this.categoryId.isEmpty()) {
            channel.setCategory(this.categoryId);
        }
        channel.setDistance(distance);
        return new EntitySession(this.api, this.categoryId, channel);
    }

    private static final class LocationalSession
    extends ChannelSession {
        private final LocationalAudioChannel channel;

        LocationalSession(VoicechatServerApi api, String categoryId, LocationalAudioChannel channel) {
            super(api, categoryId, (AudioChannel)channel);
            this.channel = channel;
        }

        @Override
        public void setDistance(float distance) {
            this.channel.setDistance(distance);
        }
    }

    private static final class EntitySession
    extends ChannelSession {
        private final EntityAudioChannel channel;

        EntitySession(VoicechatServerApi api, String categoryId, EntityAudioChannel channel) {
            super(api, categoryId, (AudioChannel)channel);
            this.channel = channel;
        }

        @Override
        public void setDistance(float distance) {
            this.channel.setDistance(distance);
        }
    }

    private static abstract class ChannelSession
    implements VoiceSession {
        private static final long HANDOFF_OVERLAP_TICKS = 2L;
        private static final int HANDOFF_FRAMES = 3;
        private static final int HANDOFF_TIMEOUT_TICKS = 40;
        private static final Predicate<ServerPlayer> NO_FILTER = player -> true;
        protected final VoicechatServerApi api;
        protected final String categoryId;
        private final AudioChannel channel;
        private volatile StaticAudioChannel privateChannel;
        private volatile UUID privateListener;
        private volatile int privateFrames;
        private volatile UUID filteredCarrier;
        private volatile Set<UUID> excluded = Set.of();
        private volatile Set<UUID> silenced = Set.of();
        private volatile StaticAudioChannel lingeringChannel;
        private volatile Tasks.Handle handoff;
        private volatile boolean closed;
        private final Object encoderLock = new Object();
        private OpusEncoder encoder;
        private OpusEncoder directEncoder;
        private volatile int directVolume = -1;
        private boolean loggedEncodeError;
        private volatile SpeakerSettings settings = SpeakerSettings.DEFAULT;

        ChannelSession(VoicechatServerApi api, String categoryId, AudioChannel channel) {
            this.api = api;
            this.categoryId = categoryId;
            this.channel = channel;
            this.encoder = ChannelSession.openEncoder(api);
        }

        private static OpusEncoder openEncoder(VoicechatServerApi api) {
            try {
                return api.createEncoder(OpusEncoderMode.AUDIO);
            }
            catch (Exception | LinkageError throwable) {
                try {
                    return api.createEncoder();
                }
                catch (Exception e) {
                    Main.getInstance().getLogger().severe("[CDisc] Could not create an Opus encoder for a jukebox channel: " + String.valueOf(e));
                    return null;
                }
            }
        }

        @Override
        public void sendFrame(byte[] pcm) {
            StaticAudioChannel lingering;
            StaticAudioChannel priv;
            byte[] carriers;
            if (this.closed) {
                return;
            }
            SpeakerSettings current = this.settings;
            if (current.isMuted()) {
                return;
            }
            byte[] opus = this.encode(pcm, current);
            if (opus == null) {
                return;
            }
            this.channel.send(opus);
            int own = this.directVolume;
            byte[] byArray = carriers = own < 0 || own == current.volume() ? opus : this.encodeDirect(pcm, current, own);
            if (carriers == null) {
                carriers = opus;
            }
            if ((priv = this.privateChannel) != null && !priv.isClosed()) {
                priv.send(carriers);
                ++this.privateFrames;
            }
            if ((lingering = this.lingeringChannel) != null && !lingering.isClosed()) {
                lingering.send(carriers);
            }
        }

        /*
         * WARNING - Removed try catching itself - possible behaviour change.
         */
        private byte[] encodeDirect(byte[] pcm, SpeakerSettings current, int volume) {
            SpeakerSettings.Channel wanted = current.channel() == SpeakerSettings.Channel.STEREO ? SpeakerSettings.Channel.MONO : current.channel();
            short[] samples = PcmShaper.toSamples(pcm, wanted, volume);
            Object object = this.encoderLock;
            synchronized (object) {
                if (this.directEncoder == null || this.directEncoder.isClosed()) {
                    this.directEncoder = ChannelSession.openEncoder(this.api);
                }
                if (this.directEncoder == null) {
                    return null;
                }
                try {
                    return this.directEncoder.encode(samples);
                }
                catch (Exception e) {
                    return null;
                }
            }
        }

        /*
         * WARNING - Removed try catching itself - possible behaviour change.
         */
        private byte[] encode(byte[] pcm, SpeakerSettings current) {
            SpeakerSettings.Channel wanted = current.channel() == SpeakerSettings.Channel.STEREO ? SpeakerSettings.Channel.MONO : current.channel();
            short[] samples = PcmShaper.toSamples(pcm, wanted, current.volume());
            Object object = this.encoderLock;
            synchronized (object) {
                if (this.encoder == null || this.encoder.isClosed()) {
                    return null;
                }
                try {
                    return this.encoder.encode(samples);
                }
                catch (Exception e) {
                    if (!this.loggedEncodeError) {
                        this.loggedEncodeError = true;
                        Main.getInstance().getLogger().severe("[CDisc] Simple Voice Chat failed to encode a jukebox frame (bytes=" + pcm.length + "): " + String.valueOf(e));
                    }
                    return null;
                }
            }
        }

        @Override
        public void applySpeakerSettings(SpeakerSettings settings) {
            if (settings != null) {
                this.settings = settings;
            }
        }

        @Override
        public boolean isClosed() {
            return this.channel.isClosed();
        }

        /*
         * WARNING - Removed try catching itself - possible behaviour change.
         */
        @Override
        public void close() {
            this.closed = true;
            this.cancelHandoff();
            ChannelSession.releaseTargets(this.privateChannel);
            ChannelSession.releaseTargets(this.lingeringChannel);
            this.privateChannel = null;
            this.lingeringChannel = null;
            this.privateListener = null;
            Object object = this.encoderLock;
            synchronized (object) {
                OpusEncoder open = this.encoder;
                this.encoder = null;
                if (open != null && !open.isClosed()) {
                    try {
                        open.close();
                    }
                    catch (Exception exception) {
                        // empty catch block
                    }
                }
                OpusEncoder direct = this.directEncoder;
                this.directEncoder = null;
                if (direct != null && !direct.isClosed()) {
                    try {
                        direct.close();
                    }
                    catch (Exception exception) {
                        // empty catch block
                    }
                }
            }
        }

        @Override
        public void setDirectVolume(int volume) {
            this.directVolume = volume;
        }

        @Override
        public void setPrivateListener(UUID listener) {
            if (this.closed) {
                return;
            }
            if (Objects.equals(listener, this.privateListener)) {
                return;
            }
            if (listener == null) {
                this.filteredCarrier = null;
                this.applyFilters();
                this.stopPrivateAfter(2L);
                return;
            }
            this.stopPrivate();
            if (this.excluded.contains(listener)) {
                return;
            }
            VoicechatConnection connection = this.connectionOf(listener);
            if (connection == null || !connection.isConnected()) {
                ChannelSession.warn("no Simple Voice Chat connection for " + String.valueOf(listener) + "; carried jukebox stays on the positional channel");
                return;
            }
            StaticAudioChannel priv = this.openStaticChannel(connection);
            if (priv == null) {
                ChannelSession.warn("Simple Voice Chat returned no static channel; carried jukebox stays on the positional channel");
                return;
            }
            this.privateListener = listener;
            this.privateChannel = priv;
            this.privateFrames = 0;
            this.scheduleHandoff(listener);
        }

        private StaticAudioChannel openStaticChannel(VoicechatConnection connection) {
            StaticAudioChannel priv = null;
            try {
                priv = this.api.createStaticAudioChannel(UUID.randomUUID());
                if (priv != null) {
                    priv.addTarget(connection);
                }
            }
            catch (Exception e) {
                priv = null;
            }
            if (priv == null) {
                ServerPlayer player = connection.getPlayer();
                if (player == null) {
                    return null;
                }
                priv = this.api.createStaticAudioChannel(UUID.randomUUID(), player.getServerLevel(), connection);
            }
            if (priv == null) {
                return null;
            }
            if (this.categoryId != null && !this.categoryId.isEmpty()) {
                priv.setCategory(this.categoryId);
            }
            priv.setBypassGroupIsolation(true);
            return priv;
        }

        private void scheduleHandoff(UUID listener) {
            this.cancelHandoff();
            Tasks.Handle[] watch = new Tasks.Handle[1];
            int[] waited = new int[]{0};
            watch[0] = Tasks.globalTimer((Plugin)Main.getInstance(), () -> {
                boolean live;
                if (this.closed || !Objects.equals(listener, this.privateListener)) {
                    watch[0].cancel();
                    return;
                }
                boolean bl = live = this.privateFrames >= 3;
                if (!live && waited[0] < 40) {
                    waited[0] = waited[0] + 1;
                    return;
                }
                this.filteredCarrier = listener;
                this.applyFilters();
                watch[0].cancel();
                if (!live) {
                    ChannelSession.warn("static feed for " + String.valueOf(listener) + " never started; handing over anyway, audio may drop out");
                }
            }, 1L, 1L);
            this.handoff = watch[0];
        }

        private void stopPrivateAfter(long ticks) {
            this.cancelHandoff();
            StaticAudioChannel outgoing = this.privateChannel;
            this.privateChannel = null;
            this.privateListener = null;
            this.privateFrames = 0;
            ChannelSession.releaseTargets(this.lingeringChannel);
            this.lingeringChannel = outgoing;
            if (outgoing == null) {
                return;
            }
            Tasks.globalLater((Plugin)Main.getInstance(), () -> {
                if (this.lingeringChannel == outgoing) {
                    this.lingeringChannel = null;
                }
                ChannelSession.releaseTargets(outgoing);
            }, ticks);
        }

        private void stopPrivate() {
            this.cancelHandoff();
            ChannelSession.releaseTargets(this.privateChannel);
            this.privateChannel = null;
            this.privateListener = null;
            this.privateFrames = 0;
            if (this.filteredCarrier != null) {
                this.filteredCarrier = null;
                this.applyFilters();
            }
        }

        private void cancelHandoff() {
            Tasks.Handle task = this.handoff;
            this.handoff = null;
            if (task != null) {
                task.cancel();
            }
        }

        @Override
        public void setSilencedListeners(Set<UUID> silenced) {
            this.silenced = silenced == null || silenced.isEmpty() ? Set.of() : Set.copyOf(silenced);
            this.applyFilters();
        }

        @Override
        public void setExcludedListeners(Set<UUID> excluded) {
            this.excluded = excluded == null || excluded.isEmpty() ? Set.of() : Set.copyOf(excluded);
            this.applyFilters();
        }

        private static Set<UUID> union(Set<UUID> a, Set<UUID> b) {
            if (a.isEmpty()) {
                return b;
            }
            HashSet<UUID> all = new HashSet<UUID>(a);
            all.addAll(b);
            return all;
        }

        private void applyFilters() {
            UUID carrier = this.filteredCarrier;
            Set<UUID> skip = this.silenced.isEmpty() ? this.excluded : ChannelSession.union(this.excluded, this.silenced);
            Predicate<ServerPlayer> filter = carrier == null && skip.isEmpty() ? NO_FILTER : player -> {
                UUID id = ChannelSession.uuidOf(player);
                if (id == null) {
                    return true;
                }
                return !id.equals(carrier) && !skip.contains(id);
            };
            try {
                this.channel.setFilter(filter);
            }
            catch (Exception e) {
                ChannelSession.warn("failed to set channel filter: " + String.valueOf(e));
            }
        }

        private static void releaseTargets(StaticAudioChannel channel) {
            if (channel == null) {
                return;
            }
            try {
                channel.clearTargets();
            }
            catch (Exception e) {
                ChannelSession.warn("failed to clear static channel targets: " + String.valueOf(e));
            }
        }

        private VoicechatConnection connectionOf(UUID listener) {
            try {
                return this.api.getConnectionOf(listener);
            }
            catch (Exception e) {
                return null;
            }
        }

        private static UUID uuidOf(ServerPlayer player) {
            try {
                return player.getUuid();
            }
            catch (Exception e) {
                return null;
            }
        }

        private static void warn(String message) {
            Main.getInstance().getLogger().warning(message);
        }
    }
}

