/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  de.maxhenkel.voicechat.api.Group
 *  de.maxhenkel.voicechat.api.Group$Type
 *  de.maxhenkel.voicechat.api.VoicechatConnection
 *  de.maxhenkel.voicechat.api.VoicechatServerApi
 *  de.maxhenkel.voicechat.api.events.MicrophonePacketEvent
 *  de.maxhenkel.voicechat.api.opus.OpusDecoder
 *  de.maxhenkel.voicechat.api.packets.MicrophonePacket
 */
package dev.valkdz.cdisc.voice.simplevoicechat;

import de.maxhenkel.voicechat.api.Group;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import de.maxhenkel.voicechat.api.packets.MicrophonePacket;
import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.broadcast.BroadcastManager;
import dev.valkdz.cdisc.feature.broadcast.MicrophoneAudio;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SvcMicrophoneTap {
    private final Main plugin;
    private final Map<UUID, OpusDecoder> decoders = new ConcurrentHashMap<UUID, OpusDecoder>();
    private volatile boolean warned;
    private volatile boolean registered;

    public SvcMicrophoneTap(Main plugin) {
        this.plugin = plugin;
    }

    public void onMicrophone(MicrophonePacketEvent event) {
        Group group;
        BroadcastManager sink = this.plugin.getBroadcastManager();
        VoicechatConnection sender = event.getSenderConnection();
        if (sink == null || sender == null || event.isCancelled() || sender.isDisabled()) {
            return;
        }
        if (!this.registered) {
            this.registered = true;
            sink.onForget(this::forget);
        }
        if ((group = sender.getGroup()) != null && group.getType() != Group.Type.OPEN) {
            return;
        }
        UUID id = sender.getPlayer().getUuid();
        MicrophonePacket packet = (MicrophonePacket)event.getPacket();
        VoicechatServerApi api = event.getVoicechat();
        int distance = SvcMicrophoneTap.distance(api, packet.isWhispering());
        byte[] opus = packet.getOpusEncodedData();
        if (opus == null || opus.length == 0) {
            OpusDecoder decoder = this.decoders.get(id);
            if (decoder != null) {
                decoder.resetState();
            }
            sink.ended(id);
            return;
        }
        if (!sink.wants(id, distance)) {
            this.forget(id);
            return;
        }
        try {
            OpusDecoder decoder = this.decoders.computeIfAbsent(id, key -> api.createDecoder());
            short[] samples = decoder.decode(opus);
            if (samples == null || samples.length == 0) {
                return;
            }
            sink.feed(id, MicrophoneAudio.toOutput(samples, false, 48000), distance);
        }
        catch (Exception e) {
            if (this.warned) {
                return;
            }
            this.warned = true;
            this.plugin.getLogger().warning("[CDisc] A microphone packet from Simple Voice Chat could not be decoded: " + String.valueOf(e));
        }
    }

    private void forget(UUID id) {
        OpusDecoder decoder = this.decoders.remove(id);
        if (decoder != null && !decoder.isClosed()) {
            decoder.close();
        }
    }

    private static int distance(VoicechatServerApi api, boolean whispering) {
        double voice = api.getVoiceChatDistance();
        if (!whispering) {
            return (int)Math.max(1.0, voice);
        }
        try {
            return (int)Math.max(1.0, api.getServerConfig().getDouble("whisper_distance", voice / 2.0));
        }
        catch (Exception e) {
            return (int)Math.max(1.0, voice / 2.0);
        }
    }
}

