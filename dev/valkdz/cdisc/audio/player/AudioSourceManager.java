/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.player;

import dev.valkdz.cdisc.audio.player.AudioItem;

public interface AudioSourceManager {
    public String getSourceName();

    public AudioItem loadItem(String var1);

    default public void shutdown() {
    }

    public static AudioSourceManager named(final String name) {
        return new AudioSourceManager(){

            @Override
            public String getSourceName() {
                return name;
            }

            @Override
            public AudioItem loadItem(String identifier) {
                return null;
            }
        };
    }
}

