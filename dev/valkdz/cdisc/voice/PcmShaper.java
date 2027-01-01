/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.voice;

import dev.valkdz.cdisc.feature.speaker.SpeakerSettings;

public final class PcmShaper {
    private PcmShaper() {
    }

    public static short[] toSamples(byte[] littleEndian, SpeakerSettings.Channel channel, int volume) {
        int total = littleEndian.length / 2;
        double gain = (double)volume / 100.0;
        if (channel == SpeakerSettings.Channel.STEREO) {
            short[] samples = new short[total];
            for (int i = 0; i < total; ++i) {
                samples[i] = PcmShaper.scale(PcmShaper.read(littleEndian, i), gain);
            }
            return samples;
        }
        short[] mono = new short[total / 2];
        for (int i = 0; i < mono.length; ++i) {
            int left = PcmShaper.read(littleEndian, i * 2);
            int right = PcmShaper.read(littleEndian, i * 2 + 1);
            int value = switch (channel) {
                case SpeakerSettings.Channel.LEFT -> left;
                case SpeakerSettings.Channel.RIGHT -> right;
                default -> (left + right) / 2;
            };
            mono[i] = PcmShaper.scale(value, gain);
        }
        return mono;
    }

    private static int read(byte[] littleEndian, int index) {
        return littleEndian[index * 2] & 0xFF | littleEndian[index * 2 + 1] << 8;
    }

    private static short scale(int sample, double gain) {
        if (gain >= 1.0) {
            return (short)sample;
        }
        return (short)Math.max(-32768L, Math.min(32767L, Math.round((double)sample * gain)));
    }
}

