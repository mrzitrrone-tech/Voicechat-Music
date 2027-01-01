/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 */
package dev.valkdz.cdisc.voice.simplevoicechat;

import org.bukkit.Bukkit;

public final class SimpleVoiceChatPresence {
    private SimpleVoiceChatPresence() {
    }

    public static boolean installed() {
        return Bukkit.getPluginManager().getPlugin("voicechat") != null || SimpleVoiceChatPresence.modPresent();
    }

    private static boolean modPresent() {
        try {
            Class.forName("de.maxhenkel.voicechat.plugins.PluginManager", false, SimpleVoiceChatPresence.class.getClassLoader());
            Class.forName("de.maxhenkel.voicechat.plugins.impl.VoicechatServerApiImpl", false, SimpleVoiceChatPresence.class.getClassLoader());
            return true;
        }
        catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }
}

