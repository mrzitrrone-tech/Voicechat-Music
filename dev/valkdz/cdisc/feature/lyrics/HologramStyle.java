/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.feature.lyrics;

import dev.valkdz.cdisc.config.Config;
import dev.valkdz.cdisc.feature.lyrics.LyricsStyle;
import dev.valkdz.cdisc.util.Json;

public record HologramStyle(int backgroundColor, int backgroundOpacity, int brightness, String textPrefix, int textOpacity, String currentPrefix, int currentOpacity, String trackPrefix, int trackOpacity, int size, double height, int lineWidth, int linesBefore, int linesAfter, boolean shadow, boolean seeThrough, int fadeTicks, boolean slide, boolean countdown) {
    public static final int BRIGHTNESS_WORLD = -1;
    private static volatile Cached cached;

    public static HologramStyle fromConfig(Config config) {
        Cached last = cached;
        int generation = config.generation();
        if (last != null && last.config == config && last.generation == generation) {
            return last.style;
        }
        HologramStyle style = HologramStyle.read(config);
        cached = new Cached(config, generation, style);
        return style;
    }

    private static HologramStyle read(Config config) {
        return new HologramStyle(0, config.getLyricsBackgroundOpacity(), config.getLyricsBrightness(), config.getLyricsOtherColor(), config.getLyricsTextOpacity(), config.getLyricsCurrentColor(), config.getLyricsTextOpacity(), config.getLyricsTrackColor(), config.getLyricsTextOpacity(), config.getLyricsSize(), config.getLyricsHeight(), config.getLyricsLineWidth(), config.getLyricsLinesBefore(), config.getLyricsLinesAfter(), config.isLyricsShadowed(), config.isLyricsSeeThrough(), config.getLyricsFadeTicks(), config.isLyricsSlideEnabled(), config.isLyricsCountdownEnabled());
    }

    public boolean moves() {
        return LyricsStyle.moves(this.textPrefix) || LyricsStyle.moves(this.currentPrefix) || LyricsStyle.moves(this.trackPrefix);
    }

    public String trackColor() {
        return LyricsStyle.withOpacity(this.trackPrefix, this.trackOpacity);
    }

    public HologramStyle withTrackPrefix(String value) {
        return new HologramStyle(this.backgroundColor, this.backgroundOpacity, this.brightness, this.textPrefix, this.textOpacity, this.currentPrefix, this.currentOpacity, HologramStyle.safe(value), this.trackOpacity, this.size, this.height, this.lineWidth, this.linesBefore, this.linesAfter, this.shadow, this.seeThrough, this.fadeTicks, this.slide, this.countdown);
    }

    public HologramStyle withTrackOpacity(int value) {
        return new HologramStyle(this.backgroundColor, this.backgroundOpacity, this.brightness, this.textPrefix, this.textOpacity, this.currentPrefix, this.currentOpacity, this.trackPrefix, HologramStyle.clamp(value, 0, 255), this.size, this.height, this.lineWidth, this.linesBefore, this.linesAfter, this.shadow, this.seeThrough, this.fadeTicks, this.slide, this.countdown);
    }

    public LyricsStyle lyricsStyle() {
        return LyricsStyle.of(LyricsStyle.withOpacity(this.currentPrefix, this.currentOpacity), LyricsStyle.withOpacity(this.textPrefix, this.textOpacity));
    }

    public HologramStyle withBackgroundColor(int rgb) {
        return new HologramStyle(rgb & 0xFFFFFF, this.backgroundOpacity, this.brightness, this.textPrefix, this.textOpacity, this.currentPrefix, this.currentOpacity, this.trackPrefix, this.trackOpacity, this.size, this.height, this.lineWidth, this.linesBefore, this.linesAfter, this.shadow, this.seeThrough, this.fadeTicks, this.slide, this.countdown);
    }

    public HologramStyle withBackgroundOpacity(int value) {
        return new HologramStyle(this.backgroundColor, HologramStyle.clamp(value, 0, 255), this.brightness, this.textPrefix, this.textOpacity, this.currentPrefix, this.currentOpacity, this.trackPrefix, this.trackOpacity, this.size, this.height, this.lineWidth, this.linesBefore, this.linesAfter, this.shadow, this.seeThrough, this.fadeTicks, this.slide, this.countdown);
    }

    public HologramStyle withBrightness(int value) {
        return new HologramStyle(this.backgroundColor, this.backgroundOpacity, value < 0 ? -1 : Math.min(15, value), this.textPrefix, this.textOpacity, this.currentPrefix, this.currentOpacity, this.trackPrefix, this.trackOpacity, this.size, this.height, this.lineWidth, this.linesBefore, this.linesAfter, this.shadow, this.seeThrough, this.fadeTicks, this.slide, this.countdown);
    }

