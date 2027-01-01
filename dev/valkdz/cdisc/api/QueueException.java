/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.api;

public class QueueException
extends RuntimeException {
    private final Reason reason;

    public QueueException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public QueueException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason reason() {
        return this.reason;
    }

    public static enum Reason {
        CDISC_DISABLED,
        NOT_JUKEBOX,
        FULL,
        NO_MATCH,
        FAILED,
        BAD_SLOT;

    }
}

