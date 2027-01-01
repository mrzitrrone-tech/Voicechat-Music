/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.jukebox;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.audio.player.AudioFrame;
import dev.valkdz.cdisc.audio.player.AudioPlayer;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.voice.VoiceSession;
import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.LongUnaryOperator;
import java.util.logging.Level;

public class AudioSession {
    private volatile AudioPlayer player;
    private volatile VoiceSession voiceSession;
    private final List<VoiceSession> speakerOutputs = new CopyOnWriteArrayList<VoiceSession>();
    private final ScheduledExecutorService pump;
    private volatile String discTitle;
    private volatile String discAuthor;
    private volatile long lastStreamReconnectMs = 0L;
    private volatile int rapidStreamReconnects = 0;
    private final ArrayDeque<byte[]> lead = new ArrayDeque();
    private boolean priming = true;
    private String lastTrackId;
    private long lastPumpFailureMs;
    private static final int STREAM_LEAD_CAP = 500;
    private static final int STREAM_PREBUFFER = 75;
    private static final int DISC_LEAD_CAP = 2;
    private final AtomicReference<Staged> staged = new AtomicReference();
    private volatile long nearEndLeadMs = -1L;
    private volatile Runnable onNearEnd;
    private AudioTrack nearEndFiredFor;
    private static final long SEEK_LANDING_MS = 3000L;
    private static final long SEEK_PATIENCE_MS = 15000L;
    private volatile AudioTrack seekTrack;
    private volatile long seekTarget = -1L;
    private volatile long seekSince;
    private AudioPlayer outgoing;
    private final ArrayDeque<byte[]> outLead = new ArrayDeque();
    private int fadeFrames;
    private int fadeDone;
    private static final double CEILING = 31783.989999999998;
    private static final double RELEASE = Math.pow(10.0, 0.015);
    private double gain = 1.0;
    private double applied = 1.0;
    private static final long SWAP_PATIENCE_MS = 20000L;
    private static final long SWAP_AHEAD_MS = 500L;
    private static final int SWAP_FADE_FRAMES = 8;
    private final AtomicReference<Swap> swap = new AtomicReference();
    private volatile Nfc title;
    private volatile Nfc author;

    public AudioSession(AudioPlayer player, VoiceSession voiceSession) {
        this(player, voiceSession, null, null);
    }

