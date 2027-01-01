/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Location
 *  org.bukkit.Material
 *  org.bukkit.block.Block
 */
package dev.valkdz.cdisc.feature.broadcast;

import dev.valkdz.cdisc.feature.broadcast.MicColor;
import dev.valkdz.cdisc.feature.speaker.SpeakerSettings;
import dev.valkdz.cdisc.voice.VoiceSession;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;

public final class Microphone {
    private static final int TALKER_QUEUE = 6;
    private static final int TALKER_PRIME = 2;
    private static final long TALKER_IDLE_MS = 1000L;
    private final UUID id;
    private final MicColor color;
    private volatile Mode mode;
    private volatile Location block;
    private volatile Material blockType;
    private volatile UUID holder;
    private volatile int volume = 100;
    private volatile boolean muted;
    private volatile List<Output> outputs = List.of();
    private volatile Set<UUID> excluded = Set.of();
    private final Map<UUID, Talker> talkers = new ConcurrentHashMap<UUID, Talker>();

    public Microphone(UUID id, MicColor color, Mode mode, Location block, Material blockType) {
        this.id = id;
        this.color = color;
        this.mode = mode;
        this.block = block == null ? null : block.clone();
        this.blockType = blockType;
    }

    public UUID id() {
        return this.id;
    }

    public MicColor color() {
        return this.color;
    }

    public Mode mode() {
        return this.mode;
    }

    public Location block() {
        return this.block == null ? null : this.block.clone();
    }

    public Material blockType() {
        return this.blockType;
    }

    public UUID holder() {
        return this.holder;
    }

    public void setHolder(UUID holder) {
        this.holder = holder;
    }

    public int volume() {
        return this.volume;
    }

    public void setVolume(int volume) {
        this.volume = Math.max(0, Math.min(200, volume));
    }

    public boolean muted() {
        return this.muted;
    }

    public void setMuted(boolean muted) {
        this.muted = muted;
    }

    void becomeHandheld() {
        this.mode = Mode.HANDHELD;
        this.block = null;
        this.blockType = null;
        this.talkers.clear();
    }

    void becomeBlock(Location at, Material type) {
        this.mode = Mode.BLOCK;
        this.block = at.clone();
        this.blockType = type;
        this.holder = null;
        this.talkers.clear();
    }

    List<Output> outputs() {
        return this.outputs;
    }

    List<Output> replaceOutputs(List<Output> fresh) {
        List<Output> old = this.outputs;
        this.outputs = List.copyOf(fresh);
        this.excluded = Set.of();
        return old;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    void hear(UUID talker, byte[] pcm, double gain) {
        Talker state;
        if (gain < 1.0) {
            pcm = Microphone.scaled(pcm, gain);
        }
        Talker talker2 = state = this.talkers.computeIfAbsent(talker, key -> new Talker());
        synchronized (talker2) {
            while (state.frames.size() >= 6) {
                state.frames.pollFirst();
            }
            state.frames.addLast(pcm);
            state.heardAt = System.currentTimeMillis();
        }
    }

    private static byte[] scaled(byte[] pcm, double gain) {
        byte[] out = new byte[pcm.length];
        int i = 0;
        while (i + 1 < pcm.length) {
            int value = (int)Math.round((double)((short)(pcm[i] & 0xFF | pcm[i + 1] << 8)) * gain);
            out[i] = (byte)value;
            out[i + 1] = (byte)(value >> 8);
            i += 2;
        }
        return out;
    }

    void forget(UUID talker) {
        this.talkers.remove(talker);
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    byte[] mix() {
        long now = System.currentTimeMillis();
        int[] sum = null;
        for (Map.Entry<UUID, Talker> entry : this.talkers.entrySet()) {
            byte[] frame;
            Talker state;
            Talker talker = state = entry.getValue();
            synchronized (talker) {
                if (!state.primed && state.frames.size() >= 2) {
                    state.primed = true;
                }
                byte[] byArray = frame = state.primed ? state.frames.pollFirst() : null;
                if (frame == null) {
                    state.primed = false;
                }
            }
            if (frame == null) {
                if (now - state.heardAt <= 1000L) continue;
                this.talkers.remove(entry.getKey(), state);
                continue;
            }
            if (sum == null) {
                sum = new int[frame.length / 2];
            }
            for (int i = 0; i < sum.length && i * 2 + 1 < frame.length; ++i) {
                int n = i;
                sum[n] = sum[n] + (short)(frame[i * 2] & 0xFF | frame[i * 2 + 1] << 8);
            }
        }
        if (sum == null) {
            return null;
        }
        double gain = (double)this.volume / 100.0;
        byte[] out = new byte[sum.length * 2];
        for (int i = 0; i < sum.length; ++i) {
            int value = (int)Math.max(-32768L, Math.min(32767L, Math.round((double)sum[i] * gain)));
            out[i * 2] = (byte)value;
            out[i * 2 + 1] = (byte)(value >> 8);
        }
        return out;
    }

    Set<UUID> talkers() {
        return Set.copyOf(this.talkers.keySet());
    }

    boolean excludedChanged(Set<UUID> now) {
        if (now.equals(this.excluded)) {
            return false;
        }
        this.excluded = now;
        return true;
    }

    public static enum Mode {
        HANDHELD,
        BLOCK;

    }

    private static final class Talker {
        private final ArrayDeque<byte[]> frames = new ArrayDeque();
        private boolean primed;
        private volatile long heardAt = System.currentTimeMillis();

        private Talker() {
        }
    }

    public record Output(VoiceSession session, Block at, AtomicReference<SpeakerSettings> applied) {
    }
}

