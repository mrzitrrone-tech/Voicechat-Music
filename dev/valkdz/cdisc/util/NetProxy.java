/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.util;

import dev.valkdz.cdisc.util.IpFamily;
import dev.valkdz.cdisc.util.ProxyCheck;
import dev.valkdz.cdisc.util.ProxyRelay;
import java.io.IOException;
import java.net.Authenticator;
import java.net.InetSocketAddress;
import java.net.PasswordAuthentication;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.logging.Logger;

public final class NetProxy {
    private static volatile Route route;
    private static volatile Logger logger;
    private static volatile Proxy relay;
    private static final ProxySelector SELECTOR;
    private static final Authenticator AUTHENTICATOR;

    private NetProxy() {
    }

    public static void prepare() {
        System.setProperty("jdk.http.auth.tunneling.disabledSchemes", "");
    }

    public static void configure(String address, String user, String password, Logger log) {
        Route before = route;
        boolean first = logger == null;
        logger = log;
        route = NetProxy.parse(address, user, password, log);
        Route now = route;
        if (now != null && now.user() != null) {
            relay = ProxyRelay.start(NetProxy::login, log);
        } else {
            relay = null;
            ProxyRelay.shutdown();
        }
        if (now != null) {
            ProxyCheck.start(now.host(), now.port(), now.user(), now.password(), log, first ? "startup" : "reload");
        }
        if (Objects.equals(before, now)) {
            return;
        }
        if (now == null) {
            if (before != null) {
                log.info("Outgoing requests go out directly again, not through a proxy.");
            }
            return;
        }
        log.info("Every outgoing request goes through the proxy at " + now.host() + ":" + now.port() + (now.user() != null ? ", with a login." : "."));
    }

    private static Route parse(String address, String user, String password, Logger log) {
        int at;
        if (address == null || address.isBlank()) {
            return null;
        }
        String rest = address.trim();
        int scheme = rest.indexOf("://");
        if (scheme >= 0) {
            if (rest.toLowerCase(Locale.ROOT).startsWith("socks")) {
                log.warning("proxy.address is a SOCKS proxy; only HTTP proxies are supported. Requests go out directly.");
                return null;
            }
            rest = rest.substring(scheme + 3);
        }
        if (rest.endsWith("/")) {
            rest = rest.substring(0, rest.length() - 1);
        }
        if ((at = rest.lastIndexOf(64)) >= 0) {
            String login = rest.substring(0, at);
            rest = rest.substring(at + 1);
            if (user == null || user.isBlank()) {
                int split = login.indexOf(58);
                user = split < 0 ? login : login.substring(0, split);
                password = split < 0 ? "" : login.substring(split + 1);
            }
        }
        int colon = rest.lastIndexOf(58);
        int port = -1;
        try {
            if (colon > 0) {
                port = Integer.parseInt(rest.substring(colon + 1));
            }
        }
        catch (NumberFormatException numberFormatException) {
            // empty catch block
        }
        if (port < 1 || port > 65535) {
            log.warning("proxy.address must look like host:port, not '" + address.trim() + "'. Requests go out directly.");
            return null;
        }
        boolean login = user != null && !user.isBlank();
        return new Route(rest.substring(0, colon), port, login ? user : null, login ? (password == null ? "" : password) : null);
    }

    public static void checkAfterFailure(String what) {
        Route r = route;
        Logger log = logger;
        if (r != null && log != null) {
            ProxyCheck.afterFailure(r.host(), r.port(), r.user(), r.password(), log, what);
        }
    }

    private static String[] login() {
        String[] stringArray;
        Route r = route;
        if (r == null || r.user() == null) {
            stringArray = null;
        } else {
            String[] stringArray2 = new String[4];
            stringArray2[0] = r.host();
            stringArray2[1] = String.valueOf(r.port());
            stringArray2[2] = r.user();
            stringArray = stringArray2;
            stringArray2[3] = r.password();
        }
        return stringArray;
    }

    public static void shutdown() {
        relay = null;
        ProxyRelay.shutdown();
    }

    public static String address() {
        Route r = route;
        return r == null ? null : r.host() + ":" + r.port();
    }

    public static HttpClient.Builder apply(HttpClient.Builder builder) {
        return builder.proxy(SELECTOR).authenticator(AUTHENTICATOR);
    }

    static {
        SELECTOR = new ProxySelector(){

            @Override
            public List<Proxy> select(URI uri) {
                Route r = route;
                if (r != null) {
                    Proxy hop = relay;
                    boolean tunnel = uri != null && "https".equalsIgnoreCase(uri.getScheme());
                    return List.of(hop != null && r.user() != null && tunnel ? hop : r.proxy());
                }
                Proxy family = IpFamily.proxyFor(uri);
                return List.of(family == null ? Proxy.NO_PROXY : family);
            }

            @Override
            public void connectFailed(URI uri, SocketAddress address, IOException e) {
            }
        };
        AUTHENTICATOR = new Authenticator(){

            @Override
            protected PasswordAuthentication getPasswordAuthentication() {
                Route r = route;
                return r != null && r.user() != null && this.getRequestorType() == Authenticator.RequestorType.PROXY ? new PasswordAuthentication(r.user(), r.password().toCharArray()) : null;
            }
        };
    }

    private record Route(String host, int port, String user, String password) {
        Proxy proxy() {
            return new Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved(this.host, this.port));
        }
    }
}

