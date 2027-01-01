/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.disc;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record SearchQuery(String text, int requestedResults, String version, String badFlag) {
    private static final int MIN_RESULTS = 1;
    public static final int MAX_RESULTS = 10;
    public static final int UNSET = 0;
    public static final String RESULTS_FLAG = "--results=";
    public static final String VERSION_FLAG = "--version=";
    private static final Pattern FLAG = Pattern.compile("(?:^|\\s+)--(results|version)=(\\S*)", 2);

    public static SearchQuery parse(String raw) {
        String query = raw == null ? "" : raw.trim();
        int results = 0;
        String version = null;
        String bad = null;
        Matcher flag = FLAG.matcher(query);
        StringBuilder rest = new StringBuilder();
        while (flag.find()) {
            String value = flag.group(2).toLowerCase(Locale.ROOT);
            if (flag.group(1).equalsIgnoreCase("results")) {
                int count = SearchQuery.count(value);
                if (count == 0) {
                    bad = flag.group().trim();
                } else {
                    results = count;
                }
            } else {
                String kind = SearchQuery.versionOf(value);
                if (kind == null) {
                    bad = flag.group().trim();
                } else {
                    version = kind.isEmpty() ? null : kind;
                }
            }
            flag.appendReplacement(rest, "");
        }
        flag.appendTail(rest);
        String text = rest.toString().trim();
        if (results != 0 || text.isEmpty() || SearchQuery.isLink(text)) {
            return new SearchQuery(text, results, version, bad);
        }
        return SearchQuery.trailingCount(text, version, bad);
    }

    private static SearchQuery trailingCount(String query, String version, String bad) {
        int colon = query.lastIndexOf(58);
        if (colon <= 0 || colon == query.length() - 1) {
            return new SearchQuery(query, 0, version, bad);
        }
        int count = SearchQuery.count(query.substring(colon + 1).trim());
        String head = query.substring(0, colon).trim();
        if (count == 0 || head.isEmpty() || head.endsWith(":")) {
            return new SearchQuery(query, 0, version, bad);
        }
        return new SearchQuery(head, count, version, bad);
    }

    private static int count(String raw) {
        try {
            int count = Integer.parseInt(raw);
            return count < 1 || count > 10 ? 0 : count;
        }
        catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String versionOf(String value) {
        return switch (value) {
            case "original" -> "";
            case "uncensored" -> "uncensored";
            case "instrumental", "minus" -> "minus";
            default -> null;
        };
    }

    private static boolean isLink(String query) {
        return query.regionMatches(true, 0, "http://", 0, 7) || query.regionMatches(true, 0, "https://", 0, 8);
    }
}

