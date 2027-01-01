/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.util;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

final class ProxyCheck {
    private static final String TARGET = "www.youtube.com";
    private static final int TIMEOUT_MS = 10000;
    private static final long QUIET_MS = 60000L;
    private static final AtomicLong lastFailureCheck = new AtomicLong();

    private ProxyCheck() {
    }

    static void afterFailure(String host, int port, String user, String password, Logger log, String what) {
        long before;
        long now = System.currentTimeMillis();
        if (now - (before = lastFailureCheck.get()) < 60000L || !lastFailureCheck.compareAndSet(before, now)) {
            return;
        }
        ProxyCheck.start(host, port, user, password, log, "after a failed request to " + what);
    }

    static void start(String host, int port, String user, String password, Logger log, String why) {
        Thread thread = new Thread(() -> ProxyCheck.run(host, port, user, password, log, why), "CDisc proxy check");
        thread.setDaemon(true);
        thread.start();
    }

    private static void run(String host, int port, String user, String password, Logger log, String why) {
        String proxy = host + ":" + port;
        log.info("Proxy check (" + why + "): connecting to " + proxy + (user != null ? " with a login" : " without a login") + ", Java " + System.getProperty("java.version") + ".");
        try {
            ProxyCheck.check(host, port, user, password, log, proxy);
        }
        catch (Exception e) {
            log.log(Level.WARNING, "Proxy check failed unexpectedly: " + ProxyCheck.describe(e), e);
        }
    }

    /*
     * Exception decompiling
     */
    private static void check(String host, int port, String user, String password, Logger log, String proxy) throws IOException {
        /*
         * This method has failed to decompile.  When submitting a bug report, please provide this stack trace, and (if you hold appropriate legal rights) the relevant class file.
         * 
         * org.benf.cfr.reader.util.ConfusedCFRException: Started 5 blocks at once
         *     at org.benf.cfr.reader.bytecode.analysis.opgraph.Op04StructuredStatement.getStartingBlocks(Op04StructuredStatement.java:412)
         *     at org.benf.cfr.reader.bytecode.analysis.opgraph.Op04StructuredStatement.buildNestedBlocks(Op04StructuredStatement.java:487)
         *     at org.benf.cfr.reader.bytecode.analysis.opgraph.Op03SimpleStatement.createInitialStructuredBlock(Op03SimpleStatement.java:736)
         *     at org.benf.cfr.reader.bytecode.CodeAnalyser.getAnalysisInner(CodeAnalyser.java:850)
         *     at org.benf.cfr.reader.bytecode.CodeAnalyser.getAnalysisOrWrapFail(CodeAnalyser.java:278)
         *     at org.benf.cfr.reader.bytecode.CodeAnalyser.getAnalysis(CodeAnalyser.java:201)
         *     at org.benf.cfr.reader.entities.attributes.AttributeCode.analyse(AttributeCode.java:94)
         *     at org.benf.cfr.reader.entities.Method.analyse(Method.java:531)
         *     at org.benf.cfr.reader.entities.ClassFile.analyseMid(ClassFile.java:1055)
         *     at org.benf.cfr.reader.entities.ClassFile.analyseTop(ClassFile.java:942)
         *     at org.benf.cfr.reader.Driver.doJarVersionTypes(Driver.java:257)
         *     at org.benf.cfr.reader.Driver.doJar(Driver.java:139)
         *     at org.benf.cfr.reader.CfrDriverImpl.analyse(CfrDriverImpl.java:76)
         *     at org.benf.cfr.reader.Main.main(Main.java:54)
         */
        throw new IllegalStateException("Decompilation failed");
    }

    private static byte[] readHead(InputStream in) throws IOException {
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        while (head.size() < 16384) {
            int b;
            try {
                b = in.read();
            }
            catch (SocketTimeoutException e) {
                if (head.size() != 0) break;
                throw e;
            }
            if (b < 0) {
                if (head.size() != 0) break;
                throw new EOFException();
            }
            head.write(b);
            String text = head.toString(StandardCharsets.ISO_8859_1);
            if ((text.length() != 2 || text.charAt(0) >= ' ') && (text.startsWith("HT") || text.length() < 2 || text.length() < 80 && b != 10) && !text.endsWith("\r\n\r\n") && !text.endsWith("\n\n")) continue;
            break;
        }
        return head.toByteArray();
    }

    private static boolean isHttp(byte[] head) {
        return new String(head, StandardCharsets.ISO_8859_1).startsWith("HTTP/");
    }

    private static String notHttp(byte[] head) {
        int first = head[0] & 0xFF;
        if (first == 21 || first == 22) {
            return " answered in TLS. This port expects an HTTPS proxy; CDisc talks plain HTTP to the proxy.";
        }
        if (first == 5 || first == 0 && head.length > 1 && (head[1] == 90 || head[1] == 91)) {
            return " answered in SOCKS. Only HTTP proxies are supported; use its HTTP port.";
        }
        StringBuilder shown = new StringBuilder();
        for (byte b : head) {
            shown.append(b >= 32 && b < 127 ? (char)b : (char)'.');
        }
        return " did not answer in HTTP: " + String.valueOf(shown) + ".";
    }

    private static int statusCode(String statusLine) {
        String[] parts = statusLine.split(" ");
        try {
            return parts.length > 1 ? Integer.parseInt(parts[1]) : -1;
        }
        catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String header(List<String> lines, String name) {
        List<String> found = ProxyCheck.headers(lines, name);
        return found.isEmpty() ? null : found.get(0);
    }

    private static List<String> headers(List<String> lines, String name) {
        ArrayList<String> found = new ArrayList<String>();
        String prefix = name.toLowerCase(Locale.ROOT) + ":";
        for (String line : lines) {
            if (!line.toLowerCase(Locale.ROOT).startsWith(prefix)) continue;
            found.add(line.substring(prefix.length()).trim());
        }
        return found;
    }

    static String describe(Throwable e) {
        String message = e.getMessage();
        return e.getClass().getSimpleName() + (String)(message == null || message.isBlank() ? "" : ": " + message);
    }

    private static /* synthetic */ boolean lambda$check$0(String o) {
        return o.toLowerCase(Locale.ROOT).startsWith("basic");
    }
}

