/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.jukebox.queue;

public enum PlayedPolicy {
    NOTHING,
    EJECT,
    MOVE_TO_END;


    public PlayedPolicy next() {
        return switch (this.ordinal()) {
            default -> throw new IncompatibleClassChangeError();
            case 0 -> EJECT;
            case 1 -> MOVE_TO_END;
            case 2 -> NOTHING;
        };
    }
}

