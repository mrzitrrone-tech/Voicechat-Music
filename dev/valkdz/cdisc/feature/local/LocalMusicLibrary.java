/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.command.CommandSender
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.feature.local;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.audio.player.AudioTrack;
import dev.valkdz.cdisc.feature.local.LocalTrackSettings;
import dev.valkdz.cdisc.feature.lyrics.SyncedLyrics;
import dev.valkdz.cdisc.permission.PermissionRule;
import dev.valkdz.cdisc.permission.Perms;
import dev.valkdz.cdisc.util.Tasks;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileAttribute;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;

public final class LocalMusicLibrary {
    public static final String PREFIX = "local:";
    private static final String ALT_PREFIX = "music:";
    private static final long REFRESH_INTERVAL_MS = 30000L;
    private static final int MAX_DEPTH = 8;
    private final Main plugin;
    private final AtomicBoolean scanning = new AtomicBoolean();
    private volatile Path root;
    private volatile Set<String> extensions = Set.of();
    private volatile int maxFiles;
    private volatile Scan scan = Scan.EMPTY;
    private volatile Settings settings = Settings.EMPTY;
    private final Object settingsLock = new Object();
    private final Map<String, LocalTrackSettings> savedDuringScan = new HashMap<String, LocalTrackSettings>();
    private final Set<String> badSettingsReported = ConcurrentHashMap.newKeySet();
    private volatile long indexedAt;
    private volatile boolean truncationReported;
    private volatile boolean encodingReported;
    private final Map<String, String> aliases = new ConcurrentHashMap<String, String>();
    private final Map<Path, Unwritten> unwritten = new ConcurrentHashMap<Path, Unwritten>();
    private final Object writeLock = new Object();

    public LocalMusicLibrary(Main plugin) {
        this.plugin = plugin;
        this.reload();
    }

    public void reload() {
        this.flushSettings();
        if (!this.plugin.cdiscConfig().isLocalEnabled()) {
            this.root = null;
            this.scan = Scan.EMPTY;
            this.settings = Settings.EMPTY;
            return;
        }
        this.extensions = this.plugin.cdiscConfig().getLocalExtensions();
        this.maxFiles = this.plugin.cdiscConfig().getLocalMaxFiles();
        this.truncationReported = false;
        Path folder = this.resolveFolder(this.plugin.cdiscConfig().getLocalFolder());
        if (folder == null) {
            this.root = null;
            this.scan = Scan.EMPTY;
            this.settings = Settings.EMPTY;
            return;
        }
        if (!folder.equals(this.root)) {
            this.scan = Scan.EMPTY;
            this.settings = Settings.EMPTY;
        }
        this.badSettingsReported.clear();
        this.root = folder;
        this.indexedAt = 0L;
        this.rescan();
    }

    private Path resolveFolder(String configured) {
        try {
            Path path = Paths.get(configured, new String[0]);
            if (!path.isAbsolute()) {
                path = this.plugin.getDataFolder().toPath().resolve(path);
            }
            Files.createDirectories(path, new FileAttribute[0]);
            return path.toRealPath(new LinkOption[0]);
        }
        catch (IOException | InvalidPathException e) {
            this.plugin.getLogger().warning("Local music folder '" + configured + "' can't be used: " + e.getMessage() + ". The local: source is off.");
            return null;
        }
    }

    public boolean isEnabled() {
        return this.root != null;
    }

    public Path root() {
        return this.root;
    }

    public static boolean isLocalQuery(String query) {
        return LocalMusicLibrary.stripPrefix(query) != null;
    }

    public static String stripPrefix(String query) {
        if (query == null) {
            return null;
        }
        String trimmed = query.trim();
        if (trimmed.regionMatches(true, 0, PREFIX, 0, PREFIX.length())) {
            return trimmed.substring(PREFIX.length()).trim();
        }
        if (trimmed.regionMatches(true, 0, ALT_PREFIX, 0, ALT_PREFIX.length())) {
            return trimmed.substring(ALT_PREFIX.length()).trim();
        }
        return null;
    }

