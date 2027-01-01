/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.feature.local;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.audio.source.music.BackendMusicTrack;
import dev.valkdz.cdisc.audio.source.youtube.DirectAudioTrack;
import dev.valkdz.cdisc.audio.source.youtube.SabrAudioTrack;
import dev.valkdz.cdisc.audio.source.youtube.SabrSeekableInputStream;
import dev.valkdz.cdisc.feature.local.FileNames;
import dev.valkdz.cdisc.feature.local.LocalMusicLibrary;
import dev.valkdz.cdisc.util.NetProxy;
import dev.valkdz.cdisc.util.SafeUrl;
import dev.valkdz.cdisc.util.Tasks;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileAttribute;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

public final class LocalDownloader {
    private static final int MAX_REDIRECTS = 5;
    private static final int BUFFER_BYTES = 65536;
    private static final long RANGE_BYTES = 0x4000000L;
    private static final String RANGE_REFUSED = "416";
    private final Main plugin;
    private final ExecutorService workers;
    private final HttpClient http;

    public LocalDownloader(Main plugin) {
        this.plugin = plugin;
        this.workers = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "CDisc-Download");
            t.setDaemon(true);
            return t;
        });
        this.http = NetProxy.apply(HttpClient.newBuilder()).connectTimeout(Duration.ofSeconds(15L)).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    public void shutdown() {
        this.workers.shutdownNow();
    }

    public void download(String url, String desiredName, Consumer<Result> callback) {
        this.run(() -> this.fetch(url, desiredName, null), callback);
    }

    public void download(AudioTrack track, String backendUrl, String desiredName, Consumer<Result> callback) {
        this.run(() -> this.fetchTrack(track, backendUrl, desiredName), callback);
    }

    private void run(Fetch fetch, Consumer<Result> callback) {
        this.workers.submit(() -> {
            Result result;
            try {
                result = fetch.get();
            }
            catch (Exception e) {
                result = new Result(Status.IO_ERROR, LocalDownloader.describe(e));
            }
            Result finished = result;
            Tasks.global((Plugin)this.plugin, () -> callback.accept(finished));
        });
    }

    private Limits limits() {
        LocalMusicLibrary library = this.plugin.getLocalMusic();
        if (library == null || !library.isEnabled()) {
            return null;
        }
        if (!this.plugin.cdiscConfig().isDownloadEnabled()) {
            return null;
        }
        return new Limits(library, this.plugin.cdiscConfig().getDownloadMaxBytes(), this.plugin.cdiscConfig().getLocalExtensions(), this.plugin.cdiscConfig().getDownloadTimeoutSeconds());
    }

    private Result fetchTrack(AudioTrack track, String backendUrl, String desiredName) throws Exception {
        Limits limits = this.limits();
        if (limits == null) {
            return new Result(Status.DISABLED, null);
        }
        if (track instanceof DirectAudioTrack) {
            DirectAudioTrack direct = (DirectAudioTrack)track;
            Result saved = this.fetch(direct.url(), desiredName, direct.mimeType());
            if (saved.status() != Status.HTTP_ERROR || backendUrl == null) {
                return saved;
            }
            Bukkit.getLogger().warning("[CDisc] The direct link answered " + saved.detail() + "; asking the backend for the track instead.");
        } else if (track instanceof SabrAudioTrack) {
            SabrAudioTrack sabr = (SabrAudioTrack)track;
            Result saved = this.fromSabr(limits, sabr, desiredName, backendUrl == null);
            if (saved != null) {
                return saved;
            }
        } else if (track instanceof BackendMusicTrack) {
            BackendMusicTrack music = (BackendMusicTrack)track;
            BackendMusicTrack.Download source = music.openForDownload();
            if (source.hls() == null) {
                return this.fetch(source.url(), desiredName, source.mimeType());
            }
            try (InputStream in = source.hls();){
                Result result = this.save(limits, in, -1L, "audio/mpeg", null, track.getInfo().uri, desiredName);
                return result;
            }
        }
        if (backendUrl != null) {
            return this.fetch(backendUrl, desiredName, null);
        }
        String identifier = track.getInfo().identifier;
        if (LocalDownloader.isHttpSource(track) && identifier != null && identifier.regionMatches(true, 0, "http", 0, 4)) {
            return this.fetch(identifier, desiredName, null);
        }
        return new Result(Status.NO_STREAM, LocalDownloader.sourceNameOf(track));
    }

    /*
     * Enabled aggressive block sorting
     * Enabled unnecessary exception pruning
     * Enabled aggressive exception aggregation
     */
    private Result fromSabr(Limits limits, SabrAudioTrack sabr, String desiredName, boolean lastChance) throws Exception {
        try (SabrSeekableInputStream stream = sabr.openStream();){
            Result saved = this.save(limits, stream, -1L, sabr.mimeType(), null, sabr.getInfo().identifier, desiredName);
            String truncation = stream.truncation();
            if (saved.ok() && truncation != null) {
                Bukkit.getLogger().warning("[CDisc] " + truncation);
                if (!lastChance) {
                    this.discard(limits, saved.detail());
                    Result result2 = null;
                    return result2;
                }
            }
            Result result = saved;
            return result;
        }
        catch (Exception e) {
            if (lastChance) {
                throw e;
            }
            Bukkit.getLogger().warning("[CDisc] SABR could not hand over the whole track (" + LocalDownloader.describe(e) + "); asking the backend for it instead.");
            return null;
        }
    }

    private void discard(Limits limits, String name) {
        if (name == null) {
            return;
        }
        try {
            Path written = limits.library().root().resolve(name).normalize();
            if (written.startsWith(limits.library().root())) {
                Files.deleteIfExists(written);
            }
        }
        catch (IOException | RuntimeException e) {
            Bukkit.getLogger().warning("[CDisc] Could not remove the truncated download " + name + ": " + LocalDownloader.describe(e));
        }
    }

    private static boolean isHttpSource(AudioTrack track) {
        return "http".equals(LocalDownloader.sourceNameOf(track));
    }

    private static String sourceNameOf(AudioTrack track) {
        return track.getSourceManager() == null ? "?" : track.getSourceManager().getSourceName();
    }

    private Result fetch(String url, String desiredName, String mimeHint) throws IOException, InterruptedException {
        Limits limits = this.limits();
        if (limits == null) {
            return new Result(Status.DISABLED, null);
        }
        Hop first = this.open(url, 0L, limits.timeout(), true);
        if (first.failure() != null && RANGE_REFUSED.equals(first.failure().detail())) {
            first = this.open(url, 0L, limits.timeout(), false);
        }
        if (first.failure() != null) {
            return first.failure();
        }
        try (InputStream in = this.wholeOf(first, limits.timeout());){
            String contentType = first.response().headers().firstValue("content-type").orElse("");
            if (mimeHint != null && (contentType.isBlank() || contentType.startsWith("application/octet-stream"))) {
                contentType = mimeHint;
            }
            Result result = this.save(limits, in, first.total(), contentType, first.response().headers().firstValue("content-disposition").orElse(null), first.url(), desiredName);
            return result;
        }
    }

    private Hop open(String url, long from, int timeout, boolean ranged) throws IOException, InterruptedException {
        String current = url == null ? "" : url.trim();
        for (int hop = 0; hop <= 5; ++hop) {
            HttpRequest request;
            SafeUrl.Verdict verdict = SafeUrl.judge(current);
            if (verdict != SafeUrl.Verdict.OK) {
                return Hop.failed(new Result(verdict == SafeUrl.Verdict.PRIVATE_ADDRESS ? Status.BLOCKED_ADDRESS : Status.BAD_URL, current));
            }
            try {
                HttpRequest.Builder building = HttpRequest.newBuilder(URI.create(current)).header("User-Agent", "CDisc/" + this.plugin.getDescription().getVersion()).header("Accept", "*/*").timeout(Duration.ofSeconds(timeout)).GET();
                if (ranged) {
                    building.header("Range", "bytes=" + from + "-" + (from + 0x4000000L - 1L));
                }
                request = building.build();
            }
            catch (IllegalArgumentException e) {
                return Hop.failed(new Result(Status.BAD_URL, current));
            }
            HttpResponse<InputStream> response = this.http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            int code = response.statusCode();
            if (code >= 300 && code < 400) {
                Optional<String> location = response.headers().firstValue("location");
                response.body().close();
                if (location.isEmpty()) {
                    return Hop.failed(new Result(Status.HTTP_ERROR, String.valueOf(code)));
                }
                if ((current = LocalDownloader.resolveRedirect(current, location.get())) != null) continue;
                return Hop.failed(new Result(Status.BAD_URL, location.get()));
            }
            if (code != 200 && code != 206) {
                response.body().close();
                return Hop.failed(new Result(Status.HTTP_ERROR, String.valueOf(code)));
            }
            return new Hop(response, current, LocalDownloader.totalOf(response, from), null);
        }
        return Hop.failed(new Result(Status.HTTP_ERROR, "too many redirects"));
    }

    private static long totalOf(HttpResponse<InputStream> response, long from) {
        long length;
        int slash;
        String range = response.headers().firstValue("content-range").orElse(null);
        if (range != null && (slash = range.lastIndexOf(47)) >= 0 && slash < range.length() - 1) {
            try {
                return Long.parseLong(range.substring(slash + 1).trim());
            }
            catch (NumberFormatException numberFormatException) {
                // empty catch block
            }
        }
        if ((length = response.headers().firstValueAsLong("content-length").orElse(-1L)) < 0L) {
            return -1L;
        }
        return response.statusCode() == 200 ? length : from + length;
    }

    private InputStream wholeOf(Hop first, int timeout) {
        long end = first.total();
        if (first.response().statusCode() != 206 || end <= 0x4000000L) {
            return first.response().body();
        }
        return new RangedStream(first, timeout);
    }

    private Result save(Limits limits, InputStream in, long declared, String contentType, String contentDisposition, String urlHint, String desiredName) throws IOException {
        if (declared > limits.maxBytes()) {
            return new Result(Status.TOO_LARGE, LocalDownloader.human(declared));
        }
        String type = contentType == null ? "" : contentType;
        String name = FileNames.choose(desiredName, contentDisposition, urlHint, type, limits.allowed());
        if (name == null) {
            return new Result(Status.BAD_TYPE, type.isEmpty() ? "?" : type);
        }
        Path root = limits.library().root();
        Path target = root.resolve(name).normalize();
        if (!target.startsWith(root)) {
            return new Result(Status.BAD_URL, name);
        }
        if (Files.exists(target, new LinkOption[0])) {
            return new Result(Status.NAME_TAKEN, name);
        }
        Path temp = Files.createTempFile(root, ".cdisc-", ".part", new FileAttribute[0]);
        try {
            long written = LocalDownloader.copyCapped(in, temp, limits.maxBytes());
            if (written < 0L) {
                Files.deleteIfExists(temp);
                return new Result(Status.TOO_LARGE, LocalDownloader.human(limits.maxBytes()));
            }
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
        }
        catch (IOException e) {
            Files.deleteIfExists(temp);
            throw e;
        }
        Tasks.global((Plugin)this.plugin, limits.library()::reload);
        return new Result(Status.OK, name);
    }

    private static long copyCapped(InputStream in, Path target, long maxBytes) throws IOException {
        byte[] buffer = new byte[65536];
        long total = 0L;
        try (OutputStream out = Files.newOutputStream(target, new OpenOption[0]);){
            int read;
            while ((read = in.read(buffer)) != -1) {
                if ((total += (long)read) > maxBytes) {
                    long l = -1L;
                    return l;
                }
                out.write(buffer, 0, read);
            }
        }
        return total;
    }

    private static String resolveRedirect(String from, String location) {
        try {
            return new URI(from).resolve(location.trim()).toString();
        }
        catch (IllegalArgumentException | URISyntaxException e) {
            return null;
        }
    }

    private static String human(long bytes) {
        if (bytes < 1024L) {
            return bytes + " B";
        }
        if (bytes < 0x100000L) {
            return bytes / 1024L + " KB";
        }
        return String.format(Locale.ROOT, "%.1f MB", (double)bytes / 1048576.0);
    }

    private static String describe(Throwable e) {
        String message = e.getMessage();
        return message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
    }

    private static interface Fetch {
        public Result get() throws Exception;
    }

    private record Limits(LocalMusicLibrary library, long maxBytes, Set<String> allowed, int timeout) {
    }

    public record Result(Status status, String detail) {
        public boolean ok() {
            return this.status == Status.OK;
        }
    }

    public static enum Status {
        OK,
        DISABLED,
        BAD_URL,
        BLOCKED_ADDRESS,
        HTTP_ERROR,
        TOO_LARGE,
        BAD_TYPE,
        NAME_TAKEN,
        NO_STREAM,
        IO_ERROR;

    }

    private record Hop(HttpResponse<InputStream> response, String url, long total, Result failure) {
        static Hop failed(Result result) {
            return new Hop(null, null, -1L, result);
        }
    }

    private final class RangedStream
    extends InputStream {
        private final int timeout;
        private final String url;
        private final long total;
        private InputStream current;
        private long position;

        RangedStream(Hop first, int timeout) {
            this.timeout = timeout;
            this.url = first.url();
            this.total = first.total();
            this.current = first.response().body();
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return this.read(one, 0, 1) < 0 ? -1 : one[0] & 0xFF;
        }

        @Override
        public int read(byte[] destination, int offset, int length) throws IOException {
            do {
                int read;
                if ((read = this.current.read(destination, offset, length)) > 0) {
                    this.position += (long)read;
                    return read;
                }
                if (read != 0) continue;
                return 0;
            } while (this.position < this.total && this.next());
            return -1;
        }

        private boolean next() throws IOException {
            this.current.close();
            try {
                Hop hop = LocalDownloader.this.open(this.url, this.position, this.timeout, true);
                if (hop.failure() != null) {
                    throw new IOException("The download stopped at " + this.position + " of " + this.total + " bytes: " + String.valueOf((Object)hop.failure().status()));
                }
                this.current = hop.response().body();
                return true;
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted part-way through a download", e);
            }
        }

        @Override
        public void close() throws IOException {
            this.current.close();
        }
    }
}