    public HologramStyle withTextPrefix(String value) {
        return new HologramStyle(this.backgroundColor, this.backgroundOpacity, this.brightness, HologramStyle.safe(value), this.textOpacity, this.currentPrefix, this.currentOpacity, this.trackPrefix, this.trackOpacity, this.size, this.height, this.lineWidth, this.linesBefore, this.linesAfter, this.shadow, this.seeThrough, this.fadeTicks, this.slide, this.countdown);
    }

    public HologramStyle withTextOpacity(int value) {
        return new HologramStyle(this.backgroundColor, this.backgroundOpacity, this.brightness, this.textPrefix, HologramStyle.clamp(value, 0, 255), this.currentPrefix, this.currentOpacity, this.trackPrefix, this.trackOpacity, this.size, this.height, this.lineWidth, this.linesBefore, this.linesAfter, this.shadow, this.seeThrough, this.fadeTicks, this.slide, this.countdown);
    }

    public HologramStyle withCurrentPrefix(String value) {
        return new HologramStyle(this.backgroundColor, this.backgroundOpacity, this.brightness, this.textPrefix, this.textOpacity, HologramStyle.safe(value), this.currentOpacity, this.trackPrefix, this.trackOpacity, this.size, this.height, this.lineWidth, this.linesBefore, this.linesAfter, this.shadow, this.seeThrough, this.fadeTicks, this.slide, this.countdown);
    }

    public HologramStyle withCurrentOpacity(int value) {
        return new HologramStyle(this.backgroundColor, this.backgroundOpacity, this.brightness, this.textPrefix, this.textOpacity, this.currentPrefix, HologramStyle.clamp(value, 0, 255), this.trackPrefix, this.trackOpacity, this.size, this.height, this.lineWidth, this.linesBefore, this.linesAfter, this.shadow, this.seeThrough, this.fadeTicks, this.slide, this.countdown);
    }

    public HologramStyle withSize(int value) {
        return new HologramStyle(this.backgroundColor, this.backgroundOpacity, this.brightness, this.textPrefix, this.textOpacity, this.currentPrefix, this.currentOpacity, this.trackPrefix, this.trackOpacity, HologramStyle.clamp(value, 1, 10), this.height, this.lineWidth, this.linesBefore, this.linesAfter, this.shadow, this.seeThrough, this.fadeTicks, this.slide, this.countdown);
    }

    public HologramStyle withHeight(double value) {
        double clean = Math.max(0.0, Math.min(5.0, (double)Math.round(value * 10.0) / 10.0));
        return new HologramStyle(this.backgroundColor, this.backgroundOpacity, this.brightness, this.textPrefix, this.textOpacity, this.currentPrefix, this.currentOpacity, this.trackPrefix, this.trackOpacity, this.size, clean, this.lineWidth, this.linesBefore, this.linesAfter, this.shadow, this.seeThrough, this.fadeTicks, this.slide, this.countdown);
    }

    public HologramStyle withLineWidth(int value) {
        return new HologramStyle(this.backgroundColor, this.backgroundOpacity, this.brightness, this.textPrefix, this.textOpacity, this.currentPrefix, this.currentOpacity, this.trackPrefix, this.trackOpacity, this.size, this.height, HologramStyle.clamp(value, 40, 600), this.linesBefore, this.linesAfter, this.shadow, this.seeThrough, this.fadeTicks, this.slide, this.countdown);
    }

    public HologramStyle withLinesBefore(int value) {
        return new HologramStyle(this.backgroundColor, this.backgroundOpacity, this.brightness, this.textPrefix, this.textOpacity, this.currentPrefix, this.currentOpacity, this.trackPrefix, this.trackOpacity, this.size, this.height, this.lineWidth, HologramStyle.clamp(value, 0, 6), this.linesAfter, this.shadow, this.seeThrough, this.fadeTicks, this.slide, this.countdown);
    }

    public HologramStyle withLinesAfter(int value) {
        return new HologramStyle(this.backgroundColor, this.backgroundOpacity, this.brightness, this.textPrefix, this.textOpacity, this.currentPrefix, this.currentOpacity, this.trackPrefix, this.trackOpacity, this.size, this.height, this.lineWidth, this.linesBefore, HologramStyle.clamp(value, 0, 6), this.shadow, this.seeThrough, this.fadeTicks, this.slide, this.countdown);
    }

    public HologramStyle withShadow(boolean value) {
        return new HologramStyle(this.backgroundColor, this.backgroundOpacity, this.brightness, this.textPrefix, this.textOpacity, this.currentPrefix, this.currentOpacity, this.trackPrefix, this.trackOpacity, this.size, this.height, this.lineWidth, this.linesBefore, this.linesAfter, value, this.seeThrough, this.fadeTicks, this.slide, this.countdown);
    }

