/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.feature.karaoke;

import dev.valkdz.cdisc.audio.player.AudioEventAdapter;
import dev.valkdz.cdisc.audio.player.AudioPlayer;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.player.LoadException;
import dev.valkdz.cdisc.feature.karaoke.Biquad;
import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class PcmDigest {
    private static final int STEP = 6;
    private static final int MIN_SAMPLES = 240000;
    private static final double VOICE_DROP_DB = 2.0;
    private static final double CENTER_DROP_DB = 1.0;
    private static final double MONO_DB = -20.0;
    private static final double SILENCE_DB = -70.0;
    private static final double MAX_GAIN_DB = 9.0;

    private PcmDigest() {
    }

    static double loudness(float[] pcm) {
        int block = 3200;
        int blocks = pcm.length / block;
        if (blocks == 0) {
            return -70.0;
        }
        double[] energy = new double[blocks];
        for (int b = 0; b < blocks; ++b) {
            double sum = 0.0;
            for (int i = b * block; i < (b + 1) * block; ++i) {
                sum += (double)(pcm[i] * pcm[i]);
            }
            energy[b] = sum / (double)block;
        }
        double heard = PcmDigest.gatedMean(energy, Math.pow(10.0, -7.0));
        if (heard <= 0.0) {
            return -70.0;
        }
        double loud = PcmDigest.gatedMean(energy, heard / 10.0);
        return 10.0 * Math.log10(loud > 0.0 ? loud : heard);
    }

    public static double gainDb(Digest original, Digest cut) {
        double gain = original.loudnessDb() - cut.loudnessDb();
        return Math.max(-9.0, Math.min(9.0, gain));
    }

    private static double gatedMean(double[] energy, double above) {
        double sum = 0.0;
        int count = 0;
        for (double e : energy) {
            if (e <= above) continue;
            sum += e;
            ++count;
        }
        return count == 0 ? 0.0 : sum / (double)count;
    }

    public static float[] decode(AudioTrack track, long maxMs, long timeoutMs) throws IOException, InterruptedException {
        return PcmDigest.read(track, maxMs, timeoutMs).pcm();
    }

    public static boolean vocalsTakenOut(Digest original, Digest other) {
        double voice = PcmDigest.db(other.voiceMid() / original.voiceMid());
        double sides = PcmDigest.db(other.voiceSide() / original.voiceSide());
        double bass = PcmDigest.db(other.bass() / original.bass());
        boolean stereo = PcmDigest.db(original.voiceSide() / original.voiceMid()) > -20.0;
        return voice - bass <= -2.0 && (!stereo || sides - voice >= 1.0);
    }

    private static double db(double ratio) {
        return 10.0 * Math.log10(Math.max(ratio, 1.0E-12));
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     * Unable to fully structure code
     */
    public static Digest read(AudioTrack track, long maxMs, long timeoutMs) throws IOException, InterruptedException {
        length = track.getDuration();
        wanted = length > 0L && length != 0x7FFFFFFFFFFFFFFFL ? Math.min(maxMs, length + 5000L) : maxMs;
        out = new float[(int)(wanted * 8000L / 1000L)];
        filled = 0;
        filters = new Biquad[]{PcmDigest.lowPass(), PcmDigest.lowPass(), PcmDigest.lowPass(), PcmDigest.lowPass()};
        voiceMid = PcmDigest.voiceBand();
        voiceSide = PcmDigest.voiceBand();
        bass = new Biquad[]{Biquad.lowPass(180.0, 8000), Biquad.lowPass(180.0, 8000)};
        midEnergy = 0.0;
        sideEnergy = 0.0;
        bassEnergy = 0.0;
        player = new AudioPlayer();
        failure = new LoadException[1];
        player.addListener(new AudioEventAdapter(){

            @Override
            public void onTrackException(AudioPlayer p, AudioTrack t, LoadException e) {
                failure[0] = e;
            }
        });
        deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        try {
            player.playTrack(track);
            block5: while (true) {
                if ((remaining = deadline - System.nanoTime()) <= 0L) {
                    throw new IOException("Decoding took longer than " + timeoutMs / 1000L + " s");
                }
                try {
                    frame = player.provide(Math.min(remaining, TimeUnit.SECONDS.toNanos(5L)), TimeUnit.NANOSECONDS);
                }
                catch (TimeoutException e) {
                    continue;
                }
                if (frame == null) {
                    if (player.getPlayingTrack() != null) continue;
                    break;
                }
                at = (int)Math.min((long)out.length, frame.getTimecode() * 8000L / 1000L);
                if (at >= out.length) {
                    break;
                }
                data = frame.getData();
                i = 0;
                s = 0;
                while (true) {
                    if (i + 3 >= data.length) continue block5;
                    l = filters[1].apply(filters[0].apply(PcmDigest.sample(data, i)));
                    r = filters[3].apply(filters[2].apply(PcmDigest.sample(data, i + 2)));
                    if (s % 6 == 0) {
                        index = at + s / 6;
                        if (index < out.length) ** break;
                        continue block5;
                        mid = (l + r) / 2.0;
                        out[index] = (float)mid;
                        filled = Math.max(filled, index + 1);
                        v = voiceMid[1].apply(voiceMid[0].apply(mid));
                        w = voiceSide[1].apply(voiceSide[0].apply((l - r) / 2.0));
                        b = bass[1].apply(bass[0].apply(mid));
                        midEnergy += v * v;
                        sideEnergy += w * w;
                        bassEnergy += b * b;
                    }
                    i += 4;
                    ++s;
                }
                break;
            }
        }
        finally {
            player.destroy();
        }
        if (filled < 240000) {
            why = failure[0] != null ? failure[0].getMessage() : "only " + filled / 8000 + " s decoded";
            throw new IOException((String)why, failure[0]);
        }
        return new Digest(Arrays.copyOf(out, filled), midEnergy, sideEnergy, bassEnergy);
    }

    private static double sample(byte[] data, int at) {
        return (double)((short)(data[at] & 0xFF | data[at + 1] << 8)) / 32768.0;
    }

    private static Biquad lowPass() {
        return Biquad.lowPass(3600.0, 48000);
    }

    private static Biquad[] voiceBand() {
        return new Biquad[]{Biquad.highPass(300.0, 8000), Biquad.lowPass(3400.0, 8000)};
    }

    public record Digest(float[] pcm, double voiceMid, double voiceSide, double bass) {
        public double loudnessDb() {
            return PcmDigest.loudness(this.pcm);
        }
    }
}

