/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  de.maxhenkel.voicechat.api.VoicechatApi
 *  de.maxhenkel.voicechat.api.VoicechatServerApi
 *  de.maxhenkel.voicechat.api.events.Event
 *  de.maxhenkel.voicechat.api.events.EventRegistration
 */
package dev.valkdz.cdisc.voice.simplevoicechat;

import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.Event;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import dev.valkdz.cdisc.voice.simplevoicechat.VoicechatPluginCDisc;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

final class ForgeVoicechat {
    private static final String MANAGER = "de.maxhenkel.voicechat.plugins.PluginManager";
    private static final String SERVER_API = "de.maxhenkel.voicechat.plugins.impl.VoicechatServerApiImpl";
    private static final String MOD = "de.maxhenkel.voicechat.Voicechat";

    private ForgeVoicechat() {
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    static void join(VoicechatPluginCDisc own) throws ReflectiveOperationException {
        Object voiceServer;
        ClassLoader loader = ForgeVoicechat.class.getClassLoader();
        Class<?> managerClass = Class.forName(MANAGER, true, loader);
        Object manager = managerClass.getMethod("instance", new Class[0]).invoke(null, new Object[0]);
        VoicechatServerApi api = (VoicechatServerApi)Class.forName(SERVER_API, true, loader).getMethod("instance", new Class[0]).invoke(null, new Object[0]);
        own.initialize((VoicechatApi)api);
        final LinkedHashMap<Class, List> added = new LinkedHashMap<Class, List>();
        own.registerEvents(new EventRegistration(){

            public <T extends Event> void registerEvent(Class<T> type, Consumer<T> onEvent, int priority) {
                added.computeIfAbsent(type, key -> new ArrayList()).add(onEvent);
            }
        });
        Class<?> clazz = managerClass;
        synchronized (clazz) {
            Field events = managerClass.getDeclaredField("events");
            events.setAccessible(true);
            HashMap merged = new HashMap();
            Map current = (Map)events.get(manager);
            if (current != null) {
                current.forEach((type, list) -> merged.put(type, new ArrayList((List)list)));
            }
            added.forEach((type, list) -> merged.computeIfAbsent(type, key -> new ArrayList()).addAll(list));
            events.set(manager, merged);
            Field plugins = managerClass.getDeclaredField("plugins");
            plugins.setAccessible(true);
            ArrayList<VoicechatPluginCDisc> joined = plugins.get(manager) == null ? new ArrayList<VoicechatPluginCDisc>() : new ArrayList((List)plugins.get(manager));
            joined.add(own);
            plugins.set(manager, joined);
        }
        Object voiceEvents = Class.forName(MOD, true, loader).getField("SERVER").get(null);
        Object object = voiceServer = voiceEvents == null ? null : voiceEvents.getClass().getMethod("getServer", new Class[0]).invoke(voiceEvents, new Object[0]);
        if (voiceServer != null) {
            own.started(api);
        }
    }

    static Object handleOf(Object bukkit) {
        try {
            return bukkit.getClass().getMethod("getHandle", new Class[0]).invoke(bukkit, new Object[0]);
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException("No game object behind " + bukkit.getClass().getName(), e);
        }
    }
}

