/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.feature.lyrics.chat;

import dev.valkdz.cdisc.feature.lyrics.chat.ChatMessage;
import java.util.ArrayDeque;
import java.util.List;

public abstract class ChatFeed {
    static final int KEPT = 32;
    private final ArrayDeque<ChatMessage> recent = new ArrayDeque();
    private long count;
    private Snapshot snapshot = new Snapshot(List.of(), 0L);
    volatile long wantedAt = System.currentTimeMillis();
    volatile boolean closed;

    abstract void open();

    abstract void shut();

    final void close() {
        this.closed = true;
        this.shut();
    }

    protected final synchronized void add(ChatMessage message) {
        if (message == null) {
            return;
        }
        if (this.recent.size() == 32) {
            this.recent.removeFirst();
        }
        this.recent.addLast(message);
        ++this.count;
    }

    final synchronized Snapshot snapshot() {
        if (this.snapshot.count() != this.count) {
            this.snapshot = new Snapshot(List.copyOf(this.recent), this.count);
        }
        return this.snapshot;
    }

    static long backoffMs(int failures) {
        return Math.min(60000L, 5000L << Math.min(4, Math.max(0, failures)));
    }

    public record Snapshot(List<ChatMessage> messages, long count) {
        public int index() {
            return (int)Math.min(Integer.MAX_VALUE, this.count - 1L);
        }
    }
}

