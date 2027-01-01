/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.feature.lyrics.chat;

public record ChatMessage(String author, String color, String text) {
    public static ChatMessage of(String author, String color, String text, int maxLength) {
        String name = ChatMessage.clean(author);
        Object words = ChatMessage.clean(text);
        if (name.isEmpty() || ((String)words).isEmpty()) {
            return null;
        }
        if (maxLength > 0 && ((String)words).codePointCount(0, ((String)words).length()) > maxLength) {
            words = ((String)words).substring(0, ((String)words).offsetByCodePoints(0, maxLength)).trim() + "\u2026";
        }
        return new ChatMessage(name, color, (String)words);
    }

    private static String clean(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace('\u00a7', ' ').replaceAll("\\s+", " ").trim();
    }
}

