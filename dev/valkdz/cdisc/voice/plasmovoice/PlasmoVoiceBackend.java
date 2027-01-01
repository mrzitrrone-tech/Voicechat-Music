/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.World
 *  org.bukkit.block.Block
 *  org.bukkit.entity.Entity
 *  org.bukkit.plugin.Plugin
 *  su.plo.slib.api.server.entity.McServerEntity
 *  su.plo.slib.api.server.position.ServerPos3d
 *  su.plo.slib.api.server.world.McServerWorld
 *  su.plo.voice.api.server.PlasmoVoiceServer
 *  su.plo.voice.api.server.audio.line.ServerSourceLine
 *  su.plo.voice.api.server.audio.provider.AudioFrameProvider
 *  su.plo.voice.api.server.audio.source.AudioSender
 *  su.plo.voice.api.server.audio.source.ServerDirectSource
 *  su.plo.voice.api.server.audio.source.ServerEntitySource
 *  su.plo.voice.api.server.audio.source.ServerProximitySource
 *  su.plo.voice.api.server.audio.source.ServerStaticSource
 *  su.plo.voice.api.server.player.VoicePlayer
 */
package dev.valkdz.cdisc.voice.plasmovoice;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.speaker.SpeakerSettings;
import dev.valkdz.cdisc.util.Tasks;
import dev.valkdz.cdisc.voice.VoiceBackend;
import dev.valkdz.cdisc.voice.VoiceSession;
import dev.valkdz.cdisc.voice.plasmovoice.CDiscPlasmoAddon;
import dev.valkdz.cdisc.voice.plasmovoice.PcmQueueFrameProvider;
import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import su.plo.slib.api.server.entity.McServerEntity;
import su.plo.slib.api.server.position.ServerPos3d;
import su.plo.slib.api.server.world.McServerWorld;
import su.plo.voice.api.server.PlasmoVoiceServer;
import su.plo.voice.api.server.audio.line.ServerSourceLine;
import su.plo.voice.api.server.audio.provider.AudioFrameProvider;
import su.plo.voice.api.server.audio.source.AudioSender;
import su.plo.voice.api.server.audio.source.ServerDirectSource;
import su.plo.voice.api.server.audio.source.ServerEntitySource;
import su.plo.voice.api.server.audio.source.ServerProximitySource;
import su.plo.voice.api.server.audio.source.ServerStaticSource;
import su.plo.voice.api.server.player.VoicePlayer;

