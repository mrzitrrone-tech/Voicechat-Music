/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.feature.karaoke;

import dev.valkdz.cdisc.feature.karaoke.BeatMatch;
import dev.valkdz.cdisc.feature.karaoke.Fft;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.function.IntToDoubleFunction;

public final class VocalDiff {
    private static final int RATE = 8000;
    private static final int SIZE = 512;
    private static final int HOP = 160;
    private static final int LOW_BIN = (int)Math.ceil(19.2);
    private static final int HIGH_BIN = (int)Math.floor(217.6);
    private static final int BINS = HIGH_BIN - LOW_BIN + 1;
    private static final double LOUD = 0.35;
    private static final double SPREAD = 6.0;
    private static final int MIN_FRAMES = 5;
    private static final double STEADY = 0.8;
    private static final double BLEEP_SHARE = 0.75;
    private static final double BLEEP_GAP = 0.3;
    private static final double REVERSED_SHARE = 0.7;
    private static final int MIRROR_SLACK = 3;
    private static final int MERGE_GAP = 8;
    private static final double FLOOR = 0.01;
    private static final double MIN_APART = 0.25;

    private VocalDiff() {
    }

    public static Reference reference(float[] first) {
        return new Reference(VocalDiff.spectrum(first));
    }

    public static List<Spot> spots(float[] first, float[] second, long offsetMs, double speed) {
        return VocalDiff.spots(VocalDiff.reference(first), second, offsetMs, speed);
    }

    public static List<Spot> spots(Reference first, float[] second, long offsetMs, double speed) {
        Spectrum a = first.spectrum;
        double offset = (double)(offsetMs * 8000L) / 1000.0;
        float[] stretched = speed == 1.0 ? second : BeatMatch.stretch(second, speed);
        Pairing resampled = Pairing.at(a, stretched, i -> (double)(i * 160) - offset);
        if (speed == 1.0) {
            return resampled == null ? List.of() : resampled.spots();
        }
        Pairing kept = Pairing.at(a, second, i -> ((double)(i * 160) - offset) / speed);
        Pairing better = kept == null || resampled != null && resampled.base <= kept.base ? resampled : kept;
        return better == null ? List.of() : better.spots();
    }

    private static Tone tone(Spectrum s, int[] frames, int from, int to) {
        int[] strongest = new int[to - from];
        double[] shares = new double[to - from];
        for (int i = from; i < to; ++i) {
            float[] row = s.log[frames[i]];
            double[] energy = new double[BINS];
            double total = 0.0;
            int top = 0;
            for (int k = 0; k < BINS; ++k) {
                energy[k] = Math.pow(10.0, 2.0f * row[k]);
                total += energy[k];
                if (!(energy[k] > energy[top])) continue;
                top = k;
            }
            double near = 0.0;
            for (int k = Math.max(0, top - 2); k <= Math.min(BINS - 1, top + 2); ++k) {
                near += energy[k];
            }
            shares[i - from] = total > 0.0 ? near / total : 0.0;
            strongest[i - from] = top;
        }
        int[] sorted = (int[])strongest.clone();
        Arrays.sort(sorted);
        int mode = sorted[sorted.length / 2];
        int held = 0;
        for (int top : strongest) {
            if (Math.abs(top - mode) > 1) continue;
            ++held;
        }
        return new Tone(VocalDiff.percentile(shares, 0.5), (double)held >= 0.8 * (double)strongest.length);
    }

    private static Spectrum spectrum(float[] pcm) {
        double[] centers = new double[pcm.length / 160 + 1];
        for (int f = 0; f < centers.length; ++f) {
            centers[f] = f * 160;
        }
        return VocalDiff.spectrum(pcm, centers);
    }

