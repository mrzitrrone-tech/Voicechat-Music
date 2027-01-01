/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.feature.lyrics.chat;

import dev.valkdz.cdisc.feature.lyrics.chat.ChatFeed;
import dev.valkdz.cdisc.feature.lyrics.chat.ChatMessage;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;

final class TwitchChat
extends ChatFeed {
    private static final URI SERVER = URI.create("wss://irc-ws.chat.twitch.tv:443");
    private static final String[] DEFAULT_COLORS = new String[]{"#FF0000", "#0000FF", "#008000", "#B22222", "#FF7F50", "#9ACD32", "#FF4500", "#2E8B57", "#DAA520", "#D2691E", "#5F9EA0", "#1E90FF", "#FF69B4", "#8A2BE2", "#00FF7F"};
    private final String channel;
    private final HttpClient http;
    private final ScheduledExecutorService timer;
    private final IntSupplier maxLength;
    private volatile WebSocket socket;
    private int failures;

    TwitchChat(String channel, HttpClient http, ScheduledExecutorService timer, IntSupplier maxLength) {
        this.channel = channel;
        this.http = http;
        this.timer = timer;
        this.maxLength = maxLength;
    }

    @Override
    void open() {
        if (this.closed) {
            return;
        }
        this.http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(15L)).buildAsync(SERVER, new Listener()).whenComplete((ws, error) -> {
            if (error != null) {
                this.retry();
            }
        });
    }

    @Override
    void shut() {
        WebSocket open = this.socket;
        this.socket = null;
        if (open != null) {
            open.abort();
        }
    }

    private void retry() {
        this.socket = null;
        if (this.closed) {
            return;
        }
        this.timer.schedule(this::open, TwitchChat.backoffMs(this.failures++), TimeUnit.MILLISECONDS);
    }

    private void handle(WebSocket ws, String line) {
        String name;
        Map<Object, Object> tags = Map.of();
        String rest = line;
        if (rest.startsWith("@")) {
            int space = rest.indexOf(32);
            if (space < 0) {
                return;
            }
            tags = TwitchChat.tags(rest.substring(1, space));
            rest = rest.substring(space + 1);
        }
        String login = null;
        if (rest.startsWith(":")) {
            int space = rest.indexOf(32);
            if (space < 0) {
                return;
            }
            String prefix = rest.substring(1, space);
            int bang = prefix.indexOf(33);
            login = bang > 0 ? prefix.substring(0, bang) : null;
            rest = rest.substring(space + 1);
        }
        if (rest.startsWith("PING")) {
            ws.sendText("PONG" + rest.substring(4), true);
            return;
        }
        if (rest.startsWith("RECONNECT")) {
            ws.abort();
            if (this.socket == ws) {
                this.retry();
            }
            return;
        }
        if (rest.startsWith("JOIN")) {
            this.failures = 0;
            return;
        }
        if (!rest.startsWith("PRIVMSG") || login == null) {
            return;
        }
        int text = rest.indexOf(" :");
        if (text < 0) {
            return;
        }
        String message = rest.substring(text + 2);
        if (message.startsWith("\u0001ACTION ")) {
            message = message.substring(8).replace("\u0001", "");
        }
        if ((name = tags.getOrDefault("display-name", "")).isBlank()) {
            name = login;
        }
        this.add(ChatMessage.of(name, TwitchChat.colorOf((String)tags.get("color"), login), message, this.maxLength.getAsInt()));
    }

    private static Map<String, String> tags(String raw) {
        HashMap<String, String> out = new HashMap<String, String>();
        for (String pair : raw.split(";")) {
            int eq = pair.indexOf(61);
            if (eq < 0) continue;
            out.put(pair.substring(0, eq), TwitchChat.unescape(pair.substring(eq + 1)));
        }
        return out;
    }

    private static String unescape(String value) {
        if (value.indexOf(92) < 0) {
            return value;
        }
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); ++i) {
            char c = value.charAt(i);
            if (c != '\\' || i + 1 >= value.length()) {
                if (c == '\\') continue;
                out.append(c);
                continue;
            }
            char next = value.charAt(++i);
            out.append(switch (next) {
                case 's' -> ' ';
                case ':' -> ';';
                case 'r' -> '\r';
                case 'n' -> '\n';
                default -> next;
            });
        }
        return out.toString();
    }

    static String colorOf(String tag, String login) {
        String hex = tag != null && tag.matches("#[0-9A-Fa-f]{6}") ? tag : TwitchChat.defaultColor(login);
        return TwitchChat.legacy(hex.substring(1).toLowerCase(Locale.ROOT));
    }

    private static String defaultColor(String login) {
        if (login == null || login.isEmpty()) {
            return DEFAULT_COLORS[0];
        }
        int sum = login.charAt(0) + login.charAt(login.length() - 1);
        return DEFAULT_COLORS[sum % DEFAULT_COLORS.length];
    }

    private static String legacy(String digits) {
        StringBuilder out = new StringBuilder(14).append('\u00a7').append('x');
        for (int i = 0; i < 6; ++i) {
            out.append('\u00a7').append(digits.charAt(i));
        }
        return out.toString();
    }

    private final class Listener
    implements WebSocket.Listener {
        private final StringBuilder partial = new StringBuilder();

        private Listener() {
        }

        @Override
        public void onOpen(WebSocket ws) {
            if (TwitchChat.this.closed) {
                ws.abort();
                return;
            }
            TwitchChat.this.socket = ws;
            ((CompletableFuture)ws.sendText("CAP REQ :twitch.tv/tags", true).thenCompose(w -> w.sendText("NICK justinfan" + ThreadLocalRandom.current().nextInt(10000, 99999), true))).thenCompose(w -> w.sendText("JOIN #" + TwitchChat.this.channel, true));
            ws.request(1L);
        }

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            this.partial.append(data);
            if (last) {
                String frame = this.partial.toString();
                this.partial.setLength(0);
                for (String line : frame.split("\r\n")) {
                    if (line.isEmpty()) continue;
                    TwitchChat.this.handle(ws, line);
                }
            }
            ws.request(1L);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket ws, int status, String reason) {
            if (TwitchChat.this.socket == ws) {
                TwitchChat.this.retry();
            }
            return null;
        }

        @Override
        public void onError(WebSocket ws, Throwable error) {
            if (TwitchChat.this.socket == ws) {
                TwitchChat.this.retry();
            }
        }
    }
}

