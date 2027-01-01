/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.feature.karaoke;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class VariantFinder {
    public static final String YOUTUBE = "youtube";
    public static final String SOUNDCLOUD = "soundcloud";
    private static final Pattern NOISE = Pattern.compile("[(\\[][^)\\]]*(official|video|\u043a\u043b\u0438\u043f|lyric|\u0442\u0435\u043a\u0441\u0442|audio|\u043f\u0440\u0435\u043c\u044c\u0435\u0440\u0430|premiere|visuali[sz]er|\\bmv\\b|\\bhd\\b|4k|kbps|\\bhq\\b|flac|mp3|lossless|\u043a\u0430\u0447\u0435\u0441\u0442\u0432)[^)\\]]*[)\\]]", 66);
    private static final Pattern DASH = Pattern.compile("\\s[-\u2013\u2014]\\s|\\s[\u2013\u2014]|[\u2013\u2014]\\s");
    private static final Pattern CREDIT = Pattern.compile("\\s*(?:,|&|\\b(?:feat|ft)\\b\\.?)\\s*", 66);
    private static final int ARTISTS_ASKED = 3;
    private static final Pattern MINUS = Pattern.compile("\u043c\u0438\u043d\u0443\u0441|\\bminus\\b|instrumental|\u0438\u043d\u0441\u0442\u0440\u0443\u043c\u0435\u043d\u0442\u0430\u043b|karaoke|\u043a\u0430\u0440\u0430\u043e\u043a\u0435|\u0431\u0435\u0437 \u0441\u043b\u043e\u0432|backing track");
    private static final Pattern WRONG = Pattern.compile("slowed|sped up|speed up|nightcore|reverb|\\b8d\\b|bass ?boost|remix|\u0440\u0435\u043c\u0438\u043a\u0441|\\bcover\\b|\u043a\u0430\u0432\u0435\u0440|reaction|\u0440\u0435\u0430\u043a\u0446\u0438\u044f|\\blive\\b|\u043b\u0430\u0439\u0432|mashup|\u043c\u044d\u0448\u0430\u043f|tutorial|\u0443\u0440\u043e\u043a|type beat|\u043f\u0435\u0440\u0435\u0432\u043e\u0434|translation|\\bloop\\b|extended|1 hour|1 \u0447\u0430\u0441|\\bmix\\b|\u0441\u0431\u043e\u0440\u043d\u0438\u043a|playlist|\u043f\u043b\u0435\u0439\u043b\u0438\u0441\u0442|remake|\u0440\u0435\u043c\u0435\u0439\u043a|mylancore");
    private static final Pattern UNLIKELY = Pattern.compile("a ?cc?app?ella|\u0430\u043a\u0430\u043f\u0435\u043b\u043b\u0430|vocals? only|only vocals|(?:guitar|drums?|bass|piano) (?:backing|play ?along)|drumless|bassless|guitarless|no (?:drums|guitar|bass)|(?:\u0431\u0435\u0437|\u0434\u043b\u044f) (?:\u0433\u0438\u0442\u0430\u0440|\u0431\u0430\u0440\u0430\u0431\u0430\u043d|\u0431\u0430\u0441)|\u0433\u0438\u0442\u0430\u0440\u043d\\p{L}* (?:\u043c\u0438\u043d\u0443\u0441|\u043f\u043e\u0434\u043b\u043e\u0436\u043a)");
    private static final Pattern CENSORED = Pattern.compile("\u0431\u0435\u0437 \u043c\u0430\u0442\u0430|\\bclean\\b|(?<!un)censored|(?<!\u043d\u0435)\u0446\u0435\u043d\u0437\u0443\u0440\u043d|radio edit|\\bedit\\b");
    private static final Pattern UNCENSORED = Pattern.compile("\u0431\u0435\u0437 \u0446\u0435\u043d\u0437\u0443\u0440\u044b|uncensored|explicit|\u043d\u0435\u0446\u0435\u043d\u0437\u0443\u0440\u043d|\\b18\\b");
    private final Map<String, Source> sources = new LinkedHashMap<String, Source>();
    private final Executor executor;

    public VariantFinder(List<Source> sources) {
        this(sources, Runnable::run);
    }

    public VariantFinder(List<Source> sources, Executor executor) {
        for (Source source : sources) {
            this.sources.put(source.name(), source);
        }
        this.executor = executor;
    }

    public List<Candidate> find(Song song, Kind kind, int limit) throws InterruptedException {
        return VariantFinder.rank(song, kind, this.gather(song, kind), limit);
    }

    public List<Hit> gather(Song song, Kind kind) throws InterruptedException {
        ArrayList<CompletableFuture<List>> asked = new ArrayList<CompletableFuture<List>>();
        for (String name : VariantFinder.order(kind)) {
            Source source = this.sources.get(name);
            if (source == null) continue;
            for (String query : VariantFinder.queries(song, kind, name)) {
                asked.add(CompletableFuture.supplyAsync(() -> {
                    try {
                        return source.search(query);
                    }
                    catch (IOException | RuntimeException e) {
                        return List.of();
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return List.of();
                    }
                }, this.executor));
            }
        }
        ArrayList<Hit> hits = new ArrayList<Hit>();
        for (CompletableFuture completableFuture : asked) {
            try {
                hits.addAll((Collection)completableFuture.get());
            }
            catch (ExecutionException executionException) {}
        }
        return hits;
    }

    public static List<Candidate> rank(Song song, Kind kind, List<Hit> hits, int limit) {
        List<String> order = VariantFinder.order(kind);
        LinkedHashMap<String, Candidate> best = new LinkedHashMap<String, Candidate>();
        for (Hit hit : hits) {
            double score = VariantFinder.score(song, kind, hit);
            if (!(score > 0.0)) continue;
            best.merge(hit.uri(), new Candidate(hit, score), (a, b) -> a.score() >= b.score() ? a : b);
        }
        ArrayList<Candidate> ranked = new ArrayList<Candidate>();
        if (kind == Kind.MINUS) {
            VariantFinder.interleave(order, best.values().stream().filter(c -> VariantFinder.marked(c.hit())).toList(), limit, ranked);
            VariantFinder.interleave(order, best.values().stream().filter(c -> !VariantFinder.marked(c.hit())).toList(), limit, ranked);
        } else {
            VariantFinder.interleave(order, List.copyOf(best.values()), limit, ranked);
        }
        return ranked;
    }

    private static void interleave(List<String> order, List<Candidate> candidates, int limit, List<Candidate> ranked) {
        ArrayList<Candidate> first = new ArrayList<Candidate>();
        ArrayList<Candidate> second = new ArrayList<Candidate>();
        for (Candidate c : candidates) {
            (order.indexOf(c.hit().source()) == 0 ? first : second).add(c);
        }
        Comparator<Candidate> byScore = Comparator.comparingDouble(Candidate::score).reversed();
        first.sort(byScore);
        second.sort(byScore);
        int a = 0;
        int b = 0;
        int placed = 0;
        while (ranked.size() < limit && (a < first.size() || b < second.size())) {
            boolean secondsTurn = placed % 3 == 2 || a >= first.size();
            ranked.add(secondsTurn && b < second.size() ? (Candidate)second.get(b++) : (Candidate)first.get(a++));
            ++placed;
        }
    }

    private static boolean marked(Hit hit) {
        return MINUS.matcher(VariantFinder.normalize(hit.title())).find();
    }

    static List<String> order(Kind kind) {
        return kind == Kind.MINUS ? List.of(YOUTUBE, SOUNDCLOUD) : List.of(SOUNDCLOUD, YOUTUBE);
    }

    static List<String> queries(Song song, Kind kind, String source) {
        ArrayList<String> queries = new ArrayList<String>();
        ArrayList<String> bases = new ArrayList<String>(VariantFinder.bases(song));
        if (kind == Kind.MINUS && !bases.contains(song.name())) {
            bases.add(song.name());
        }
        for (String base : bases) {
            if (kind == Kind.MINUS) {
                queries.add(base + " \u043c\u0438\u043d\u0443\u0441");
                queries.add(base + " instrumental");
                queries.add(base + " \u043a\u0430\u0440\u0430\u043e\u043a\u0435");
                continue;
            }
            if (source.equals(SOUNDCLOUD)) {
                queries.add(base);
                continue;
            }
            queries.add(base + " \u0431\u0435\u0437 \u0446\u0435\u043d\u0437\u0443\u0440\u044b");
            queries.add(base);
        }
        return queries;
    }

    static List<String> bases(Song song) {
        String credit = song.artist().trim();
        if (credit.isEmpty()) {
            return List.of(song.name());
        }
        ArrayList<String> bases = new ArrayList<String>();
        bases.add(credit.replace(",", "") + " " + song.name());
        ArrayList<String> artists = new ArrayList<String>();
        for (String artist : CREDIT.split(credit)) {
            if (artist.isBlank() || artists.contains(artist.trim())) continue;
            artists.add(artist.trim());
        }
        if (artists.size() > 1) {
            for (String artist : artists.subList(0, Math.min(3, artists.size()))) {
                bases.add(artist + " " + song.name());
            }
        }
        return bases;
    }

    static double score(Song song, Kind kind, Hit hit) {
        if (hit.uri() != null && hit.uri().equals(song.uri())) {
            return -1.0;
        }
        String title = VariantFinder.normalize(hit.title());
        String text = title + " " + VariantFinder.normalize(hit.author());
        if (WRONG.matcher(title).find()) {
            return -1.0;
        }
        boolean minus = MINUS.matcher(title).find();
        if (kind == Kind.UNCENSORED && (minus || CENSORED.matcher(title).find())) {
            return -1.0;
        }
        boolean named = VariantFinder.containsAll(text, VariantFinder.normalize(song.name()));
        boolean byArtist = VariantFinder.containsAny(text, VariantFinder.normalize(song.artist()));
        if (!named && !byArtist) {
            return -1.0;
        }
        if (song.durationMs() > 0L && hit.durationMs() > 0L && !VariantFinder.lengthFits(song.durationMs(), hit.durationMs())) {
            return -1.0;
        }
        double score = (named ? 1.0 : 0.3) + (byArtist ? 0.5 : 0.0);
        if (kind == Kind.MINUS) {
            score += minus ? 1.5 : -1.0;
        }
        if (UNLIKELY.matcher(title).find()) {
            score -= 1.5;
        }
        if (VariantFinder.containsAny(VariantFinder.normalize(hit.author()), VariantFinder.normalize(song.artist()))) {
            score += 0.5;
        }
        if (title.contains("official") || title.contains("\u043e\u0444\u0438\u0446\u0438\u0430\u043b\u044c\u043d")) {
            score += 0.2;
        }
        if (kind == Kind.UNCENSORED && UNCENSORED.matcher(title).find()) {
            score += 0.5;
        }
        if (hit.author() != null && hit.author().endsWith(" - Topic")) {
            score += 0.4;
        }
        if (song.durationMs() > 0L && hit.durationMs() > 0L) {
            score -= (double)Math.abs(hit.durationMs() - song.durationMs()) / 60000.0 * 0.5;
        }
        return score;
    }

    static boolean lengthFits(long songMs, long hitMs) {
        return hitMs <= songMs + 20000L && (double)hitMs >= (double)songMs * 0.6;
    }

    static String normalize(String text) {
        if (text == null) {
            return "";
        }
        return text.toLowerCase(Locale.ROOT).replace('\u0451', '\u0435').replaceAll("[^\\p{L}\\p{N}+]+", " ").trim();
    }

    private static boolean containsAll(String text, String words) {
        if (words.isBlank()) {
            return false;
        }
        String padded = " " + text + " ";
        for (String word : words.split(" ")) {
            if (padded.contains(" " + word + " ")) continue;
            return false;
        }
        return true;
    }

    private static boolean containsAny(String text, String words) {
        String padded = " " + text + " ";
        for (String word : words.split(" ")) {
            if (word.length() < 2 || !padded.contains(" " + word + " ")) continue;
            return true;
        }
        return false;
    }

    public static interface Source {
        public String name();

        public List<Hit> search(String var1) throws IOException, InterruptedException;
    }

    public record Song(String artist, String name, long durationMs, String uri) {
        public static Song of(String title, String author, long durationMs, String uri) {
            String clean = NOISE.matcher(title == null ? "" : title).replaceAll(" ").replaceAll("\\s+", " ").trim();
            Matcher dash = DASH.matcher(clean);
            if (dash.find()) {
                return new Song(clean.substring(0, dash.start()).trim(), clean.substring(dash.end()).trim(), durationMs, uri);
            }
            String artist = author == null ? "" : author.replaceFirst("\\s*-\\s*Topic$", "").trim();
            return new Song(artist, clean, durationMs, uri);
        }
    }

    public static enum Kind {
        MINUS,
        UNCENSORED;

    }

    public record Hit(String source, String uri, String title, String author, long durationMs) {
    }

    public record Candidate(Hit hit, double score) {
    }
}

