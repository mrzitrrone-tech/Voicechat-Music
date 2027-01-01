/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.World
 *  org.bukkit.block.Block
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.voice;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.speaker.SpeakerSettings;
import dev.valkdz.cdisc.util.Tasks;
import dev.valkdz.cdisc.voice.VoiceBackend;
import dev.valkdz.cdisc.voice.VoiceSession;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

public class MultiVoiceBackend
implements VoiceBackend {
    private static final long ASSIGNMENT_INTERVAL_TICKS = 20L;
    private final List<VoiceBackend> delegates = new CopyOnWriteArrayList<VoiceBackend>();
    private final Set<MultiSession> live = ConcurrentHashMap.newKeySet();
    private final Map<VoiceBackend, Set<UUID>> exclusions = new ConcurrentHashMap<VoiceBackend, Set<UUID>>();

    public MultiVoiceBackend(VoiceBackend ... initial) {
        for (VoiceBackend backend : initial) {
            this.addBackend(backend);
        }
    }

    public void startListenerAssignment(Plugin plugin) {
        Tasks.globalTimer(plugin, this::refreshAssignment, 20L, 20L);
    }

    private void refreshAssignment() {
        List<VoiceBackend> order = this.delegates;
        if (order.size() < 2) {
            if (!this.exclusions.isEmpty()) {
                this.exclusions.clear();
                order.forEach(backend -> this.publish((VoiceBackend)backend, Set.of()));
            }
            return;
        }
        HashMap<VoiceBackend, Set> next = new HashMap<VoiceBackend, Set>();
        for (VoiceBackend backend2 : order) {
            next.put(backend2, new HashSet());
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            boolean assigned = false;
            for (VoiceBackend backend3 : order) {
                boolean reachable;
                try {
                    reachable = backend3.serves(id);
                }
                catch (Exception e) {
                    reachable = false;
                }
                if (!reachable) continue;
                if (assigned) {
                    ((Set)next.get(backend3)).add(id);
                    continue;
                }
                assigned = true;
            }
        }
        next.forEach((backend, skip) -> {
            Set<UUID> current = this.exclusions.get(backend);
            if (skip.equals(current)) {
                return;
            }
            Set<UUID> frozen = Set.copyOf(skip);
            this.exclusions.put((VoiceBackend)backend, frozen);
            this.publish((VoiceBackend)backend, frozen);
        });
    }

    private void publish(VoiceBackend backend, Set<UUID> skip) {
        for (MultiSession session : this.live) {
            session.exclude(backend, skip);
        }
    }

    private Set<UUID> exclusionsFor(VoiceBackend backend) {
        return this.exclusions.getOrDefault(backend, Set.of());
    }

    public void addBackend(VoiceBackend backend) {
        if (backend == null || this.delegates.contains(backend)) {
            return;
        }
        if (!backend.wantsPcm()) {
            Main.getInstance().getLogger().severe(backend.name() + " expects encoded audio and cannot share a decode with the other voice backends. It will not receive music.");
            return;
        }
        this.delegates.add(backend);
        for (MultiSession session : this.live) {
            session.attach(backend);
        }
    }

    @Override
    public String name() {
        if (this.delegates.isEmpty()) {
            return "no voice backend";
        }
        return this.delegates.stream().map(VoiceBackend::name).collect(Collectors.joining(" + "));
    }

    @Override
    public boolean wantsPcm() {
        return true;
    }

    @Override
    public VoiceSession createSession(Block block, World world, float distance) {
        return this.open(distance, false, (backend, dist, synced) -> backend.createSession(block, world, dist));
    }

    @Override
    public VoiceSession createEntitySession(Entity anchor, float distance) {
        return this.open(distance, false, (backend, dist, synced) -> synced ? backend.createSyncedEntitySession(anchor, dist) : backend.createEntitySession(anchor, dist));
    }

    @Override
    public VoiceSession createSyncedEntitySession(Entity anchor, float distance) {
        return this.open(distance, true, (backend, dist, synced) -> synced ? backend.createSyncedEntitySession(anchor, dist) : backend.createEntitySession(anchor, dist));
    }

    private VoiceSession open(float distance, boolean synced, SessionFactory factory) {
        MultiSession session = new MultiSession(this, factory, distance, synced);
        for (VoiceBackend backend : this.delegates) {
            session.attach(backend);
        }
        if (session.isEmpty()) {
            return null;
        }
        this.live.add(session);
        return session;
    }

    private void forget(MultiSession session) {
        this.live.remove(session);
    }

    private static final class MultiSession
    implements VoiceSession {
        private final MultiVoiceBackend owner;
        private final SessionFactory factory;
        private final Map<VoiceBackend, VoiceSession> parts = new ConcurrentHashMap<VoiceBackend, VoiceSession>();
        private volatile float distance;
        private volatile boolean synced;
        private volatile UUID privateListener;
        private volatile int directVolume = -1;
        private volatile SpeakerSettings settings;
        private volatile Set<UUID> silenced = Set.of();
        private volatile boolean closed;

        MultiSession(MultiVoiceBackend owner, SessionFactory factory, float distance, boolean synced) {
            this.owner = owner;
            this.factory = factory;
            this.distance = distance;
            this.synced = synced;
        }

        void attach(VoiceBackend backend) {
            UUID carrier;
            Set<UUID> skip;
            VoiceSession part;
            if (this.closed || this.parts.containsKey(backend)) {
                return;
            }
            try {
                part = this.factory.open(backend, this.distance, this.synced);
            }
            catch (Exception e) {
                MultiSession.warn(backend.name() + " failed to open a jukebox source: " + String.valueOf(e));
                return;
            }
            if (part == null) {
                return;
            }
            SpeakerSettings current = this.settings;
            if (current != null) {
                part.applySpeakerSettings(current);
            }
            if (this.synced) {
                part.setSynced(true);
            }
            if (this.directVolume >= 0) {
                part.setDirectVolume(this.directVolume);
            }
            if (!this.silenced.isEmpty()) {
                part.setSilencedListeners(this.silenced);
            }
            if (!(skip = this.owner.exclusionsFor(backend)).isEmpty()) {
                part.setExcludedListeners(skip);
            }
            if ((carrier = this.privateListener) != null) {
                part.setPrivateListener(carrier);
            }
            this.parts.put(backend, part);
            if (this.closed && this.parts.remove(backend) != null) {
                MultiSession.closeQuietly(part);
            }
        }

        boolean isEmpty() {
            return this.parts.isEmpty();
        }

        void exclude(VoiceBackend backend, Set<UUID> skip) {
            VoiceSession part = this.parts.get(backend);
            if (part == null) {
                return;
            }
            try {
                part.setExcludedListeners(skip);
            }
            catch (Exception e) {
                MultiSession.warn(backend.name() + " refused a listener exclusion: " + String.valueOf(e));
            }
        }

        @Override
        public void setSilencedListeners(Set<UUID> silenced) {
            this.silenced = silenced == null || silenced.isEmpty() ? Set.of() : Set.copyOf(silenced);
            for (VoiceSession part : this.parts.values()) {
                try {
                    part.setSilencedListeners(this.silenced);
                }
                catch (Exception exception) {}
            }
        }

        @Override
        public void setExcludedListeners(Set<UUID> excluded) {
        }

        @Override
        public void sendFrame(byte[] pcm) {
            if (this.closed) {
                return;
            }
            for (VoiceSession part : this.parts.values()) {
                try {
                    part.sendFrame(pcm);
                }
                catch (Exception exception) {}
            }
        }

        @Override
        public boolean isClosed() {
            if (this.closed) {
                return true;
            }
            for (VoiceSession part : this.parts.values()) {
                if (part.isClosed()) continue;
                return false;
            }
            return true;
        }

        @Override
        public void close() {
            if (this.closed) {
                return;
            }
            this.closed = true;
            this.owner.forget(this);
            ArrayList<VoiceSession> open = new ArrayList<VoiceSession>(this.parts.values());
            this.parts.clear();
            open.forEach(MultiSession::closeQuietly);
        }

        @Override
        public void setDistance(float distance) {
            this.distance = distance;
            for (VoiceSession part : this.parts.values()) {
                part.setDistance(distance);
            }
        }

        @Override
        public void setPrivateListener(UUID listener) {
            if (Objects.equals(listener, this.privateListener)) {
                return;
            }
            this.privateListener = listener;
            for (VoiceSession part : this.parts.values()) {
                part.setPrivateListener(listener);
            }
        }

        @Override
        public void setSynced(boolean synced) {
            if (!synced || this.synced) {
                return;
            }
            this.synced = true;
            for (VoiceSession part : this.parts.values()) {
                part.setSynced(true);
            }
        }

        @Override
        public void setDirectVolume(int volume) {
            this.directVolume = volume;
            for (VoiceSession part : this.parts.values()) {
                part.setDirectVolume(volume);
            }
        }

        @Override
        public void applySpeakerSettings(SpeakerSettings settings) {
            if (settings == null) {
                return;
            }
            this.settings = settings;
            for (VoiceSession part : this.parts.values()) {
                part.applySpeakerSettings(settings);
            }
        }

        private static void closeQuietly(VoiceSession part) {
            try {
                part.close();
            }
            catch (Exception exception) {
                // empty catch block
            }
        }

        private static void warn(String message) {
            Main.getInstance().getLogger().warning(message);
        }
    }

    @FunctionalInterface
    private static interface SessionFactory {
        public VoiceSession open(VoiceBackend var1, float var2, boolean var3);
    }
}