    public AudioSession(AudioPlayer player, VoiceSession voiceSession, String discTitle, String discAuthor) {
        this.player = player;
        this.voiceSession = voiceSession;
        this.discTitle = discTitle;
        this.discAuthor = discAuthor;
        this.pump = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "cdisc-audio-pump");
            thread.setDaemon(true);
            return thread;
        });
        this.startPump();
    }

    public void setDiscMeta(String discTitle, String discAuthor) {
        this.discTitle = discTitle;
        this.discAuthor = discAuthor;
    }

    public boolean allowStreamReconnect() {
        long now = System.currentTimeMillis();
        this.rapidStreamReconnects = now - this.lastStreamReconnectMs < 3000L ? ++this.rapidStreamReconnects : 0;
        this.lastStreamReconnectMs = now;
        return this.rapidStreamReconnects < 5;
    }

    private void startPump() {
        this.pump.scheduleAtFixedRate(() -> {
            try {
                this.tick();
            }
            catch (Throwable t) {
                this.reportPumpFailure(t);
            }
        }, 0L, 20L, TimeUnit.MILLISECONDS);
    }

    private void tick() {
        AudioFrame frame;
        boolean stream;
        int cap;
        if (this.voiceSession.isClosed()) {
            this.pump.shutdownNow();
            return;
        }
        if (this.player.isPaused()) {
            Swap pending;
            if (this.seekTarget >= 0L) {
                this.seekSince = System.currentTimeMillis();
            }
            if ((pending = (Swap)this.swap.getAndSet(null)) != null) {
                this.swapPaused(pending);
            }
            this.player.provide();
            this.lead.clear();
            this.priming = true;
            this.endFade();
            return;
        }
        this.watchEnd();
        Swap pending = this.swap.get();
        if (pending != null && this.outgoing == null) {
            this.swapPlaying(pending);
        }
        if (this.trackChanged()) {
            this.lead.clear();
            this.priming = true;
        }
        int n = cap = (stream = this.isCurrentStream()) ? 500 : 2;
        while (this.lead.size() < cap && (frame = this.player.provide()) != null) {
            this.landSeek(frame);
            this.lead.addLast(frame.getData());
        }
        if (this.priming) {
            int need;
            int n2 = need = stream ? 75 : 0;
            if (this.lead.size() <= need) {
                return;
            }
            this.priming = false;
        }
        byte[] data = this.lead.pollFirst();
        if (this.outgoing != null) {
            data = this.fade(data);
        }
        if ((data = this.level(data, this.lead.peekFirst())) != null) {
            this.send(this.voiceSession, data);
            for (VoiceSession speaker : this.speakerOutputs) {
                this.send(speaker, data);
            }
        } else if (stream) {
            this.priming = true;
        }
    }

    public void seeking(AudioTrack track, long target) {
        this.seekSince = System.currentTimeMillis();
        this.seekTrack = track;
        this.seekTarget = target;
    }

    public long positionOf(AudioTrack track) {
        long target = this.seekTarget;
        if (target >= 0L && track == this.seekTrack && System.currentTimeMillis() - this.seekSince < 15000L) {
            return target;
        }
        return track.getPosition();
    }

    private void landSeek(AudioFrame frame) {
        long target = this.seekTarget;
        if (target >= 0L && Math.abs(frame.getTimecode() - target) <= 3000L) {
            this.seekTarget = -1L;
        }
    }

    public void swapTo(AudioPlayer next, LongUnaryOperator map, double gainDb, Runnable done, Runnable failed) {
        AudioTrack current = this.player.getPlayingTrack();
        String from = current == null ? null : current.getInfo().identifier;
        Swap previous = this.swap.getAndSet(new Swap(next, from, map, System.currentTimeMillis(), gainDb, done, failed));
        if (previous != null) {
            previous.next().destroy();
        }
    }

    private void swapPlaying(Swap pending) {
        AudioFrame frame;
        long target;
        boolean moved;
        AudioPlayer next = pending.next();
        AudioTrack incoming = next.getPlayingTrack();
        AudioTrack current = this.player.getPlayingTrack();
        boolean bl = moved = current != null && !Objects.equals(current.getInfo().identifier, pending.from());
        if (incoming == null || moved || System.currentTimeMillis() - pending.since() > 20000L) {
            if (this.swap.compareAndSet(pending, null)) {
                next.destroy();
                pending.failed().run();
            }
            return;
        }
        long l = target = current == null ? -1L : pending.map().applyAsLong(this.positionOf(current) - 20L * (long)(this.lead.size() - 1));
        while ((frame = next.provide()) != null) {
            long at = frame.getTimecode();
            if (target >= 0L && at > target + 500L) {
                incoming.setPosition(target);
                return;
            }
            if (target >= 0L && at + 20L <= target) continue;
            if (!this.swap.compareAndSet(pending, null)) {
                return;
            }
            this.outgoing = current == null ? null : this.player;
            this.player = next;
            this.outLead.addAll(this.lead);
            this.lead.clear();
            this.lead.addLast(frame.getData());
            this.lastTrackId = incoming.getInfo().identifier;
            this.fadeFrames = 8;
            this.fadeDone = 0;
            this.gain = Math.pow(10.0, pending.gainDb() / 20.0);
            pending.done().run();
            return;
        }
    }

    private void swapPaused(Swap pending) {
        AudioPlayer next = pending.next();
        AudioTrack incoming = next.getPlayingTrack();
        if (incoming == null) {
            next.destroy();
            pending.failed().run();
            return;
        }
        AudioTrack current = this.player.getPlayingTrack();
        if (current != null) {
            incoming.setPosition(pending.map().applyAsLong(this.positionOf(current)));
        }
        next.setPaused(true);
        AudioPlayer old = this.player;
        this.player = next;
        this.lastTrackId = incoming.getInfo().identifier;
        this.gain = Math.pow(10.0, pending.gainDb() / 20.0);
        old.stopTrack();
        old.destroy();
        pending.done().run();
    }

    public void watchEnd(long leadMs, Runnable callback) {
        this.onNearEnd = callback;
        this.nearEndLeadMs = leadMs;
    }

    public void stage(AudioPlayer next, long fadeMs, String title, String author, BooleanSupplier stillValid, Runnable handoff) {
        Staged previous = this.staged.getAndSet(new Staged(next, fadeMs, title, author, stillValid, handoff));
        if (previous != null) {
            previous.next().destroy();
        }
    }

    public void dropStaged() {
        Staged previous = this.staged.getAndSet(null);
        if (previous != null) {
            previous.next().destroy();
        }
    }

    private void watchEnd() {
        Staged ready;
        AudioTrack track = this.player.getPlayingTrack();
        long leadMs = this.nearEndLeadMs;
        if (track == null || leadMs < 0L || track.getInfo().isStream) {
            return;
        }
        long duration = track.getDuration();
        if (duration <= 0L || duration == Long.MAX_VALUE) {
            return;
        }
        long remaining = duration - this.positionOf(track);
        if (this.nearEndFiredFor == track) {
            if (remaining > leadMs + 2000L) {
                this.nearEndFiredFor = null;
                this.dropStaged();
            }
        } else if (remaining <= leadMs && remaining > 1000L && this.outgoing == null) {
            this.nearEndFiredFor = track;
            Runnable callback = this.onNearEnd;
            if (callback != null) {
                callback.run();
            }
        }
        if ((ready = this.staged.get()) != null && this.outgoing == null && remaining <= ready.fadeMs()) {
            this.handOff(remaining);
        }
    }

    private void handOff(long remaining) {
        Staged next = this.staged.getAndSet(null);
        if (next == null) {
            return;
        }
        AudioTrack incoming = next.next().getPlayingTrack();
        if (incoming == null || remaining < 500L || !next.stillValid().getAsBoolean()) {
            next.next().destroy();
            return;
        }
        this.outgoing = this.player;
        this.player = next.next();
        this.outLead.addAll(this.lead);
        this.lead.clear();
        this.lastTrackId = incoming.getInfo().identifier;
        this.discTitle = next.title();
        this.discAuthor = next.author();
        this.gain = 1.0;
        this.fadeFrames = (int)Math.max(1L, Math.min(remaining, next.fadeMs()) / 20L);
        this.fadeDone = 0;
        this.player.setPaused(false);
        next.handoff().run();
    }

    private byte[] fade(byte[] in) {
        AudioFrame frame;
        byte[] out = this.outLead.pollFirst();
        if (out == null && (frame = this.outgoing.provide()) != null) {
            out = frame.getData();
        }
        double t = Math.min(1.0, (double)(this.fadeDone + 1) / (double)this.fadeFrames);
        byte[] mixed = AudioSession.mix(in, Math.sin(t * Math.PI / 2.0), out, Math.cos(t * Math.PI / 2.0));
        if (++this.fadeDone >= this.fadeFrames || out == null && this.outgoing.getPlayingTrack() == null) {
            this.endFade();
        }
        return mixed;
    }

    private byte[] level(byte[] data, byte[] next) {
        if (data == null || this.gain == 1.0 && this.applied == 1.0) {
            return data;
        }
        double peak = Math.max(AudioSession.peak(data), AudioSession.peak(next));
        double wanted = peak > 0.0 ? Math.min(this.gain, 31783.989999999998 / peak) : this.gain;
        double from = this.applied;
        double to = wanted < from ? wanted : Math.min(wanted, from * RELEASE);
        int samples = data.length / 2;
        byte[] out = new byte[data.length];
        int i = 0;
        while (i + 1 < data.length) {
            double g = from + (to - from) * (double)(i / 2 + 1) / (double)samples;
            int value = (int)Math.max(-32768L, Math.min(32767L, Math.round((double)AudioSession.sample(data, i) * g)));
            out[i] = (byte)value;
            out[i + 1] = (byte)(value >> 8);
            i += 2;
        }
        this.applied = Math.abs(to - 1.0) < 1.0E-4 && this.gain == 1.0 ? 1.0 : to;
        return out;
    }

    private static int peak(byte[] pcm) {
        if (pcm == null) {
            return 0;
        }
        int peak = 0;
        int i = 0;
        while (i + 1 < pcm.length) {
            peak = Math.max(peak, Math.abs(AudioSession.sample(pcm, i)));
            i += 2;
        }
        return peak;
    }

    private static byte[] mix(byte[] a, double gainA, byte[] b, double gainB) {
        if (a == null && b == null) {
            return null;
        }
        int length = Math.max(a == null ? 0 : a.length, b == null ? 0 : b.length);
        byte[] result = new byte[length];
        int i = 0;
        while (i + 1 < length) {
            long value = Math.round((double)AudioSession.sample(a, i) * gainA + (double)AudioSession.sample(b, i) * gainB);
            int clamped = (int)Math.max(-32768L, Math.min(32767L, value));
            result[i] = (byte)clamped;
            result[i + 1] = (byte)(clamped >> 8);
            i += 2;
        }
        return result;
    }

    private static int sample(byte[] pcm, int at) {
        if (pcm == null || at + 1 >= pcm.length) {
            return 0;
        }
        return pcm[at] & 0xFF | pcm[at + 1] << 8;
    }

    private void endFade() {
        AudioPlayer old = this.outgoing;
        if (old == null) {
            return;
        }
        this.outgoing = null;
        this.outLead.clear();
        old.stopTrack();
        old.destroy();
    }

    private void send(VoiceSession output, byte[] data) {
        try {
            output.sendFrame(data);
        }
        catch (RuntimeException e) {
            this.reportPumpFailure(e);
        }
    }

    private void reportPumpFailure(Throwable t) {
        long now = System.currentTimeMillis();
        if (now - this.lastPumpFailureMs < 60000L) {
            return;
        }
        this.lastPumpFailureMs = now;
        Main.getInstance().getLogger().log(Level.WARNING, "[CDisc] A jukebox audio frame could not be delivered; playback continues", t);
    }

    private boolean isCurrentStream() {
        AudioTrack track = this.player.getPlayingTrack();
        return track != null && track.getInfo().isStream;
    }

    private boolean trackChanged() {
        AudioTrack track = this.player.getPlayingTrack();
        if (track == null) {
            return false;
        }
        String id = track.getInfo().identifier;
        if (!Objects.equals(id, this.lastTrackId)) {
            this.lastTrackId = id;
            return true;
        }
        return false;
    }

    public AudioPlayer getPlayer() {
        return this.player;
    }

    public VoiceSession getVoiceSession() {
        return this.voiceSession;
    }

    public void replaceVoiceSession(VoiceSession fresh) {
        if (fresh == null || fresh == this.voiceSession) {
            return;
        }
        VoiceSession old = this.voiceSession;
        this.voiceSession = fresh;
        old.close();
    }

    public void addSpeakerOutput(VoiceSession output) {
        if (output != null) {
            this.speakerOutputs.add(output);
        }
    }

    public void removeSpeakerOutput(VoiceSession output) {
        if (output != null && this.speakerOutputs.remove(output)) {
            output.close();
        }
    }

    public List<VoiceSession> allOutputs() {
        ArrayList<VoiceSession> all = new ArrayList<VoiceSession>(this.speakerOutputs.size() + 1);
        all.add(this.voiceSession);
        all.addAll(this.speakerOutputs);
        return all;
    }

    public String getDiscTitle() {
        return this.discTitle;
    }

    public String getDiscAuthor() {
        return this.discAuthor;
    }

    String nfcTitle(String raw) {
        Nfc last = this.title;
        if (last != null && last.raw.equals(raw)) {
            return last.value;
        }
        this.title = last = new Nfc(raw, Normalizer.normalize(raw, Normalizer.Form.NFC));
        return last.value;
    }

    String nfcAuthor(String raw) {
        Nfc last = this.author;
        if (last != null && last.raw.equals(raw)) {
            return last.value;
        }
        this.author = last = new Nfc(raw, Normalizer.normalize(raw, Normalizer.Form.NFC));
        return last.value;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public void stop() {
        this.pump.shutdownNow();
        try {
            this.pump.awaitTermination(1L, TimeUnit.SECONDS);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        finally {
            this.dropStaged();
            Swap pending = this.swap.getAndSet(null);
            if (pending != null) {
                pending.next().destroy();
            }
            this.endFade();
            this.player.stopTrack();
            this.player.destroy();
            this.voiceSession.close();
            for (VoiceSession speaker : this.speakerOutputs) {
                speaker.close();
            }
            this.speakerOutputs.clear();
        }
    }

    private record Swap(AudioPlayer next, String from, LongUnaryOperator map, long since, double gainDb, Runnable done, Runnable failed) {
    }

    private record Staged(AudioPlayer next, long fadeMs, String title, String author, BooleanSupplier stillValid, Runnable handoff) {
    }

    private record Nfc(String raw, String value) {
    }
}

