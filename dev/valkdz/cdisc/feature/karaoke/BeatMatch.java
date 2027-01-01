/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.feature.karaoke;

import dev.valkdz.cdisc.feature.karaoke.Biquad;
import dev.valkdz.cdisc.feature.karaoke.Fft;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class BeatMatch {
    public static final int RATE = 8000;
    private static final int HOP = 80;
    private static final int MAX_LAG = 6000;
    private static final int WINDOW = 2000;
    private static final int AGREE = 10;
    private static final int APART = 50;
    private static final double MIN_SCORE = 0.3;
    private static final double MIN_MARGIN = 1.2;
    private static final double MIN_AGREEMENT = 0.6;
    private static final double MIN_SIMILARITY = 0.3;
    private static final int MAX_DRIFT_PERMILLE = 30;
    private static final double SAME_SPEED = 0.97;
    private static final double MIN_LOUDNESS = 0.85;
    private static final int LOUDNESS_SLACK = 2;

    private BeatMatch() {
    }

    public static Result compare(float[] original, float[] candidate) {
        float[] a = BeatMatch.onsets(original);
        float[] raw = BeatMatch.onsets(candidate);
        if (a.length < 2000 || raw.length < 2000) {
            return new Result(false, false, 0L, 1.0, 0.0, 0.0, 0.0, 0.0, 0.0);
        }
        double speed = BeatMatch.speedOf(a, raw);
        float[] b = speed == 1.0 ? raw : BeatMatch.stretch(raw, speed);
        Fft.Spectrum spectrum = Fft.Spectrum.of(a, Fft.size(a.length + b.length + 1));
        Peak global = BeatMatch.peak(Fft.correlate(spectrum, b, 6000), b.length);
        ArrayList<Double> windowScores = new ArrayList<Double>();
        ArrayList<Integer> windowLags = new ArrayList<Integer>();
        int agreeing = 0;
        int from = 0;
        while (from + 2000 <= b.length) {
            double energy = 0.0;
            for (int i = from; i < from + 2000; ++i) {
                energy += (double)(b[i] * b[i]);
            }
            if (!(energy / 2000.0 < 0.2)) {
                Peak window = BeatMatch.best(a, b, from, from + 2000);
                windowScores.add(window.score);
                windowLags.add(window.lag);
                if (Math.abs(window.lag - global.lag) <= 10) {
                    ++agreeing;
                }
            }
            from += 2000;
        }
        int counted = windowScores.size();
        double margin = global.second <= 0.0 ? Double.MAX_VALUE : global.score / global.second;
        double agreement = counted == 0 ? 0.0 : (double)agreeing / (double)counted;
        double similarity = counted == 0 ? 0.0 : BeatMatch.median(windowScores);
        double loudness = BeatMatch.loudnessMatch(BeatMatch.loudness(original), BeatMatch.stretch(BeatMatch.loudness(candidate), speed), global.lag);
        boolean aligned = global.score >= 0.3 && margin >= 1.2 && agreement >= 0.6 || loudness >= 0.85;
        boolean sameSong = aligned || similarity >= 0.3 && BeatMatch.twoAgree(windowLags);
        return new Result(aligned, sameSong, (long)global.lag * 10L, speed, global.score, margin, agreement, similarity, loudness);
    }

    static float[] loudness(float[] pcm) {
        int frames = pcm.length / 80;
        float[] out = new float[frames];
        for (int f = 0; f < frames; ++f) {
            double energy = 0.0;
            for (int i = f * 80; i < (f + 1) * 80; ++i) {
                energy += (double)(pcm[i] * pcm[i]);
            }
            out[f] = (float)Math.log1p(1000.0 * energy / 80.0);
        }
        return out;
    }

    static double loudnessMatch(float[] a, float[] b, int lag) {
        double best = 0.0;
        for (int d = -2; d <= 2; ++d) {
            int from = Math.max(0, -(lag + d));
            int to = Math.min(b.length, a.length - (lag + d));
            if (to - from < 2000) continue;
            double sa = 0.0;
            double sb = 0.0;
            for (int k = from; k < to; ++k) {
                sa += (double)a[k + lag + d];
                sb += (double)b[k];
            }
            double ma = sa / (double)(to - from);
            double mb = sb / (double)(to - from);
            double cross = 0.0;
            double va = 0.0;
            double vb = 0.0;
            for (int k = from; k < to; ++k) {
                double x = (double)a[k + lag + d] - ma;
                double y = (double)b[k] - mb;
                cross += x * y;
                va += x * x;
                vb += y * y;
            }
            if (!(va > 0.0) || !(vb > 0.0)) continue;
            best = Math.max(best, cross / Math.sqrt(va * vb));
        }
        return best;
    }

    static double speedOf(float[] a, float[] b) {
        float[] coarseA = BeatMatch.coarse(a);
        Fft.Spectrum coarse = Fft.Spectrum.of(coarseA, Fft.size(coarseA.length + b.length / 2 + b.length / 50 + 1));
        double bestSpeed = 1.0;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int permille = -30; permille <= 30; ++permille) {
            double speed = 1.0 + (double)permille / 1000.0;
            float[] stretched = BeatMatch.coarse(BeatMatch.stretch(b, speed));
            double score = BeatMatch.peak((double[])Fft.correlate((Fft.Spectrum)coarse, (float[])stretched, (int)3000), (int)stretched.length).score;
            if (!(score > bestScore)) continue;
            bestScore = score;
            bestSpeed = speed;
        }
        Fft.Spectrum fine = Fft.Spectrum.of(a, Fft.size(a.length + b.length + b.length / 25 + 1));
        double atOne = BeatMatch.peak((double[])Fft.correlate((Fft.Spectrum)fine, (float[])b, (int)6000), (int)b.length).score;
        double refined = 1.0;
        double refinedScore = atOne;
        for (int step = -5; step <= 5; ++step) {
            double speed = bestSpeed + (double)step * 2.0E-4;
            if (Math.abs(speed - 1.0) < 1.0E-9 || Math.abs(speed - 1.0) > 0.030000001) continue;
            float[] stretched = BeatMatch.stretch(b, speed);
            double score = BeatMatch.peak((double[])Fft.correlate((Fft.Spectrum)fine, (float[])stretched, (int)6000), (int)stretched.length).score;
            if (!(score > refinedScore)) continue;
            refinedScore = score;
            refined = speed;
        }
        return atOne >= refinedScore * 0.97 ? 1.0 : refined;
    }

    static float[] stretch(float[] x, double speed) {
        float[] out = new float[(int)((double)x.length * speed)];
        for (int k = 0; k < out.length; ++k) {
            double at = (double)k / speed;
            int i = (int)at;
            if (i + 1 >= x.length) {
                out[k] = x[x.length - 1];
                continue;
            }
            double t = at - (double)i;
            out[k] = (float)((double)x[i] * (1.0 - t) + (double)x[i + 1] * t);
        }
        return out;
    }

    private static float[] coarse(float[] x) {
        float[] half = new float[x.length / 2];
        for (int i = 0; i < half.length; ++i) {
            half[i] = x[2 * i] + x[2 * i + 1];
        }
        float[] out = new float[half.length];
        for (int i = 0; i < half.length; ++i) {
            float sum = half[i];
            if (i > 0) {
                sum += half[i - 1];
            }
            if (i + 1 < half.length) {
                sum += half[i + 1];
            }
            out[i] = sum;
        }
        return out;
    }

    private static boolean twoAgree(List<Integer> lags) {
        for (int i = 0; i < lags.size(); ++i) {
            for (int j = i + 1; j < lags.size(); ++j) {
                if (Math.abs(lags.get(i) - lags.get(j)) > 10) continue;
                return true;
            }
        }
        return false;
    }

    private static double median(List<Double> values) {
        ArrayList<Double> sorted = new ArrayList<Double>(values);
        Collections.sort(sorted);
        int mid = sorted.size() / 2;
        return sorted.size() % 2 == 1 ? (Double)sorted.get(mid) : ((Double)sorted.get(mid - 1) + (Double)sorted.get(mid)) / 2.0;
    }

    static float[] onsets(float[] pcm) {
        Biquad first = Biquad.lowPass(400.0, 8000);
        Biquad second = Biquad.lowPass(400.0, 8000);
        int frames = pcm.length / 80;
        float[] out = new float[frames];
        double previous = 0.0;
        for (int f = 0; f < frames; ++f) {
            double energy = 0.0;
            for (int i = f * 80; i < (f + 1) * 80; ++i) {
                double low = second.apply(first.apply(pcm[i]));
                energy += low * low;
            }
            double level = Math.log1p(100.0 * energy / 80.0);
            out[f] = (float)Math.max(0.0, level - previous);
            previous = level;
        }
        double mean = 0.0;
        for (float v : out) {
            mean += (double)v;
        }
        mean /= (double)Math.max(1, frames);
        double variance = 0.0;
        for (float v : out) {
            variance += ((double)v - mean) * ((double)v - mean);
        }
        double deviation = Math.sqrt(variance / (double)Math.max(1, frames)) + 1.0E-9;
        for (int f = 0; f < frames; ++f) {
            out[f] = (float)(((double)out[f] - mean) / deviation);
        }
        return out;
    }

    private static Peak peak(double[] sums, int length) {
        int maxLag = (sums.length - 1) / 2;
        int bestIndex = 0;
        for (int i = 1; i < sums.length; ++i) {
            if (!(sums[i] > sums[bestIndex])) continue;
            bestIndex = i;
        }
        double second = 0.0;
        for (int i = 0; i < sums.length; ++i) {
            if (Math.abs(i - bestIndex) <= 50) continue;
            second = Math.max(second, sums[i]);
        }
        return new Peak(bestIndex - maxLag, sums[bestIndex] / (double)length, second / (double)length);
    }

    private static Peak best(float[] a, float[] b, int from, int to) {
        double[] scores = new double[12001];
        int bestIndex = 0;
        for (int lag = -6000; lag <= 6000; ++lag) {
            int start = Math.max(from, -lag);
            int end = Math.min(to, a.length - lag);
            double sum = 0.0;
            for (int i = start; i < end; ++i) {
                sum += (double)(a[i + lag] * b[i]);
            }
            scores[lag + 6000] = sum / (double)(to - from);
            if (!(scores[lag + 6000] > scores[bestIndex])) continue;
            bestIndex = lag + 6000;
        }
        double second = 0.0;
        for (int i = 0; i < scores.length; ++i) {
            if (Math.abs(i - bestIndex) <= 50) continue;
            second = Math.max(second, scores[i]);
        }
        return new Peak(bestIndex - 6000, scores[bestIndex], second);
    }

    public record Result(boolean aligned, boolean sameSong, long offsetMs, double speed, double score, double margin, double agreement, double similarity, double loudness) {
        public long toCandidate(long originalMs) {
            return Math.round((double)(originalMs - this.offsetMs) / this.speed);
        }

        public long toOriginal(long candidateMs) {
            return Math.round((double)candidateMs * this.speed) + this.offsetMs;
        }
    }

    private record Peak(int lag, double score, double second) {
    }
}

