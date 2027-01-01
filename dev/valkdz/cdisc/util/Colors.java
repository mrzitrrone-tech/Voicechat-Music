/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.util;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Colors {
    private static final char OPEN = '\ufdd0';
    private static final char SPLIT = '\ufdd1';
    private static final char CLOSE = '\ufdd2';
    public static final String MARK = "\ufdd0w?[0-9a-f]*\ufdd1|\ufdd2";
    private static final Pattern MARKS = Pattern.compile("\ufdd0w?[0-9a-f]*\ufdd1|\ufdd2");
    private static final Pattern MARKERS = Pattern.compile("[\ufdd0\ufdd1\ufdd2]");
    private static final Pattern HEX = Pattern.compile("[&\u00a7]#([0-9A-Fa-f]{6})");
    private static final Pattern SPELLED = Pattern.compile("[&\u00a7][xX]((?:[&\u00a7][0-9A-Fa-f]){6})");
    private static final Pattern TAG = Pattern.compile("<(/?)(#[0-9A-Fa-f]{6}|[A-Za-z_]+)((?::[#A-Za-z0-9_]+)*)>");
    private static final int MAX_STOPS = 8;
    private static final char WAVE = 'w';
    public static final String MOVING = "\u00a7w";
    private static final int TICK_MS = 50;
    private static volatile Motion motion = new Motion(3000, false, 2);
    private static final String RESET = "\u00a7r";
    private static final Map<String, Integer> NAMED = Map.ofEntries(Map.entry("black", 0), Map.entry("dark_blue", 170), Map.entry("dark_green", 43520), Map.entry("dark_aqua", 43690), Map.entry("dark_red", 0xAA0000), Map.entry("dark_purple", 0xAA00AA), Map.entry("gold", 0xFFAA00), Map.entry("gray", 0xAAAAAA), Map.entry("dark_gray", 0x555555), Map.entry("blue", 0x5555FF), Map.entry("green", 0x55FF55), Map.entry("aqua", 0x55FFFF), Map.entry("red", 0xFF5555), Map.entry("light_purple", 0xFF55FF), Map.entry("yellow", 0xFFFF55), Map.entry("white", 0xFFFFFF));
    private static final Map<String, String> FORMATS = Map.ofEntries(Map.entry("bold", "\u00a7l"), Map.entry("b", "\u00a7l"), Map.entry("italic", "\u00a7o"), Map.entry("i", "\u00a7o"), Map.entry("em", "\u00a7o"), Map.entry("underlined", "\u00a7n"), Map.entry("u", "\u00a7n"), Map.entry("strikethrough", "\u00a7m"), Map.entry("st", "\u00a7m"), Map.entry("obfuscated", "\u00a7k"), Map.entry("obf", "\u00a7k"));

    private Colors() {
    }

    public static String translate(String raw) {
        return Colors.finish(Colors.parse(raw));
    }

    public static String parse(String raw) {
        return raw == null ? "" : new Parser(MARKERS.matcher(raw).replaceAll("")).run();
    }

    public static String finish(String parsed) {
        return Colors.finish(parsed, 0.0);
    }

    public static boolean moves(String parsed) {
        return Colors.motion.roundMs > 0 && parsed.indexOf("\ufdd0w") >= 0;
    }

    public static void setWave(double seconds, boolean left, int ticks) {
        double round = seconds > 0.0 ? Math.max(1.0, Math.min(60.0, seconds)) : 0.0;
        motion = new Motion((int)Math.round(round * 1000.0), left, Math.max(1, Math.min(10, ticks)));
    }

    public static int waveTicks() {
        return Colors.motion.ticks;
    }

    public static long beat() {
        Motion now = motion;
        return now.roundMs > 0 ? System.currentTimeMillis() / (long)(now.ticks * 50) : 0L;
    }

    public static double phase() {
        return Colors.phase(System.currentTimeMillis());
    }

    static double phase(long millis) {
        Motion now = motion;
        if (now.roundMs == 0) {
            return 0.0;
        }
        double phase = (double)(millis % (long)now.roundMs) / (double)now.roundMs;
        return now.left ? 1.0 - phase : phase;
    }

    public static String finish(String parsed, double phase) {
        int open;
        if (parsed.indexOf(64976) < 0) {
            return parsed;
        }
        StringBuilder out = new StringBuilder(parsed.length() * 8);
        int at = 0;
        while ((open = parsed.indexOf(64976, at)) >= 0) {
            out.append(parsed, at, open);
            int split = parsed.indexOf(64977, open);
            int close = parsed.indexOf(64978, split);
            int end = close < 0 ? parsed.length() : close;
            boolean wave = parsed.charAt(open + 1) == 'w';
            int[] stops = Colors.stops(parsed.substring(open + (wave ? 2 : 1), split));
            out.append(Colors.paint(parsed.substring(split + 1, end), stops, wave, phase));
            at = close < 0 ? end : end + 1;
        }
        return out.append(parsed, at, parsed.length()).toString();
    }

    public static String withoutMarkers(String text) {
        return MARKERS.matcher(text).replaceAll("");
    }

    public static String stylingOf(String text, boolean codes) {
        if (codes) {
            return text.replaceAll("\\s", "");
        }
        StringBuilder out = new StringBuilder();
        Matcher mark = MARKS.matcher(text);
        while (mark.find()) {
            out.append(mark.group());
        }
        return out.toString();
    }

    public static String prefix(String raw) {
        return MARKS.matcher(Colors.parse(raw)).replaceAll(mark -> {
            if (mark.group().charAt(0) == '\ufdd2') {
                return "";
            }
            boolean wave = mark.group().charAt(1) == 'w';
            StringBuilder codes = new StringBuilder(wave ? MOVING : "");
            for (int stop : Colors.stops(mark.group().substring(wave ? 2 : 1, mark.group().length() - 1))) {
                codes.append(Colors.hex(stop));
            }
            return codes.toString();
        });
    }

    public static String hex(int rgb) {
        return Colors.spell(String.format(Locale.ROOT, "%06x", rgb & 0xFFFFFF));
    }

    private static String spell(String digits) {
        StringBuilder out = new StringBuilder(14).append("\u00a7x");
        for (int i = 0; i < 6; ++i) {
            out.append('\u00a7').append(digits.charAt(i));
        }
        return out.toString();
    }

    private static int[] stops(String digits) {
        int[] stops = new int[digits.length() / 6];
        for (int i = 0; i < stops.length; ++i) {
            stops[i] = Integer.parseInt(digits.substring(i * 6, i * 6 + 6), 16);
        }
        return stops;
    }

    public static int at(int[] stops, double place) {
        double scaled = Math.max(0.0, Math.min(1.0, place)) * (double)(stops.length - 1);
        int from = Math.min((int)scaled, stops.length - 1);
        int to = Math.min(from + 1, stops.length - 1);
        double part = scaled - (double)from;
        int rgb = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int a = stops[from] >> shift & 0xFF;
            int b = stops[to] >> shift & 0xFF;
            rgb |= (int)Math.round((double)a + part * (double)(b - a)) << shift;
        }
        return rgb;
    }

    public static String paint(String text, int[] stops, boolean wave, double phase) {
        int length = 0;
        int i = 0;
        while (i < text.length()) {
            int code = Colors.codeLength(text, i);
            if (code > 0) {
                i += code;
                continue;
            }
            int point = text.codePointAt(i);
            if (!Colors.joins(text, i)) {
                ++length;
            }
            i += Character.charCount(point);
        }
        StringBuilder out = new StringBuilder(text.length() * 15);
        Object formats = "";
        Object last = "";
        boolean own = false;
        int seen = 0;
        int i2 = 0;
        while (i2 < text.length()) {
            int code = Colors.codeLength(text, i2);
            if (code > 0) {
                char kind = Character.toLowerCase(text.charAt(i2 + 1));
                if (kind == 'r') {
                    own = false;
                    formats = "";
                    last = "";
                } else if ("klmno".indexOf(kind) < 0) {
                    own = true;
                    formats = "";
                    out.append(text, i2, i2 + code);
                } else if (own) {
                    out.append(text, i2, i2 + code);
                } else {
                    formats = (String)formats + "\u00a7" + kind;
                }
                i2 += code;
                continue;
            }
            int point = text.codePointAt(i2);
            if (!Colors.joins(text, i2)) {
                boolean invisible;
                double place = wave ? (double)seen / (double)length - phase : (length < 2 ? 0.0 : (double)seen / (double)(length - 1));
                String style = Colors.hex(Colors.at(stops, wave ? place - Math.floor(place) : place)) + (String)formats;
                boolean bl = invisible = Character.isWhitespace(point) && ((String)formats).isEmpty() && !((String)last).isEmpty();
                if (!(own || invisible || style.equals(last))) {
                    out.append(style);
                    last = style;
                }
                ++seen;
            }
            out.appendCodePoint(point);
            i2 += Character.charCount(point);
        }
        return out.toString();
    }

    private static boolean joins(String text, int at) {
        if (at == 0) {
            return false;
        }
        int point = text.codePointAt(at);
        int type = Character.getType(point);
        return text.charAt(at - 1) == '\u200d' || point == 8205 || type == 6 || type == 7 || type == 8 || point >= 127995 && point <= 127999;
    }

    private static int codeLength(String text, int at) {
        if (text.charAt(at) != '\u00a7' || at + 1 >= text.length()) {
            return 0;
        }
        char kind = Character.toLowerCase(text.charAt(at + 1));
        if (kind == 'x') {
            return SPELLED.matcher(text).region(at, text.length()).lookingAt() ? 14 : 0;
        }
        return "0123456789abcdefklmnor".indexOf(kind) >= 0 ? 2 : 0;
    }

    private static int rgb(String name) {
        if (name.matches("#[0-9A-Fa-f]{6}")) {
            return Integer.parseInt(name.substring(1), 16);
        }
        return NAMED.getOrDefault(name.toLowerCase(Locale.ROOT), -1);
    }

    private static final class Parser {
        private final String raw;
        private final StringBuilder out = new StringBuilder();
        private final Deque<Tag> tags = new ArrayDeque<Tag>();
        private String colour = "\u00a7r";
        private String formats = "";
        private boolean gradient;

        private Parser(String raw) {
            this.raw = raw;
        }

        private String run() {
            int taken;
            for (int i = 0; i < this.raw.length(); i += taken) {
                char c = this.raw.charAt(i);
                int n = c == '&' || c == '\u00a7' ? this.code(i) : (taken = c == '<' ? this.tag(i) : 0);
                if (taken != 0) continue;
                this.out.append(c == '&' ? (char)'\u00a7' : (char)c);
                taken = 1;
            }
            return this.out.toString();
        }

        private int code(int at) {
            Matcher hex = HEX.matcher(this.raw).region(at, this.raw.length());
            if (hex.lookingAt()) {
                return this.recolour(Colors.spell(hex.group(1)), hex.end() - at);
            }
            Matcher spelled = SPELLED.matcher(this.raw).region(at, this.raw.length());
            if (spelled.lookingAt()) {
                return this.recolour(Colors.spell(spelled.group(1).replaceAll("[&\u00a7]", "")), 14);
            }
            if (at + 1 >= this.raw.length()) {
                return 0;
            }
            String code = "\u00a7" + this.raw.charAt(at + 1);
            char kind = Character.toLowerCase(this.raw.charAt(at + 1));
            if ("0123456789abcdefr".indexOf(kind) >= 0) {
                return this.recolour(code, 2);
            }
            if ("klmno".indexOf(kind) < 0) {
                return 0;
            }
            this.format("\u00a7" + kind);
            this.out.append(code);
            return 2;
        }

        private int recolour(String code, int taken) {
            this.colour = code;
            this.formats = "";
            this.out.append(code);
            return taken;
        }

        private void format(String code) {
            if (!this.formats.contains(code)) {
                this.formats = this.formats + code;
            }
        }

        private int tag(int at) {
            Matcher tag = TAG.matcher(this.raw).region(at, this.raw.length());
            if (!tag.lookingAt()) {
                return 0;
            }
            String name = tag.group(2).toLowerCase(Locale.ROOT);
            boolean known = tag.group(1).isEmpty() ? this.open(name, tag.group(3)) : tag.group(3).isEmpty() && this.close(name);
            return known ? tag.end() - at : 0;
        }

        private boolean open(String name, String arguments) {
            if (name.equals("gradient") || name.equals("wave")) {
                return this.openGradient(name, arguments);
            }
            if (!arguments.isEmpty()) {
                return false;
            }
            if (name.equals("reset")) {
                this.tags.clear();
                this.endGradient();
                this.recolour(Colors.RESET, 0);
                return true;
            }
            if (FORMATS.containsKey(name)) {
                this.tags.push(new Tag(name, null));
                this.format(FORMATS.get(name));
                this.out.append(FORMATS.get(name));
                return true;
            }
            int rgb = Colors.rgb(name);
            if (rgb < 0) {
                return false;
            }
            this.tags.push(new Tag(name, this.colour));
            this.colour = Colors.hex(rgb);
            this.out.append(this.colour).append(this.formats);
            return true;
        }

        private boolean openGradient(String name, String arguments) {
            int[] stops;
            int[] nArray = stops = arguments.isEmpty() ? new int[]{} : Arrays.stream(arguments.substring(1).split(":")).mapToInt(Colors::rgb).toArray();
            if (stops.length < 2 || stops.length > 8) {
                return false;
            }
            for (int stop : stops) {
                if (stop >= 0) continue;
                return false;
            }
            this.endGradient();
            this.tags.push(new Tag(name, this.colour));
            boolean wave = name.equals("wave");
            this.out.append('\ufdd0').append(wave ? "w" : "");
            for (int stop : stops) {
                this.out.append(String.format(Locale.ROOT, "%06x", stop));
            }
            if (wave) {
                this.out.append(String.format(Locale.ROOT, "%06x", stops[0]));
            }
            this.out.append('\ufdd1').append(this.formats);
            this.colour = Colors.RESET;
            this.gradient = true;
            return true;
        }

        private void endGradient() {
            if (this.gradient) {
                this.out.append('\ufdd2');
            }
            this.gradient = false;
        }

        private boolean close(String name) {
            Tag opened = null;
            Iterator<Tag> it = this.tags.iterator();
            while (it.hasNext()) {
                Tag tag = it.next();
                if (!tag.name().equals(name)) continue;
                opened = tag;
                it.remove();
                break;
            }
            if (opened == null) {
                return false;
            }
            if (name.equals("gradient") || name.equals("wave")) {
                this.endGradient();
            }
            if (opened.colourBefore() == null) {
                this.formats = this.formats.replace(FORMATS.get(name), "");
            } else {
                this.colour = opened.colourBefore();
            }
            this.out.append(this.colour).append(this.formats);
            return true;
        }

        private record Tag(String name, String colourBefore) {
        }
    }

    private record Motion(int roundMs, boolean left, int ticks) {
    }
}

