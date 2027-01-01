/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.feature.lyrics;

import dev.valkdz.cdisc.feature.lyrics.HologramStyle;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PresetOffers {
    private static final long LIFETIME_MS = 120000L;
    private final Map<UUID, Offer> pending = new ConcurrentHashMap<UUID, Offer>();

    public static long lifetimeSeconds() {
        return 120L;
    }

    public boolean offer(UUID to, UUID from, String fromName, HologramStyle style) {
        Offer previous = this.pending.put(to, new Offer(from, fromName, style, System.currentTimeMillis()));
        return previous != null && !previous.expired();
    }

    public Offer peek(UUID to) {
        Offer waiting = this.pending.get(to);
        if (waiting == null) {
            return null;
        }
        if (waiting.expired()) {
            this.pending.remove(to, waiting);
            return null;
        }
        return waiting;
    }

    public Offer claim(UUID to) {
        Offer waiting = this.peek(to);
        if (waiting == null) {
            return null;
        }
        this.pending.remove(to, waiting);
        return waiting;
    }

    public void drop(UUID to) {
        this.pending.remove(to);
    }

    public record Offer(UUID from, String fromName, HologramStyle style, long madeAt) {
        public boolean expired() {
            return System.currentTimeMillis() - this.madeAt > 120000L;
        }
    }
}

