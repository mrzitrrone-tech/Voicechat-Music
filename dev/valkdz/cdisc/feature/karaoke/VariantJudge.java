/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.feature.karaoke;

import dev.valkdz.cdisc.feature.karaoke.BeatMatch;
import dev.valkdz.cdisc.feature.karaoke.VariantFinder;
import dev.valkdz.cdisc.feature.karaoke.VocalDiff;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class VariantJudge {
    private static final long WORD_MS = 3000L;
    private static final int MAX_SPOTS = 30;
    private static final double MAX_SHARE = 0.1;
    private static final double MUTED_DB = -4.0;
    private static final double SILENT_DB = 30.0;
    private static final long NEAR_MS = 500L;
    private static final int TAKE_SPOTS = 5;
    private static final long TAKE_MS = 8000L;
    private static final int OUTVOTE = 3;
    private static final int OTHER_UPLOADERS = 2;
    private static final long INTRO_MS = 400L;
    private static final long SAME_START_MS = 250L;

    private VariantJudge() {
    }

    public static Verdict judge(List<Heard> heard, long durationMs, String originalAuthor) {
        List<Span> takes = VariantJudge.takes(heard);
        List<Heard> comparable = heard.stream().filter(h -> VariantJudge.comparable(h, takes, durationMs) && !VariantJudge.censoredItself(h, takes)).toList();
        HashSet<String> originalSide = new HashSet<String>();
        originalSide.add(VariantJudge.uploader(originalAuthor));
        for (Heard h2 : comparable) {
            if (!VariantJudge.words(h2, takes).isEmpty()) continue;
            originalSide.add(VariantJudge.uploader(h2.hit().author()));
        }
        Heard uncensored = comparable.stream().filter(h -> !VariantJudge.words(h, takes).isEmpty()).filter(h -> VariantJudge.originalEdited(h, takes) || VariantJudge.outvoted(h, comparable, takes, originalSide.size())).max(Comparator.comparingDouble(VariantJudge::preference)).orElse(null);
        if (uncensored != null) {
            List<VocalDiff.Spot> words = VariantJudge.words(uncensored, takes);
            return new Verdict(uncensored, null, words.size(), VariantJudge.starts(words));
        }
        Heard other = comparable.stream().filter(h -> !VariantJudge.words(h, takes).isEmpty()).filter(h -> VariantJudge.uploaders(h, comparable, takes).size() >= 2 || VariantJudge.words(h, takes).stream().anyMatch(s -> s.edit() == VocalDiff.Edit.REVERSED)).max(Comparator.comparingDouble(h -> VariantJudge.uploaders(h, comparable, takes).size()).thenComparingDouble(VariantJudge::preference)).orElse(null);
        return other == null ? Verdict.CLEAN : new Verdict(null, other, 0, VariantJudge.starts(VariantJudge.words(other, takes)));
    }

    static boolean comparable(Heard h, List<Span> takes, long durationMs) {
        if (!h.match().aligned()) {
            return false;
        }
        List<VocalDiff.Spot> words = VariantJudge.words(h, takes);
        long changed = 0L;
        for (VocalDiff.Spot spot : words) {
            changed += spot.lengthMs();
        }
        long longer = h.spots().stream().filter(s -> s.lengthMs() > 3000L).count();
        return words.size() <= 30 && longer <= 2L && (durationMs <= 0L || (double)changed <= (double)durationMs * 0.1);
    }

    static List<Span> takes(List<Heard> heard) {
        ArrayList<Span> spans = new ArrayList<Span>();
        for (Heard h : heard) {
            List<VocalDiff.Spot> sung = h.spots().stream().filter(s -> s.levelDb() > -4.0 && s.levelDb() < 4.0).toList();
            int i = 0;
            while (i + 5 - 1 < sung.size()) {
                VocalDiff.Spot first = sung.get(i);
                VocalDiff.Spot last = sung.get(i + 5 - 1);
                if (last.atMs() - first.atMs() <= 8000L) {
                    int end = i + 5 - 1;
                    while (end + 1 < sung.size() && sung.get(end + 1).atMs() - sung.get(end).atMs() <= 4000L) {
                        ++end;
                    }
                    VocalDiff.Spot tail = sung.get(end);
                    spans.add(new Span(first.atMs() - 1000L, tail.atMs() + tail.lengthMs() + 1000L));
                    i = end;
                }
                ++i;
            }
        }
        return spans;
    }

    private static List<VocalDiff.Spot> words(Heard h, List<Span> takes) {
        return h.spots().stream().filter(s -> s.lengthMs() <= 3000L && Math.abs(s.levelDb()) <= 30.0).filter(s -> takes.stream().noneMatch(t -> s.atMs() >= t.from() && s.atMs() <= t.to())).toList();
    }

    private static boolean originalEdited(Heard h, List<Span> takes) {
        List<VocalDiff.Spot> words = VariantJudge.words(h, takes);
        long marked = words.stream().filter(s -> s.levelDb() <= -4.0 || s.edit() == VocalDiff.Edit.BLEEP_FIRST).count();
        return marked * 2L >= (long)words.size();
    }

    private static boolean censoredItself(Heard h, List<Span> takes) {
        List<VocalDiff.Spot> words = VariantJudge.words(h, takes);
        long marked = words.stream().filter(s -> s.levelDb() >= 4.0 || s.edit() == VocalDiff.Edit.BLEEP_SECOND).count();
        return !words.isEmpty() && marked * 2L > (long)words.size();
    }

    private static boolean outvoted(Heard h, List<Heard> comparable, List<Span> takes, int originalSide) {
        int against = VariantJudge.uploaders(h, comparable, takes).size();
        return against >= 3 && against >= 2 * originalSide;
    }

    private static Set<String> uploaders(Heard h, List<Heard> comparable, List<Span> takes) {
        List<VocalDiff.Spot> mine = VariantJudge.words(h, takes);
        HashSet<String> names = new HashSet<String>();
        for (Heard other : comparable) {
            List<VocalDiff.Spot> theirs = VariantJudge.words(other, takes);
            if (theirs.isEmpty() || VariantJudge.shared(mine, theirs) * 2 < mine.size() || VariantJudge.shared(theirs, mine) * 2 < theirs.size()) continue;
            names.add(VariantJudge.uploader(other.hit().author()));
        }
        return names;
    }

    public static BeatMatch.Result release(List<Heard> heard) {
        List<Heard> later = heard.stream().filter(h -> h.match().aligned() && h.match().speed() == 1.0 && h.match().offsetMs() >= 400L).toList();
        Heard best = null;
        int bestVotes = 0;
        for (Heard h2 : later) {
            List<Heard> together = later.stream().filter(o -> Math.abs(o.match().offsetMs() - h2.match().offsetMs()) <= 250L).toList();
            HashSet<String> names = new HashSet<String>();
            boolean topic = false;
            for (Heard o2 : together) {
                names.add(VariantJudge.uploader(o2.hit().author()));
                topic |= VariantJudge.isTopic(o2.hit().author());
            }
            if (names.size() < 2 && !topic) continue;
            int votes = names.size() + (topic ? 1 : 0);
            if (votes <= bestVotes && (votes != bestVotes || !VariantJudge.isTopic(h2.hit().author()))) continue;
            best = h2;
            bestVotes = votes;
        }
        return best == null ? null : best.match();
    }

    public static boolean isTopic(String author) {
        return author != null && author.endsWith(" - Topic");
    }

    static String uploader(String author) {
        String name = author == null ? "" : author.toLowerCase(Locale.ROOT).replaceFirst("\\s*-\\s*topic$", "");
        return VariantFinder.normalize(name);
    }

    private static int shared(List<VocalDiff.Spot> a, List<VocalDiff.Spot> b) {
        int count = 0;
        block0: for (VocalDiff.Spot x : a) {
            for (VocalDiff.Spot y : b) {
                if (Math.abs(x.atMs() - y.atMs()) > 500L) continue;
                ++count;
                continue block0;
            }
        }
        return count;
    }

    private static List<Long> starts(List<VocalDiff.Spot> words) {
        return words.stream().map(VocalDiff.Spot::atMs).toList();
    }

    private static double preference(Heard h) {
        return h.match().loudness() + (h.match().speed() == 1.0 ? 0.05 : 0.0);
    }

    public record Heard(VariantFinder.Hit hit, BeatMatch.Result match, List<VocalDiff.Spot> spots) {
    }

    public record Verdict(Heard uncensored, Heard other, int words, List<Long> differsAtMs) {
        static final Verdict CLEAN = new Verdict(null, null, 0, List.of());

        public boolean censored() {
            return this.uncensored != null;
        }
    }

    private record Span(long from, long to) {
    }
}

