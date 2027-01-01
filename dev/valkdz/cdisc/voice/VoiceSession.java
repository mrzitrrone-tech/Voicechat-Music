/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.voice;

import dev.valkdz.cdisc.feature.speaker.SpeakerSettings;
import java.util.Set;
import java.util.UUID;

public interface VoiceSession {
    public void sendFrame(byte[] var1);

    public boolean isClosed();

    public void close();

    public void setDistance(float var1);

    default public void setPrivateListener(UUID listener) {
    }

    default public void setSynced(boolean synced) {
    }

    default public void setDirectVolume(int volume) {
    }

    default public void applySpeakerSettings(SpeakerSettings settings) {
    }

    default public void setSilencedListeners(Set<UUID> silenced) {
    }

    default public void setExcludedListeners(Set<UUID> excluded) {
    }
}

