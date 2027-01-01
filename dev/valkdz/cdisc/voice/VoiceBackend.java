/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.World
 *  org.bukkit.block.Block
 *  org.bukkit.entity.Entity
 */
package dev.valkdz.cdisc.voice;

import dev.valkdz.cdisc.voice.VoiceSession;
import java.util.UUID;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;

public interface VoiceBackend {
    public String name();

    public VoiceSession createSession(Block var1, World var2, float var3);

    public VoiceSession createEntitySession(Entity var1, float var2);

    default public VoiceSession createSyncedEntitySession(Entity anchor, float distance) {
        return this.createEntitySession(anchor, distance);
    }

    default public boolean wantsPcm() {
        return false;
    }

    default public boolean serves(UUID player) {
        return true;
    }
}