    public List<String> index() {
        if (this.root != null && System.currentTimeMillis() - this.indexedAt > 30000L) {
            this.rescan();
        }
        return this.scan.names();
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private void rescan() {
        Path scanRoot = this.root;
        if (scanRoot == null || !this.scanning.compareAndSet(false, true)) {
            return;
        }
        this.indexedAt = System.currentTimeMillis();
        Object object = this.settingsLock;
        synchronized (object) {
            this.savedDuringScan.clear();
        }
        Runnable task = () -> {
            try {
                HashMap<String, LocalTrackSettings> found = new HashMap<String, LocalTrackSettings>();
                this.scan = this.walk(scanRoot, found);
                Object object = this.settingsLock;
                synchronized (object) {
                    found.putAll(this.savedDuringScan);
                    this.settings = Settings.of(found);
                }
            }
            catch (Exception e) {
                this.plugin.getLogger().warning("Couldn't read the local music folder: " + e.getMessage());
            }
            finally {
                this.scanning.set(false);
            }
        };
        if (this.plugin.isEnabled()) {
            Tasks.async((Plugin)this.plugin, task);
        } else {
            task.run();
        }
    }

    private Scan walk(Path scanRoot, Map<String, LocalTrackSettings> found) throws IOException {
        ArrayList<String> names = new ArrayList<String>();
        HashMap<String, Path> renamed = new HashMap<String, Path>();
        HashMap<String, String> rawNames = new HashMap<String, String>();
        URI base = scanRoot.toUri();
        boolean truncated = false;
        try (Stream<Path> walk = Files.walk(scanRoot, 8, new FileVisitOption[0]);){
            for (Path path : walk::iterator) {
                if (!Files.isRegularFile(path, new LinkOption[0]) || !this.hasAllowedExtension(path.getFileName().toString())) continue;
                if (names.size() >= this.maxFiles) {
                    truncated = true;
                    break;
                }
                String raw = scanRoot.relativize(path).toString().replace(File.separatorChar, '/');
                String real = LocalMusicLibrary.realName(base, path, raw);
                names.add(real);
                LocalTrackSettings own = this.readSettings(path, real);
                if (own != null) {
                    found.put(real, own);
                }
                if (real.equals(raw)) continue;
                renamed.put(real, path);
                rawNames.put(raw, real);
            }
        }
        if (!renamed.isEmpty() && !this.encodingReported) {
            this.encodingReported = true;
            this.plugin.getLogger().warning("Some file names in the local music folder can't be read in this server's encoding (" + System.getProperty("sun.jnu.encoding") + "). CDisc plays them anyway; start Java with LANG=C.UTF-8 so everything else can read them too.");
        }
        if (truncated && !this.truncationReported) {
            this.truncationReported = true;
            this.plugin.getLogger().warning("The local music folder holds more than " + this.maxFiles + " playable files; the rest are ignored. Raise local.max-files in sources.yml.");
        }
        names.sort(Comparator.comparing(LocalMusicLibrary::key));
        return new Scan(List.copyOf(names), Map.copyOf(renamed), Map.copyOf(rawNames));
    }

    private LocalTrackSettings readSettings(Path audio, String real) {
        Path file = LocalMusicLibrary.settingsPathOf(audio);
        if (file == null || !Files.isRegularFile(file, new LinkOption[0])) {
            return null;
        }
        try {
            return LocalTrackSettings.parse(Files.readString(file, StandardCharsets.UTF_8));
        }
        catch (IOException | RuntimeException e) {
            if (this.badSettingsReported.add(real)) {
                this.plugin.getLogger().warning("Couldn't read " + real + ".jsonc: " + e.getMessage() + ". The file plays with no settings of its own.");
            }
            return null;
        }
    }

    private static Path settingsPathOf(Path audio) {
        Path name = audio.getFileName();
        if (name == null) {
            return null;
        }
        try {
            return audio.resolveSibling(String.valueOf(name) + ".jsonc");
        }
        catch (InvalidPathException e) {
            return null;
        }
    }

    public LocalTrackSettings settingsOf(String relative) {
        return relative == null ? null : this.settings.byFile().get(LocalMusicLibrary.clean(relative));
    }

    public LocalTrackSettings settingsOf(AudioTrack track) {
        String address = this.addressOf(track);
        return address == null ? null : this.settingsOf(address.substring(PREFIX.length()));
    }

    public LocalTrackSettings.Shown shown(String query, String title, String author) {
        String relative = LocalMusicLibrary.stripPrefix(query);
        LocalTrackSettings own = relative == null ? null : this.settingsOf(this.find(relative));
        return own == null ? new LocalTrackSettings.Shown(title, author) : own.meta().apply(title, author);
    }

    public SyncedLyrics lyricsOf(AudioTrack track) {
        LocalTrackSettings own = this.settingsOf(track);
        return own == null ? null : own.lyrics(track.getDuration());
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public void saveSettings(String relative, LocalTrackSettings updated, Consumer<IOException> failed) throws IOException {
        Path base = this.root;
        if (base == null) {
            throw new IOException("the local music folder is off");
        }
        String real = LocalMusicLibrary.clean(relative);
        Path audio = this.scan.renamed().get(real);
        if (audio == null) {
            audio = base.resolve(real).normalize();
        }
        if (!audio.startsWith(base)) {
            throw new IOException("outside the music folder");
        }
        Path file = LocalMusicLibrary.settingsPathOf(audio);
        if (file == null) {
            throw new IOException("no file name");
        }
        Object object = this.settingsLock;
        synchronized (object) {
            this.savedDuringScan.put(real, updated);
            HashMap<String, LocalTrackSettings> byFile = new HashMap<String, LocalTrackSettings>(this.settings.byFile());
            byFile.put(real, updated);
            this.settings = Settings.of(byFile);
        }
        if (this.unwritten.put(file, new Unwritten(updated, failed)) != null) {
            return;
        }
        if (this.plugin.isEnabled()) {
            Tasks.async((Plugin)this.plugin, () -> this.writeOut(file));
        } else {
            this.writeOut(file);
        }
    }

    public void flushSettings() {
        for (Path file : List.copyOf(this.unwritten.keySet())) {
            this.writeOut(file);
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private void writeOut(Path file) {
        Object object = this.writeLock;
        synchronized (object) {
            Unwritten next = this.unwritten.remove(file);
            if (next == null) {
                return;
            }
            try {
                Path temp = Files.createTempFile(file.getParent(), ".cdisc-", ".part", new FileAttribute[0]);
                try {
                    Files.writeString(temp, (CharSequence)next.settings().write(), StandardCharsets.UTF_8, new OpenOption[0]);
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
                }
                finally {
                    Files.deleteIfExists(temp);
                }
            }
            catch (IOException e) {
                next.failed().accept(e);
            }
        }
    }

    public String ownerOfName(String name) {
        return name == null ? null : this.settings.byAlias().get(LocalMusicLibrary.key(name.trim()));
    }

    public boolean mayUse(CommandSender sender, String relative) {
        LocalTrackSettings own = this.settingsOf(relative);
        if (own == null || own.permissions().isEmpty() || sender == null) {
            return true;
        }
        return Perms.isAdmin(sender) || PermissionRule.parse(own.permissions()).test(sender);
    }

    public String shownName(String relative) {
        LocalTrackSettings own = this.settingsOf(relative);
        return own != null && own.name() != null && relative.equals(this.ownerOfName(own.name())) ? own.name() : relative;
    }

    static String realName(URI base, Path path, String raw) {
        URI relative = base.relativize(path.toUri());
        String decoded = relative.isAbsolute() ? null : relative.getPath();
        return decoded == null || decoded.isEmpty() ? raw : decoded;
    }

    private boolean hasAllowedExtension(String fileName) {
        int dot = fileName.lastIndexOf(46);
        if (dot < 0 || dot == fileName.length() - 1) {
            return false;
        }
        return this.extensions.contains(fileName.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    public String find(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String needle = LocalMusicLibrary.needleOf(name);
        if (needle.isEmpty()) {
            return null;
        }
        String aliased = this.settings.byAlias().get(needle);
        if (aliased != null && this.index().contains(aliased)) {
            return aliased;
        }
        String withoutExtension = null;
        for (String entry : this.index()) {
            String lower = LocalMusicLibrary.key(entry);
            if (lower.equals(needle)) {
                return entry;
            }
            int dot = lower.lastIndexOf(46);
            if (dot <= 0 || !lower.substring(0, dot).equals(needle) || withoutExtension != null) continue;
            withoutExtension = entry;
        }
        return withoutExtension;
    }

    public List<String> search(String name, int limit) {
        return this.search(name, limit, entry -> true);
    }

    public List<String> search(String name, int limit, Predicate<String> allowed) {
        if (limit <= 0) {
            return List.of();
        }
        String needle = LocalMusicLibrary.needleOf(name == null ? "" : name);
        List<String> entries = this.index();
        if (needle.isEmpty()) {
            return entries.stream().filter(allowed).limit(limit).toList();
        }
        LinkedHashSet<String> ranked = new LinkedHashSet<String>();
        block4: for (int rule = 0; rule < 3 && ranked.size() < limit; ++rule) {
            for (String entry : entries) {
                boolean hit;
                if (!allowed.test(entry)) continue;
                String lower = LocalMusicLibrary.key(LocalMusicLibrary.baseName(entry));
                String shown = LocalMusicLibrary.key(this.shownName(entry));
                if (!(hit = (switch (rule) {
                    case 0 -> {
                        if (lower.equals(needle) || LocalMusicLibrary.stripExtension(lower).equals(needle) || shown.equals(needle)) {
                            yield true;
                        }
                        yield false;
                    }
                    case 1 -> {
                        if (lower.startsWith(needle) || shown.startsWith(needle)) {
                            yield true;
                        }
                        yield false;
                    }
                    default -> LocalMusicLibrary.key(entry).contains(needle) || shown.contains(needle);
                })) || !ranked.add(entry) || ranked.size() < limit) continue;
                continue block4;
            }
        }
        return List.copyOf(ranked);
    }

    public List<String> complete(String typed, int limit, CommandSender sender) {
        String name = LocalMusicLibrary.stripPrefix(typed);
        if (name == null) {
            return List.of();
        }
        ArrayList<String> shown = new ArrayList<String>();
        for (String entry : this.index()) {
            if (!this.mayUse(sender, entry)) continue;
            shown.add(this.shownName(entry));
        }
        return LocalMusicLibrary.completeAmong(shown, typed, name, limit);
    }

    public List<String> completeFiles(String typed, int limit) {
        return LocalMusicLibrary.completeAmong(this.index(), typed, typed, limit);
    }

    private static List<String> completeAmong(List<String> names, String typed, String name, int limit) {
        if (limit <= 0) {
            return List.of();
        }
        String needle = LocalMusicLibrary.needleOf(name);
        ArrayList<String> out = new ArrayList<String>();
        for (String entry : names) {
            if (entry.length() < name.length() || !LocalMusicLibrary.key(entry.substring(0, name.length())).equals(needle)) continue;
            out.add(typed + entry.substring(name.length()));
            if (out.size() < limit) continue;
            break;
        }
        return out;
    }

    public File fileFor(String relative) {
        Path candidate;
        Path base = this.root;
        if (base == null || relative == null || relative.isBlank()) {
            return null;
        }
        Path renamed = this.scan.renamed().get(LocalMusicLibrary.clean(relative));
        if (renamed != null) {
            File file = this.openable(renamed, LocalMusicLibrary.clean(relative));
            return file != null && file.isFile() && file.canRead() ? file : null;
        }
        try {
            candidate = base.resolve(LocalMusicLibrary.clean(relative)).normalize();
        }
        catch (InvalidPathException e) {
            return null;
        }
        if (!candidate.startsWith(base)) {
            return null;
        }
        File file = candidate.toFile();
        if (!file.isFile() || !file.canRead()) {
            return null;
        }
        if (!this.hasAllowedExtension(file.getName())) {
            return null;
        }
        return file;
    }

    private synchronized File openable(Path actual, String real) {
        File direct = actual.toFile();
        if (direct.isFile()) {
            return direct;
        }
        Path dir = this.plugin.getDataFolder().toPath().resolve("local-links");
        String name = String.valueOf(UUID.nameUUIDFromBytes(real.getBytes(StandardCharsets.UTF_8))) + "." + real.substring(real.lastIndexOf(46) + 1);
        Path link = dir.resolve(name);
        try {
            Files.createDirectories(dir, new FileAttribute[0]);
            Files.deleteIfExists(link);
            try {
                Files.createSymbolicLink(link, actual, new FileAttribute[0]);
            }
            catch (IOException | UnsupportedOperationException e) {
                Files.createLink(link, actual);
            }
        }
        catch (IOException e) {
            this.plugin.getLogger().warning("Couldn't reach local file '" + real + "': " + e.getMessage());
            return null;
        }
        File file = link.toFile();
        this.aliases.put(file.getAbsolutePath(), real);
        return file;
    }

    public String resolveToPath(String query) {
        String name = LocalMusicLibrary.stripPrefix(query);
        if (name == null || !this.isEnabled()) {
            return null;
        }
        String entry = this.find(name);
        File file = this.fileFor(entry == null ? name : entry);
        return file == null ? null : file.getAbsolutePath();
    }

    public String titleFor(String relative, String tagged) {
        boolean usable;
        boolean bl = usable = tagged != null && !tagged.isBlank() && !tagged.equals("Unknown title");
        if (usable) {
            return tagged;
        }
        return LocalMusicLibrary.stripExtension(LocalMusicLibrary.baseName(relative == null ? "" : relative));
    }

    public String addressOf(AudioTrack track) {
        if (track == null || track.getSourceManager() == null || !"local".equals(track.getSourceManager().getSourceName())) {
            return null;
        }
        String relative = this.relativize(track.getInfo().identifier);
        if (relative == null) {
            relative = this.relativize(track.getInfo().uri);
        }
        return relative == null ? null : PREFIX + relative;
    }

    private String relativize(String rawPath) {
        Path path;
        Path base = this.root;
        if (base == null || rawPath == null || rawPath.isBlank()) {
            return null;
        }
        String aliased = this.aliases.get(rawPath);
        if (aliased != null) {
            return aliased;
        }
        try {
            path = Paths.get(rawPath, new String[0]);
        }
        catch (InvalidPathException e) {
            return null;
        }
        if (!path.isAbsolute()) {
            return null;
        }
        if (!(path = path.normalize()).startsWith(base) || path.equals(base)) {
            return null;
        }
        String relative = base.relativize(path).toString().replace(File.separatorChar, '/');
        return this.scan.rawNames().getOrDefault(relative, relative);
    }

    private static String clean(String raw) {
        String path = raw.trim().replace('\\', '/');
        while (path.startsWith("/")) {
            path = path.substring(1);
        }
        return path;
    }

    private static String needleOf(String raw) {
        return LocalMusicLibrary.key(LocalMusicLibrary.clean(raw));
    }

    static String key(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFC).toLowerCase(Locale.ROOT).replace('\u0451', '\u0435');
    }

    private static String baseName(String path) {
        int slash = path.lastIndexOf(47);
        return slash < 0 ? path : path.substring(slash + 1);
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf(46);
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private record Scan(List<String> names, Map<String, Path> renamed, Map<String, String> rawNames) {
        static final Scan EMPTY = new Scan(List.of(), Map.of(), Map.of());
    }

    private record Settings(Map<String, LocalTrackSettings> byFile, Map<String, String> byAlias) {
        static final Settings EMPTY = new Settings(Map.of(), Map.of());

        static Settings of(Map<String, LocalTrackSettings> byFile) {
            HashMap byAlias = new HashMap();
            byFile.entrySet().stream().filter(e -> ((LocalTrackSettings)e.getValue()).name() != null).sorted(Map.Entry.comparingByKey()).forEach(e -> byAlias.putIfAbsent(LocalMusicLibrary.key(((LocalTrackSettings)e.getValue()).name()), (String)e.getKey()));
            return new Settings(Map.copyOf(byFile), Map.copyOf(byAlias));
        }
    }

    private record Unwritten(LocalTrackSettings settings, Consumer<IOException> failed) {
    }
}

