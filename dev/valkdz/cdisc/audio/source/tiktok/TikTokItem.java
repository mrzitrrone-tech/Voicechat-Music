/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.tiktok;

public record TikTokItem(String id, String title, String author, String handle, long durationMs, String artworkUrl, String mediaUrl, String mimeType, String via) {
    public String pageUrl() {
        return "https://www.tiktok.com/@" + (this.handle == null ? "" : this.handle) + "/video/" + this.id;
    }

    public boolean isMp3() {
        return this.mimeType != null && this.mimeType.startsWith("audio/mpeg");
    }
}

