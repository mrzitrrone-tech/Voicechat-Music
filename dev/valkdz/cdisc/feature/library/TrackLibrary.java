/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.feature.library;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.disc.ItemUtils;
import dev.valkdz.cdisc.util.Json;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileAttribute;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

public final class TrackLibrary {
    public static final String FOLDER = "library";
    private final Main plugin;
    private final File folder;
    private final Map<UUID, List<Track>> loaded = new ConcurrentHashMap<UUID, List<Track>>();
    private final ExecutorService writer = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "cdisc-library");
        thread.setDaemon(true);
        return thread;
    });

    public TrackLibrary(Main plugin) {
        this.plugin = plugin;
        this.folder = new File(plugin.getDataFolder(), FOLDER);
    }

    public boolean isEnabled() {
        return this.plugin.cdiscConfig().getLibrarySize() > 0;
    }

    public int capacity() {
        return this.plugin.cdiscConfig().getLibrarySize();
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public List<Track> tracks(UUID player) {
        List<Track> tracks;
        List<Track> list = tracks = this.of(player);
        synchronized (list) {
            return List.copyOf(tracks);
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public Track find(UUID player, String query) {
        List<Track> tracks;
        if (query == null) {
            return null;
        }
        List<Track> list = tracks = this.of(player);
        synchronized (list) {
            for (Track track : tracks) {
                if (!track.query().equals(query)) continue;
                return track;
            }
        }
        return null;
    }

    public boolean contains(UUID player, String query) {
        return this.find(player, query) != null;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public Added add(UUID player, Track track) {
        List<Track> tracks;
        List<Track> list = tracks = this.of(player);
        synchronized (list) {
            for (Track known : tracks) {
                if (!known.query().equals(track.query())) continue;
                return Added.ALREADY;
            }
            if (tracks.size() >= this.capacity()) {
                return Added.FULL;
            }
            tracks.add(0, track);
        }
        this.save(player);
        return Added.ADDED;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public boolean remove(UUID player, String query) {
        boolean removed;
        List<Track> tracks;
        List<Track> list = tracks = this.of(player);
        synchronized (list) {
            removed = tracks.removeIf(track -> track.query().equals(query));
        }
        if (removed) {
            this.save(player);
        }
        return removed;
    }

    public void unload(UUID player) {
        this.loaded.remove(player);
    }

    public void shutdown() {
        this.writer.shutdown();
        try {
            this.writer.awaitTermination(5L, TimeUnit.SECONDS);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private List<Track> of(UUID player) {
        return this.loaded.computeIfAbsent(player, this::readAfterWrites);
    }

    private List<Track> readAfterWrites(UUID player) {
        try {
            return this.writer.submit(() -> this.read(player)).get();
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        catch (ExecutionException | RejectedExecutionException exception) {
            // empty catch block
        }
        return this.read(player);
    }

    private File fileOf(UUID player) {
        return new File(this.folder, String.valueOf(player) + ".json");
    }

    private List<Track> read(UUID player) {
        List<Track> tracks = Collections.synchronizedList(new ArrayList());
        File file = this.fileOf(player);
        if (!file.isFile()) {
            return tracks;
        }
        try {
            Json root = Json.parse(Files.readString(file.toPath(), StandardCharsets.UTF_8));
            for (Json entry : root.get("tracks").values()) {
                String query = entry.get("query").text();
                if (query == null || query.isBlank()) continue;
                tracks.add(new Track(query, entry.get("fallback").text(), entry.get("title").asText("No name"), entry.get("author").text(), entry.get("fetch").text(), entry.get("length").asLong(0L), entry.get("live").asBoolean(false), entry.get("added").asLong(0L), entry.get("disc").text()));
            }
        }
        catch (IOException | RuntimeException e) {
            this.plugin.getLogger().log(Level.WARNING, "The library of " + String.valueOf(player) + " could not be read", e);
        }
        return tracks;
    }

    private void save(UUID player) {
        List<Track> snapshot = this.tracks(player);
        Json root = Json.object();
        Json list = root.putArray("tracks");
        for (Track track : snapshot) {
            Json entry = Json.object().put("query", track.query()).put("title", track.title()).put("length", track.lengthMs()).put("live", track.live()).put("added", track.addedAt());
            if (track.fallback() != null) {
                entry.put("fallback", track.fallback());
            }
            if (track.author() != null) {
                entry.put("author", track.author());
            }
            if (track.fetch() != null) {
                entry.put("fetch", track.fetch());
            }
            if (track.disc() != null) {
                entry.put("disc", track.disc());
            }
            list.add(entry);
        }
        String text = root.toPrettyString();
        try {
            this.writer.execute(() -> this.write(player, text));
        }
        catch (RejectedExecutionException e) {
            this.write(player, text);
        }
    }

    private void write(UUID player, String text) {
        try {
            Files.createDirectories(this.folder.toPath(), new FileAttribute[0]);
            File file = this.fileOf(player);
            File temp = new File(this.folder, String.valueOf(player) + ".json.tmp");
            Files.writeString(temp.toPath(), (CharSequence)text, StandardCharsets.UTF_8, new OpenOption[0]);
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        }
        catch (IOException e) {
            this.plugin.getLogger().log(Level.WARNING, "The library of " + String.valueOf(player) + " could not be saved", e);
        }
    }

    public record Track(String query, String fallback, String title, String author, String fetch, long lengthMs, boolean live, long addedAt, String disc) {
        public ItemUtils.Hint hint() {
            return this.lengthMs > 0L || this.live ? new ItemUtils.Hint(null, this.lengthMs, this.live, null, 0L, null) : null;
        }

        public String name() {
            return this.author == null || this.author.isBlank() ? this.title : this.author + " - " + this.title;
        }
    }

    public static enum Added {
        ADDED,
        ALREADY,
        FULL;

    }
}