    private static Spectrum spectrum(float[] pcm, double[] centers) {
        int frames = centers.length;
        float[][] log = new float[frames][BINS];
        float[] level = new float[frames];
        double[] window = new double[512];
        for (int i = 0; i < 512; ++i) {
            window[i] = 0.5 - 0.5 * Math.cos(Math.PI * 2 * (double)i / 511.0);
        }
        double[] re = new double[512];
        double[] im = new double[512];
        for (int f = 0; f < frames; ++f) {
            int start = (int)Math.round(centers[f]) - 256;
            for (int i = 0; i < 512; ++i) {
                int at = start + i;
                re[i] = at >= 0 && at < pcm.length ? (double)pcm[at] * window[i] : 0.0;
                im[i] = 0.0;
            }
            Fft.transform(re, im, false);
            double band = 0.0;
            for (int k = 0; k < BINS; ++k) {
                double magnitude = Math.hypot(re[LOW_BIN + k], im[LOW_BIN + k]);
                log[f][k] = (float)Math.log10(magnitude + 0.01);
                band += magnitude;
            }
            level[f] = (float)(20.0 * Math.log10(band + 1.0E-9));
        }
        return new Spectrum(log, level);
    }

    private static double[] average5(double[] x) {
        double[] out = new double[x.length];
        for (int i = 0; i < x.length; ++i) {
            double sum = 0.0;
            for (int k = -2; k <= 2; ++k) {
                int j = i + k;
                if (j < 0 || j >= x.length) continue;
                sum += x[j];
            }
            out[i] = sum / 5.0;
        }
        return out;
    }

    private static double median(List<Double> values) {
        double[] x = new double[values.size()];
        for (int i = 0; i < x.length; ++i) {
            x[i] = values.get(i);
        }
        return VocalDiff.percentile(x, 0.5);
    }

    private static double percentile(double[] x, double p) {
        double[] sorted = (double[])x.clone();
        Arrays.sort(sorted);
        return sorted[(int)Math.min((long)(sorted.length - 1), Math.round(p * (double)(sorted.length - 1)))];
    }

    public static final class Reference {
        private final Spectrum spectrum;

        private Reference(Spectrum spectrum) {
            this.spectrum = spectrum;
        }
    }

    private record Spectrum(float[][] log, float[] level) {
        int frames() {
            return this.level.length;
        }
    }

    private static final class Pairing {
        final Spectrum a;
        final Spectrum b;
        final int[] first;
        final int[] second;
        final double[] medianA = new double[BINS];
        final double[] medianB = new double[BINS];
        final double[] smooth;
        final double[] levelA;
        final double[] levelB;
        final boolean[] loud;
        final double base;
        final double threshold;
        final double gain;

        private Pairing(Spectrum a, Spectrum b, int[] first, int[] second) {
            int i;
            this.a = a;
            this.b = b;
            this.first = first;
            this.second = second;
            int n = first.length;
            double[] column = new double[n];
            for (int k = 0; k < BINS; ++k) {
                for (i = 0; i < n; ++i) {
                    column[i] = a.log[first[i]][k];
                }
                this.medianA[k] = VocalDiff.percentile(column, 0.5);
                for (i = 0; i < n; ++i) {
                    column[i] = b.log[second[i]][k];
                }
                this.medianB[k] = VocalDiff.percentile(column, 0.5);
            }
            double[] apart = new double[n];
            this.levelA = new double[n];
            this.levelB = new double[n];
            for (i = 0; i < n; ++i) {
                apart[i] = this.apart(first[i], second[i]);
                this.levelA[i] = a.level[first[i]];
                this.levelB[i] = b.level[second[i]];
            }
            this.smooth = VocalDiff.average5(apart);
            double quietA = VocalDiff.percentile(this.levelA, 0.35);
            double quietB = VocalDiff.percentile(this.levelB, 0.35);
            this.loud = new boolean[n];
            ArrayList<Double> heard = new ArrayList<Double>();
            ArrayList<Double> gains = new ArrayList<Double>();
            for (int i2 = 0; i2 < n; ++i2) {
                boolean bl = this.loud[i2] = this.levelA[i2] > quietA || this.levelB[i2] > quietB;
                if (!this.loud[i2]) continue;
                heard.add(this.smooth[i2]);
                gains.add(this.levelA[i2] - this.levelB[i2]);
            }
            if (heard.isEmpty()) {
                this.base = Double.MAX_VALUE;
                this.threshold = Double.MAX_VALUE;
                this.gain = 0.0;
                return;
            }
            this.base = VocalDiff.median(heard);
            ArrayList<Double> deviations = new ArrayList<Double>(heard.size());
            Iterator iterator = heard.iterator();
            while (iterator.hasNext()) {
                double v = (Double)iterator.next();
                deviations.add(Math.abs(v - this.base));
            }
            this.threshold = this.base + 6.0 * VocalDiff.median(deviations);
            this.gain = VocalDiff.median(gains);
        }

