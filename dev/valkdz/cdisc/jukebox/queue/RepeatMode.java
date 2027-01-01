/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.jukebox.queue;

public enum RepeatMode {
    OFF,
    QUEUE,
    TRACK;


    public RepeatMode next() {
        return switch (this.ordinal()) {
            default -> throw new IncompatibleClassChangeError();
            case 0 -> QUEUE;
            case 1 -> TRACK;
            case 2 -> OFF;
        };
    }
}

