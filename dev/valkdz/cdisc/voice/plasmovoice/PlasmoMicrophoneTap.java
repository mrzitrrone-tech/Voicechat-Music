/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  su.plo.voice.api.audio.codec.AudioDecoder
 *  su.plo.voice.api.event.EventPriority
 *  su.plo.voice.api.server.PlasmoVoiceServer
 *  su.plo.voice.api.server.event.audio.source.PlayerSpeakEndEvent
 *  su.plo.voice.api.server.event.audio.source.PlayerSpeakEvent
 *  su.plo.voice.proto.data.audio.capture.Activation
 *  su.plo.voice.proto.packets.udp.serverbound.PlayerAudioPacket
 */
package dev.valkdz.cdisc.voice.plasmovoice;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.broadcast.MicrophoneAudio;
import dev.valkdz.cdisc.feature.broadcast.MicrophoneSink;
import dev.valkdz.cdisc.voice.plasmovoice.CDiscPlasmoAddon;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import su.plo.voice.api.audio.codec.AudioDecoder;
import su.plo.voice.api.event.EventPriority;
import su.plo.voice.api.server.PlasmoVoiceServer;
import su.plo.voice.api.server.event.audio.source.PlayerSpeakEndEvent;
import su.plo.voice.api.server.event.audio.source.PlayerSpeakEvent;
import su.plo.voice.proto.data.audio.capture.Activation;
import su.plo.voice.proto.packets.udp.serverbound.PlayerAudioPacket;

public final class PlasmoMicrophoneTap {
    private static final int OUTPUT_RATE = 48000;
    private final Main plugin;
    private final PlasmoVoiceServer voiceServer;
    private final MicrophoneSink sink;
    private final Map<UUID, Decoder> decoders = new ConcurrentHashMap<UUID, Decoder>();
    private volatile boolean warned;

    private PlasmoMicrophoneTap(Main plugin, PlasmoVoiceServer voiceServer, MicrophoneSink sink) {
        this.plugin = plugin;
        this.voiceServer = voiceServer;
        this.sink = sink;
    }

    public static boolean install(Main plugin, MicrophoneSink sink) {
        Object object = plugin.getPlasmoAddon();
        if (!(object instanceof CDiscPlasmoAddon)) {
            return false;
        }
        CDiscPlasmoAddon addon = (CDiscPlasmoAddon)object;
        PlasmoVoiceServer voiceServer = addon.getVoiceServer();
        if (voiceServer == null) {
            return false;
        }
        PlasmoMicrophoneTap tap = new PlasmoMicrophoneTap(plugin, voiceServer, sink);
        sink.onForget(tap::forget);
        voiceServer.getEventBus().register((Object)addon, PlayerSpeakEvent.class, EventPriority.HIGHEST, tap::onSpeak);
        voiceServer.getEventBus().register((Object)addon, PlayerSpeakEndEvent.class, EventPriority.NORMAL, tap::onSpeakEnd);
        return true;
    }

    private void onSpeak(PlayerSpeakEvent event) {
        int distance;
        UUID id = event.getPlayer().getInstance().getUuid();
        PlayerAudioPacket packet = event.getPacket();
        int n = distance = packet.getDistance() > 0 ? packet.getDistance() : this.defaultDistance();
        if (event.isCancelled() || event.getPlayer().isMicrophoneMuted()) {
            return;
        }
        if (!this.sink.wants(id, distance)) {
            this.forget(id);
            return;
        }
        if (this.voiceServer.getMuteManager().getMute(id).isPresent()) {
            return;
        }
        if (!this.isProximity(packet.getActivationId())) {
            return;
        }
        try {
            byte[] opus = this.voiceServer.getDefaultEncryption().decrypt(packet.getData());
            short[] samples = this.decoderFor(id, packet.isStereo()).decode(opus);
            if (samples == null || samples.length == 0) {
                return;
            }
            this.sink.feed(id, MicrophoneAudio.toOutput(samples, packet.isStereo(), this.sampleRate()), distance);
        }
        catch (Exception e) {
            if (this.warned) {
                return;
            }
            this.warned = true;
            this.plugin.getLogger().warning("[CDisc] A microphone packet from Plasmo Voice could not be decoded: " + String.valueOf(e));
        }
    }

    private void onSpeakEnd(PlayerSpeakEndEvent event) {
        UUID id = event.getPlayer().getInstance().getUuid();
        this.sink.ended(id);
    }

    private int defaultDistance() {
        return this.voiceServer.getActivationManager().getActivationByName("proximity").map(Activation::getDefaultDistance).filter(distance -> distance > 0).orElse(16);
    }

    private void forget(UUID id) {
        Decoder decoder = this.decoders.remove(id);
        if (decoder != null) {
            decoder.codec().close();
        }
    }

    private boolean isProximity(UUID activation) {
        return this.voiceServer.getActivationManager().getActivationByName("proximity").map(Activation::getId).map(proximity -> Objects.equals(proximity, activation)).orElse(true);
    }

    private AudioDecoder decoderFor(UUID id, boolean stereo) throws Exception {
        Decoder current = this.decoders.get(id);
        if (current != null && current.stereo() == stereo) {
            return current.codec();
        }
        if (current != null) {
            current.codec().close();
        }
        AudioDecoder codec = this.voiceServer.createOpusDecoder(stereo);
        codec.open();
        this.decoders.put(id, new Decoder(codec, stereo));
        return codec;
    }

    private int sampleRate() {
        try {
            int rate = this.voiceServer.getConfig().voice().sampleRate();
            return rate > 0 ? rate : 48000;
        }
        catch (Exception e) {
            return 48000;
        }
    }

    private record Decoder(AudioDecoder codec, boolean stereo) {
    }
}

