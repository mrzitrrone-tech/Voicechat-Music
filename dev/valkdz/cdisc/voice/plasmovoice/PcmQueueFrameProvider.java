/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  su.plo.voice.api.audio.codec.AudioEncoder
 *  su.plo.voice.api.encryption.Encryption
 *  su.plo.voice.api.server.PlasmoVoiceServer
 *  su.plo.voice.api.server.audio.provider.AudioFrameProvider
 *  su.plo.voice.api.server.audio.provider.AudioFrameResult
 *  su.plo.voice.api.server.audio.provider.AudioFrameResult$Finished
 *  su.plo.voice.api.server.audio.provider.AudioFrameResult$Provided
 */
package dev.valkdz.cdisc.voice.plasmovoice;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.feature.speaker.SpeakerSettings;
import dev.valkdz.cdisc.voice.PcmShaper;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import su.plo.voice.api.audio.codec.AudioEncoder;
import su.plo.voice.api.encryption.Encryption;
import su.plo.voice.api.server.PlasmoVoiceServer;
import su.plo.voice.api.server.audio.provider.AudioFrameProvider;
import su.plo.voice.api.server.audio.provider.AudioFrameResult;

public class PcmQueueFrameProvider
implements AudioFrameProvider {
    public static final int SOLO_CAPACITY = 50;
    private final Encryption encryption;
    private final BlockingQueue<byte[]> queue = new ArrayBlockingQueue<byte[]>(50);
    private volatile AudioEncoder encoder;
    private volatile SpeakerSettings.Channel channel = SpeakerSettings.Channel.STEREO;
    private volatile int volume = 100;
    private final Object encoderLock = new Object();
    private final PlasmoVoiceServer voiceServer;
    private final int maxDepth;
    private volatile boolean closed = false;
    private volatile boolean loggedError = false;
    private volatile boolean delivered = false;
    private volatile long sent = 0L;

    public PcmQueueFrameProvider(PlasmoVoiceServer voiceServer) {
        this(voiceServer, 50);
    }

    public PcmQueueFrameProvider(PlasmoVoiceServer voiceServer, int depth) {
        this.voiceServer = voiceServer;
        this.encryption = voiceServer.getDefaultEncryption();
        this.maxDepth = PcmQueueFrameProvider.clampDepth(depth);
        this.encoder = null;
    }

    public PcmQueueFrameProvider(PlasmoVoiceServer voiceServer, int depth, boolean stereo) {
        this.voiceServer = voiceServer;
        this.encryption = voiceServer.getDefaultEncryption();
        this.maxDepth = PcmQueueFrameProvider.clampDepth(depth);
        this.channel = stereo ? SpeakerSettings.Channel.STEREO : SpeakerSettings.Channel.MONO;
        this.encoder = PcmQueueFrameProvider.openEncoder(voiceServer, stereo);
    }

    private static AudioEncoder openEncoder(PlasmoVoiceServer voiceServer, boolean stereo) {
        try {
            AudioEncoder created = voiceServer.createOpusEncoder(stereo);
            created.open();
            return created;
        }
        catch (Exception e) {
            Main.getInstance().getLogger().severe("[CDisc] Could not create an Opus encoder for a jukebox source: " + String.valueOf(e));
            return null;
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public void setChannel(SpeakerSettings.Channel channel) {
        if (this.closed || channel == null) {
            return;
        }
        Object object = this.encoderLock;
        synchronized (object) {
            if (this.encoder == null) {
                return;
            }
            if (this.channel == channel) {
                return;
            }
            if (this.channel.isStereo() != channel.isStereo()) {
                AudioEncoder replacement = PcmQueueFrameProvider.openEncoder(this.voiceServer, channel.isStereo());
                if (replacement == null) {
                    return;
                }
                AudioEncoder previous = this.encoder;
                this.encoder = replacement;
                try {
                    previous.close();
                }
                catch (Exception exception) {
                    // empty catch block
                }
            }
            this.channel = channel;
        }
    }

    public void setVolume(int volume) {
        this.volume = SpeakerSettings.clampVolume(volume);
    }

    private static int clampDepth(int depth) {
        return Math.max(1, Math.min(depth, 50));
    }

    public void offer(byte[] pcmLittleEndian) {
        if (this.closed) {
            return;
        }
        while (this.queue.size() >= this.maxDepth && this.queue.poll() != null) {
        }
        this.queue.offer(pcmLittleEndian);
    }

    public AudioFrameResult provide20ms() {
        if (this.closed) {
            return AudioFrameResult.Finished.INSTANCE;
        }
        byte[] frame = (byte[])this.queue.poll();
        if (frame == null) {
            return new AudioFrameResult.Provided(null);
        }
        return new AudioFrameResult.Provided(this.prepare(frame));
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public byte[] prepare(byte[] pcmLittleEndian) {
        if (this.closed || pcmLittleEndian == null) {
            return null;
        }
        if (this.volume <= 0) {
            return null;
        }
        try {
            byte[] opus;
            Object object = this.encoderLock;
            synchronized (object) {
                opus = this.encoder == null ? pcmLittleEndian : this.encoder.encode(PcmShaper.toSamples(pcmLittleEndian, this.channel, this.volume));
            }
            byte[] encrypted = this.encryption.encrypt(opus);
            this.delivered = true;
            ++this.sent;
            return encrypted;
        }
        catch (Exception e) {
            if (!this.loggedError) {
                this.loggedError = true;
                Main.getInstance().getLogger().severe("[CDisc] Plasmo Voice failed to prepare an audio frame (bytes=" + pcmLittleEndian.length + "): " + String.valueOf(e));
            }
            return null;
        }
    }

    public long framesSent() {
        return this.sent;
    }

    public boolean hasDelivered() {
        return this.delivered;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public void close() {
        if (this.closed) {
            return;
        }
        this.closed = true;
        this.queue.clear();
        Object object = this.encoderLock;
        synchronized (object) {
            if (this.encoder != null) {
                try {
                    this.encoder.close();
                }
                catch (Exception exception) {
                    // empty catch block
                }
                this.encoder = null;
            }
        }
    }
}