        static Pairing at(Spectrum a, float[] pcm, IntToDoubleFunction centerOf) {
            ArrayList<Integer> firsts = new ArrayList<Integer>();
            ArrayList<Double> centers = new ArrayList<Double>();
            for (int i = 0; i < a.frames(); ++i) {
                double center = centerOf.applyAsDouble(i);
                if (center < 0.0 || center >= (double)pcm.length) continue;
                firsts.add(i);
                centers.add(center);
            }
            if (firsts.size() < 20) {
                return null;
            }
            Spectrum b = VocalDiff.spectrum(pcm, centers.stream().mapToDouble(Double::doubleValue).toArray());
            int[] seconds = new int[firsts.size()];
            for (int k = 0; k < seconds.length; ++k) {
                seconds[k] = k;
            }
            return new Pairing(a, b, firsts.stream().mapToInt(Integer::intValue).toArray(), seconds);
        }

        double apart(int fa, int fb) {
            float[] x = this.a.log[fa];
            float[] y = this.b.log[fb];
            double sum = 0.0;
            for (int k = 0; k < BINS; ++k) {
                sum += Math.abs((double)x[k] - this.medianA[k] - ((double)y[k] - this.medianB[k]));
            }
            return sum / (double)BINS;
        }

        List<Spot> spots() {
            double limit = Math.max(this.threshold, 0.25);
            ArrayList<Spot> spots = new ArrayList<Spot>();
            int n = this.first.length;
            int i = 0;
            while (i < n) {
                if (this.smooth[i] <= limit || !this.loud[i]) {
                    ++i;
                    continue;
                }
                int last = i;
                int counted = 0;
                double strength = 0.0;
                double level = 0.0;
                for (int k = i; k < n && k - last <= 8; ++k) {
                    if (this.smooth[k] <= limit) continue;
                    strength = Math.max(strength, this.smooth[k]);
                    level += this.levelA[k] - this.levelB[k];
                    ++counted;
                    last = k;
                }
                int end = last + 1;
                if (counted >= 5) {
                    spots.add(new Spot((long)this.first[i] * 20L, (long)(end - i) * 20L, strength, level / (double)counted - this.gain, this.edit(i, end)));
                }
                i = end;
            }
            return spots;
        }

        private Edit edit(int from, int to) {
            Tone toneB;
            Tone toneA = VocalDiff.tone(this.a, this.first, from, to);
            if (toneA.bleep(toneB = VocalDiff.tone(this.b, this.second, from, to))) {
                return Edit.BLEEP_FIRST;
            }
            if (toneB.bleep(toneA)) {
                return Edit.BLEEP_SECOND;
            }
            if (to - from < 10) {
                return Edit.NONE;
            }
            double forward = 0.0;
            for (int i = from; i < to; ++i) {
                forward += this.apart(this.first[i], this.second[i]);
            }
            double backward = Double.MAX_VALUE;
            for (int centre = -3; centre <= 3; ++centre) {
                double sum = 0.0;
                for (int i = from; i < to; ++i) {
                    int mirrored = Math.max(0, Math.min(this.second.length - 1, to - 1 - (i - from) + centre));
                    sum += this.apart(this.first[i], this.second[mirrored]);
                }
                backward = Math.min(backward, sum);
            }
            return backward < forward * 0.7 ? Edit.REVERSED : Edit.NONE;
        }
    }

    private record Tone(double share, boolean steady) {
        boolean bleep(Tone other) {
            return this.steady && this.share >= 0.75 && this.share - other.share >= 0.3;
        }
    }

    public record Spot(long atMs, long lengthMs, double strength, double levelDb, Edit edit) {
        public Spot(long atMs, long lengthMs, double strength, double levelDb) {
            this(atMs, lengthMs, strength, levelDb, Edit.NONE);
        }
    }

    public static enum Edit {
        NONE,
        BLEEP_FIRST,
        BLEEP_SECOND,
        REVERSED;

    }
}