public class PlasmoVoiceBackend
implements VoiceBackend {
    private final CDiscPlasmoAddon addon;

    public PlasmoVoiceBackend(CDiscPlasmoAddon addon) {
        this.addon = addon;
    }

    @Override
    public String name() {
        return "Plasmo Voice";
    }

    @Override
    public boolean wantsPcm() {
        return true;
    }

    @Override
    public boolean serves(UUID player) {
        try {
            PlasmoVoiceServer voiceServer = this.addon.getVoiceServer();
            if (voiceServer == null) {
                return false;
            }
            return voiceServer.getPlayerManager().getPlayerById(player).filter(VoicePlayer::hasVoiceChat).filter(voicePlayer -> !voicePlayer.isVoiceDisabled()).isPresent();
        }
        catch (Exception e) {
            return false;
        }
    }

    @Override
    public VoiceSession createSession(Block block, World world, float distance) {
        PlasmoVoiceServer voiceServer = this.addon.getVoiceServer();
        ServerSourceLine sourceLine = this.addon.getSourceLine();
        if (voiceServer == null || sourceLine == null) {
            return null;
        }
        Optional<McServerWorld> mcWorld = voiceServer.getMinecraftServer().getWorlds().stream().filter(w -> w.getName().equals(world.getName())).findAny();
        if (mcWorld.isEmpty()) {
            return null;
        }
        ServerPos3d position = new ServerPos3d(mcWorld.get(), (double)block.getX() + 0.5, (double)block.getY() + 0.5, (double)block.getZ() + 0.5);
        ServerStaticSource source = sourceLine.createStaticSource(position, true);
        if (source == null) {
            return null;
        }
        return this.startSender(voiceServer, sourceLine, (ServerProximitySource<?>)source, distance, false);
    }

    @Override
    public VoiceSession createEntitySession(Entity anchor, float distance) {
        return this.entitySession(anchor, distance, false);
    }

    @Override
    public VoiceSession createSyncedEntitySession(Entity anchor, float distance) {
        return this.entitySession(anchor, distance, true);
    }

    private VoiceSession entitySession(Entity anchor, float distance, boolean synced) {
        PlasmoVoiceServer voiceServer = this.addon.getVoiceServer();
        ServerSourceLine sourceLine = this.addon.getSourceLine();
        if (voiceServer == null || sourceLine == null) {
            return null;
        }
        McServerEntity entity = voiceServer.getMinecraftServer().getEntityByInstance((Object)anchor);
        if (entity == null) {
            return null;
        }
        ServerEntitySource source = sourceLine.createEntitySource(entity, true);
        if (source == null) {
            return null;
        }
        return this.startSender(voiceServer, sourceLine, (ServerProximitySource<?>)source, distance, synced);
    }

    private VoiceSession startSender(PlasmoVoiceServer voiceServer, ServerSourceLine sourceLine, ServerProximitySource<?> source, float distance, boolean synced) {
        Session session = new Session(voiceServer, sourceLine, source, distance, synced);
        session.startProximity();
        return session;
    }

    private static class Session
    implements VoiceSession {
        private static final long HANDOFF_OVERLAP_TICKS = 2L;
        private static final int HANDOFF_SETTLE_TICKS = 2;
        private static final int HANDOFF_TIMEOUT_TICKS = 40;
        private static final long SEQUENCE_HANDOVER_GAP = 50L;
        private final PlasmoVoiceServer voiceServer;
        private final ServerSourceLine sourceLine;
        private final ServerProximitySource<?> proximitySource;
        private PcmQueueFrameProvider proximityProvider;
        private AudioSender proximitySender;
        private volatile ServerDirectSource directSource;
        private volatile PcmQueueFrameProvider directProvider;
        private volatile AudioSender directSender;
        private volatile UUID directListener;
        private volatile UUID filteredCarrier;
        private volatile Set<UUID> excluded = Set.of();
        private volatile Set<UUID> silenced = Set.of();
        private volatile int directVolume = -1;
        private volatile PcmQueueFrameProvider lingeringProvider;
        private volatile short distance;
        private volatile boolean closed = false;
        private volatile boolean pushed;
        private volatile long sequence = 0L;
        private volatile long senderStartedAt = 0L;

        Session(PlasmoVoiceServer voiceServer, ServerSourceLine sourceLine, ServerProximitySource<?> proximitySource, float distance, boolean synced) {
            this.voiceServer = voiceServer;
            this.sourceLine = sourceLine;
            this.proximitySource = proximitySource;
            this.distance = Session.clampDistance(distance);
            this.pushed = synced;
        }

        void startProximity() {
            this.proximityProvider = new PcmQueueFrameProvider(this.voiceServer, 50, true);
            if (this.pushed) {
                return;
            }
            this.proximitySender = this.proximitySource.createAudioSender((AudioFrameProvider)this.proximityProvider, this::currentDistance);
            this.senderStartedAt = System.nanoTime();
            this.proximitySender.start();
        }

        Short currentDistance() {
            return this.distance;
        }

        private static short clampDistance(float distance) {
            return (short)Math.max(0.0f, Math.min(distance, 32767.0f));
        }

        @Override
        public void sendFrame(byte[] opus) {
            PcmQueueFrameProvider lingering;
            if (this.closed) {
                return;
            }
            if (this.pushed) {
                byte[] ready = this.proximityProvider.prepare(opus);
                if (ready != null) {
                    try {
                        this.proximitySource.sendAudioFrame(ready, this.sequence++, this.distance);
                    }
                    catch (Exception exception) {}
                }
            } else {
                this.proximityProvider.offer(opus);
            }
            PcmQueueFrameProvider direct = this.directProvider;
            if (direct != null) {
                direct.offer(opus);
            }
            if ((lingering = this.lingeringProvider) != null) {
                lingering.offer(opus);
            }
        }

        @Override
        public boolean isClosed() {
            return this.closed;
        }

        @Override
        public void close() {
            if (this.closed) {
                return;
            }
            this.closed = true;
            this.stopDirect();
            PcmQueueFrameProvider lingering = this.lingeringProvider;
            this.lingeringProvider = null;
            if (lingering != null) {
                lingering.close();
            }
            AudioSender sender = this.proximitySender;
            this.proximitySender = null;
            if (sender != null) {
                try {
                    sender.stop();
                }
                catch (Exception exception) {}
            } else {
                try {
                    this.proximitySource.sendAudioEnd(this.sequence, this.distance);
                }
                catch (Exception exception) {
                    // empty catch block
                }
            }
            this.proximityProvider.close();
            try {
                this.proximitySource.remove();
            }
            catch (Exception exception) {
                // empty catch block
            }
        }

        @Override
        public void setDistance(float distance) {
            this.distance = Session.clampDistance(distance);
        }

        @Override
        public void setDirectVolume(int volume) {
            this.directVolume = volume;
            PcmQueueFrameProvider direct = this.directProvider;
            if (direct != null && volume >= 0) {
                direct.setVolume(volume);
            }
        }

        @Override
        public void applySpeakerSettings(SpeakerSettings settings) {
            PcmQueueFrameProvider direct;
            if (this.closed || settings == null) {
                return;
            }
            boolean stereo = settings.channel().isStereo();
            PcmQueueFrameProvider provider = this.proximityProvider;
            if (provider != null) {
                provider.setChannel(settings.channel());
                provider.setVolume(settings.volume());
            }
            if ((direct = this.directProvider) != null) {
                direct.setChannel(settings.channel());
                direct.setVolume(this.directVolume < 0 ? settings.volume() : this.directVolume);
            }
            try {
                this.proximitySource.setStereo(stereo);
                this.proximitySource.setDirty();
                ServerDirectSource directSource = this.directSource;
                if (directSource != null) {
                    directSource.setStereo(stereo);
                    directSource.setDirty();
                }
            }
            catch (Exception exception) {
                // empty catch block
            }
        }

        @Override
        public void setSynced(boolean synced) {
            if (!synced || this.pushed || this.closed) {
                return;
            }
            PcmQueueFrameProvider provider = this.proximityProvider;
            if (provider == null) {
                return;
            }
            AudioSender sender = this.proximitySender;
            this.proximitySender = null;
            if (sender != null) {
                try {
                    sender.stop();
                }
                catch (Exception exception) {
                    // empty catch block
                }
            }
            long ticks = (System.nanoTime() - this.senderStartedAt) / 20000000L;
            this.sequence = Math.max(provider.framesSent(), ticks) + 50L;
            this.pushed = true;
        }

        @Override
        public void setPrivateListener(UUID listener) {
            if (this.closed) {
                return;
            }
            if (Objects.equals(listener, this.directListener)) {
                return;
            }
            if (listener == null) {
                this.filteredCarrier = null;
                this.applyFilters();
                this.stopDirectAfter(2L);
                return;
            }
            this.stopDirect();
            if (this.excluded.contains(listener)) {
                return;
            }
            Optional voicePlayer = this.voiceServer.getPlayerManager().getPlayerById(listener);
            if (voicePlayer.isEmpty()) {
                Session.warn("no Plasmo Voice player for " + String.valueOf(listener) + "; carried jukebox stays on the positional source");
                return;
            }
            ServerDirectSource direct = this.sourceLine.createDirectSource((VoicePlayer)voicePlayer.get(), true);
            if (direct == null) {
                Session.warn("Plasmo Voice returned no direct source; carried jukebox stays on the positional source");
                return;
            }
            PcmQueueFrameProvider provider = new PcmQueueFrameProvider(this.voiceServer, 50, true);
            this.directListener = listener;
            this.directSource = direct;
            this.directProvider = provider;
            this.directSender = direct.createAudioSender((AudioFrameProvider)provider);
            this.directSender.start();
            this.scheduleHandoff(listener, provider);
        }

        private void scheduleHandoff(UUID listener, PcmQueueFrameProvider provider) {
            Tasks.Handle[] watch = new Tasks.Handle[1];
            int[] waited = new int[]{0};
            int[] settling = new int[]{0};
            watch[0] = Tasks.globalTimer((Plugin)Main.getInstance(), () -> {
                if (this.closed || !Objects.equals(listener, this.directListener)) {
                    watch[0].cancel();
                    return;
                }
                boolean live = provider.hasDelivered();
                if (!live && waited[0] < 40) {
                    waited[0] = waited[0] + 1;
                    return;
                }
                if (live && settling[0] < 2) {
                    settling[0] = settling[0] + 1;
                    return;
                }
                this.filteredCarrier = listener;
                this.applyFilters();
                watch[0].cancel();
                if (!live) {
                    Session.warn("direct feed for " + String.valueOf(listener) + " never started; handing over anyway, audio may drop out");
                }
            }, 1L, 1L);
        }

        private void stopDirectAfter(long ticks) {
            AudioSender sender = this.directSender;
            PcmQueueFrameProvider provider = this.directProvider;
            ServerDirectSource source = this.directSource;
            this.directSender = null;
            this.directProvider = null;
            this.directSource = null;
            this.directListener = null;
            this.lingeringProvider = provider;
            if (sender == null && provider == null && source == null) {
                return;
            }
            Tasks.globalLater((Plugin)Main.getInstance(), () -> {
                if (this.lingeringProvider == provider) {
                    this.lingeringProvider = null;
                }
                if (sender != null) {
                    try {
                        sender.stop();
                    }
                    catch (Exception exception) {
                        // empty catch block
                    }
                }
                if (provider != null) {
                    provider.close();
                }
                if (source != null) {
                    try {
                        source.remove();
                    }
                    catch (Exception exception) {
                        // empty catch block
                    }
                }
            }, ticks);
        }

        private static UUID uuidOf(VoicePlayer player) {
            try {
                return player.getInstance().getUuid();
            }
            catch (Exception e) {
                return null;
            }
        }

        private void stopDirect() {
            AudioSender sender = this.directSender;
            PcmQueueFrameProvider provider = this.directProvider;
            ServerDirectSource source = this.directSource;
            this.directSender = null;
            this.directProvider = null;
            this.directSource = null;
            this.directListener = null;
            if (this.filteredCarrier != null) {
                this.filteredCarrier = null;
                this.applyFilters();
            }
            if (sender != null) {
                try {
                    sender.stop();
                }
                catch (Exception exception) {
                    // empty catch block
                }
            }
            if (provider != null) {
                provider.close();
            }
            if (source != null) {
                try {
                    source.remove();
                }
                catch (Exception exception) {
                    // empty catch block
                }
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
            Set<UUID> skip = this.silenced.isEmpty() ? this.excluded : Session.union(this.excluded, this.silenced);
            try {
                this.proximitySource.clearFilters();
                if (carrier == null && skip.isEmpty()) {
                    return;
                }
                this.proximitySource.addFilter(player -> {
                    UUID id = Session.uuidOf(player);
                    if (id == null) {
                        return true;
                    }
                    return !id.equals(carrier) && !skip.contains(id);
                });
            }
            catch (Exception e) {
                Session.warn("failed to set source filters: " + String.valueOf(e));
            }
        }

        private static void warn(String message) {
            Main.getInstance().getLogger().warning(message);
        }
    }
}

