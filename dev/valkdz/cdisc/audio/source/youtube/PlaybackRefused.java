/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.youtube;

import dev.valkdz.cdisc.audio.source.youtube.InnerTubePlayer;
import java.io.IOException;
import java.util.Locale;

public final class PlaybackRefused
extends IOException {
    private final String videoId;
    private final String status;
    private final String reason;
    private final String subreason;
    private final String title;
    private final String author;

    public PlaybackRefused(String videoId, InnerTubePlayer.PlayerResponse response) {
        super(PlaybackRefused.describe(videoId, response));
        this.videoId = videoId;
        this.status = response.playabilityStatus();
        this.reason = response.playabilityReason();
        this.subreason = response.playabilitySubreason();
        this.title = response.title();
        this.author = response.author();
    }

    private static String describe(String videoId, InnerTubePlayer.PlayerResponse response) {
        StringBuilder said = new StringBuilder("YouTube will not play ").append(videoId).append(": ").append(response.playabilityStatus());
        if (PlaybackRefused.notBlank(response.playabilityReason())) {
            said.append(" \u2014 ").append(response.playabilityReason());
        }
        if (PlaybackRefused.notBlank(response.playabilitySubreason())) {
            said.append(" (").append(response.playabilitySubreason()).append(')');
        }
        return said.toString();
    }

    public String videoId() {
        return this.videoId;
    }

    public String status() {
        return this.status;
    }

    public String title() {
        return this.title;
    }

    public String author() {
        return this.author;
    }

    public boolean needsAccount() {
        return !this.botCheck() && ("LOGIN_REQUIRED".equals(this.status) || "AGE_VERIFICATION_REQUIRED".equals(this.status) || "AGE_CHECK_REQUIRED".equals(this.status));
    }

    public boolean botCheck() {
        return PlaybackRefused.mentionsBot(this.reason) || PlaybackRefused.mentionsBot(this.subreason);
    }

    private static boolean mentionsBot(String text) {
        return text != null && text.toLowerCase(Locale.ROOT).contains("not a bot");
    }

    public boolean missing() {
        return "ERROR".equals(this.status) && !this.regional() && !this.botCheck();
    }

    public boolean regional() {
        return PlaybackRefused.mentionsRegion(this.reason) || PlaybackRefused.mentionsRegion(this.subreason);
    }

    private static boolean mentionsRegion(String text) {
        if (text == null) {
            return false;
        }
        String said = text.toLowerCase(Locale.ROOT);
        return said.contains("in your country") || said.contains("in your location") || said.contains("in your region") || said.contains("not available in the country") || said.contains("country you are in") || said.contains("blocked it") && said.contains("copyright");
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}