    public HologramStyle withSeeThrough(boolean value) {
        return new HologramStyle(this.backgroundColor, this.backgroundOpacity, this.brightness, this.textPrefix, this.textOpacity, this.currentPrefix, this.currentOpacity, this.trackPrefix, this.trackOpacity, this.size, this.height, this.lineWidth, this.linesBefore, this.linesAfter, this.shadow, value, this.fadeTicks, this.slide, this.countdown);
    }

    public HologramStyle withFadeTicks(int value) {
        return new HologramStyle(this.backgroundColor, this.backgroundOpacity, this.brightness, this.textPrefix, this.textOpacity, this.currentPrefix, this.currentOpacity, this.trackPrefix, this.trackOpacity, this.size, this.height, this.lineWidth, this.linesBefore, this.linesAfter, this.shadow, this.seeThrough, HologramStyle.clamp(value, 0, 20), this.slide, this.countdown);
    }

    public HologramStyle withSlide(boolean value) {
        return new HologramStyle(this.backgroundColor, this.backgroundOpacity, this.brightness, this.textPrefix, this.textOpacity, this.currentPrefix, this.currentOpacity, this.trackPrefix, this.trackOpacity, this.size, this.height, this.lineWidth, this.linesBefore, this.linesAfter, this.shadow, this.seeThrough, this.fadeTicks, value, this.countdown);
    }

    public HologramStyle withCountdown(boolean value) {
        return new HologramStyle(this.backgroundColor, this.backgroundOpacity, this.brightness, this.textPrefix, this.textOpacity, this.currentPrefix, this.currentOpacity, this.trackPrefix, this.trackOpacity, this.size, this.height, this.lineWidth, this.linesBefore, this.linesAfter, this.shadow, this.seeThrough, this.fadeTicks, this.slide, value);
    }

    public Json toJson() {
        Json node = Json.object();
        node.put("background-color", this.backgroundColor);
        node.put("background-opacity", this.backgroundOpacity);
        node.put("brightness", this.brightness);
        node.put("text-prefix", this.textPrefix);
        node.put("text-opacity", this.textOpacity);
        node.put("current-prefix", this.currentPrefix);
        node.put("current-opacity", this.currentOpacity);
        node.put("track-prefix", this.trackPrefix);
        node.put("track-opacity", this.trackOpacity);
        node.put("size", this.size);
        node.put("height", this.height);
        node.put("line-width", this.lineWidth);
        node.put("lines-before", this.linesBefore);
        node.put("lines-after", this.linesAfter);
        node.put("shadow", this.shadow);
        node.put("see-through", this.seeThrough);
        node.put("fade-ticks", this.fadeTicks);
        node.put("slide", this.slide);
        node.put("countdown", this.countdown);
        return node;
    }

    public String toJsonString() {
        return this.toJson().toString();
    }

    public static HologramStyle fromJson(Json node, HologramStyle fallback) {
        if (node == null || !node.isObject()) {
            return fallback;
        }
        return new HologramStyle(node.path("background-color").asInt(fallback.backgroundColor) & 0xFFFFFF, HologramStyle.clamp(node.path("background-opacity").asInt(fallback.backgroundOpacity), 0, 255), HologramStyle.clampBrightness(node.path("brightness").asInt(fallback.brightness)), node.path("text-prefix").asText(fallback.textPrefix), HologramStyle.clamp(node.path("text-opacity").asInt(fallback.textOpacity), 0, 255), node.path("current-prefix").asText(fallback.currentPrefix), HologramStyle.clamp(node.path("current-opacity").asInt(fallback.currentOpacity), 0, 255), node.path("track-prefix").asText(fallback.trackPrefix), HologramStyle.clamp(node.path("track-opacity").asInt(fallback.trackOpacity), 0, 255), HologramStyle.clamp(node.path("size").asInt(fallback.size), 1, 10), Math.max(0.0, Math.min(5.0, node.path("height").asDouble(fallback.height))), HologramStyle.clamp(node.path("line-width").asInt(fallback.lineWidth), 40, 600), HologramStyle.clamp(node.path("lines-before").asInt(fallback.linesBefore), 0, 6), HologramStyle.clamp(node.path("lines-after").asInt(fallback.linesAfter), 0, 6), node.path("shadow").asBoolean(fallback.shadow), node.path("see-through").asBoolean(fallback.seeThrough), HologramStyle.clamp(node.path("fade-ticks").asInt(fallback.fadeTicks), 0, 20), node.path("slide").asBoolean(fallback.slide), node.path("countdown").asBoolean(fallback.countdown));
    }

    public static HologramStyle fromJsonString(String json, HologramStyle fallback) {
        if (json == null || json.isBlank()) {
            return fallback;
        }
        try {
            return HologramStyle.fromJson(Json.parse(json), fallback);
        }
        catch (Exception e) {
            return fallback;
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int clampBrightness(int value) {
        return value < 0 ? -1 : Math.min(15, value);
    }

    private record Cached(Config config, int generation, HologramStyle style) {
    }
}

