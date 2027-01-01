/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.feature.broadcast;

import java.util.UUID;
import java.util.function.Consumer;

public interface MicrophoneSink {
    public boolean wants(UUID var1, int var2);

    public void feed(UUID var1, byte[] var2, int var3);

    public void ended(UUID var1);

    default public void onForget(Consumer<UUID> forget) {
    }
}

