/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.Color
 *  org.bukkit.Location
 *  org.bukkit.NamespacedKey
 *  org.bukkit.World
 *  org.bukkit.block.Block
 *  org.bukkit.entity.Display$Billboard
 *  org.bukkit.entity.Display$Brightness
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.entity.TextDisplay
 *  org.bukkit.entity.TextDisplay$TextAlignment
 *  org.bukkit.persistence.PersistentDataType
 *  org.bukkit.plugin.Plugin
 *  org.bukkit.util.Transformation
 *  org.joml.Vector3f
 */
package dev.valkdz.cdisc.feature.lyrics;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.config.Config;
import dev.valkdz.cdisc.feature.lyrics.HologramPresets;
import dev.valkdz.cdisc.feature.lyrics.HologramStyle;
import dev.valkdz.cdisc.feature.lyrics.LyricsMode;
import dev.valkdz.cdisc.feature.lyrics.LyricsPrefs;
import dev.valkdz.cdisc.feature.lyrics.LyricsQuery;
import dev.valkdz.cdisc.feature.lyrics.LyricsRenderer;
import dev.valkdz.cdisc.feature.lyrics.LyricsService;
import dev.valkdz.cdisc.feature.lyrics.LyricsStyle;
import dev.valkdz.cdisc.feature.lyrics.SyncedLyrics;
import dev.valkdz.cdisc.feature.lyrics.chat.ChatFeed;
import dev.valkdz.cdisc.jukebox.ChestPlaylist;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import dev.valkdz.cdisc.util.Colors;
import dev.valkdz.cdisc.util.DisplayCompat;
import dev.valkdz.cdisc.util.Tasks;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.Vector3f;

public final class LyricsDisplay {
    private static final String TAG_VALUE = "cdisc-lyrics-display";
    private static final double MIN_AUDIENCE_RANGE = 80.0;
    private static final double VIEW_RANGE_BLOCKS = 64.0;
    private static final int AUDIENCE_TICKS = 10;
    private static final long THINK_MS = 50L;
    private static final long FAILURE_LOG_MS = 60000L;
    private static final float[] SIZE_SCALE = new float[]{0.5f, 0.6f, 0.7f, 0.85f, 1.0f, 1.2f, 1.4f, 1.6f, 1.8f, 2.0f};
    private static final float LINE_HEIGHT = 0.25f;
    private static final int FOOTER_DROP_LINES = 2;
    private static final int FOOTER_SINK_LINES = 1;
    private static final int FOOTER_LINE_WIDTH = 1000;
    private static final int SWEEP_PASSES = 120;
    private static final double SWEEP_RADIUS = 4.0;
    private static final double SWEEP_HEIGHT = 8.0;
    private final Main plugin;
    private final LyricsService service;
    private final NamespacedKey displayKey;
    private final Map<Block, Hologram> states = new ConcurrentHashMap<Block, Hologram>();
    private final Set<UUID> awaiting = ConcurrentHashMap.newKeySet();
    private Tasks.Handle seating;
    private ScheduledExecutorService brain;
    private int sweepIn = 120;
    private long lastFailureAt;
    private volatile double audienceRangeSquared = 6400.0;
    private volatile Settings settings;
    private static final Frame NOTHING = new Frame(null, null, false);
    private static final long ANSWER_POLL_TICKS = 10L;
    private static final int ANSWER_POLL_LIMIT = 24;

    public LyricsDisplay(Main plugin, LyricsService service) {
        this.plugin = plugin;
        this.service = service;
        this.displayKey = new NamespacedKey((Plugin)plugin, "cdisc_lyrics_display");
    }

    public void start() {
        this.stop();
        this.seating = Tasks.globalTimer((Plugin)this.plugin, this::seatAll, 1L, 10L);
        this.brain = Executors.newSingleThreadScheduledExecutor(work -> {
            Thread thread = new Thread(work, "cdisc-lyrics");
            thread.setDaemon(true);
            return thread;
        });
        this.brain.scheduleAtFixedRate(this::thinkSafely, 50L, 50L, TimeUnit.MILLISECONDS);
    }

    public void stop() {
        if (this.seating != null) {
            this.seating.cancel();
            this.seating = null;
        }
        if (this.brain != null) {
            this.brain.shutdownNow();
            try {
                this.brain.awaitTermination(1L, TimeUnit.SECONDS);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            this.brain = null;
        }
    }

    public void clearAll() {
        for (Hologram state : this.states.values()) {
            state.closed = true;
            this.clearVariants(state);
        }
        this.states.clear();
    }

    public void clear(Block block) {
        Hologram state = this.states.remove(block);
        if (state == null) {
            return;
        }
        state.closed = true;
        Tasks.inRegion((Plugin)this.plugin, block, () -> this.clearVariants(state));
    }

    public void announce(Player player, Block block) {
        PlaybackManager.PlaybackInfo info = this.plugin.getAudioPlayerManager().getPlaybackInfo(block);
        if (info == null) {
            this.say(player, "\u00a77", "gui.lyrics.status_idle");
            return;
        }
        if (info.live()) {
            boolean chat = this.plugin.getLiveChat() != null && this.plugin.getLiveChat().supports(info.uri());
            this.say(player, chat ? "\u00a7a" : "\u00a77", chat ? "gui.lyrics.status_chat" : "gui.lyrics.status_live");
            return;
        }
        if (this.plugin.getPortableJukeboxManager() != null && this.plugin.getPortableJukeboxManager().isCarried(block)) {
            this.say(player, "\u00a77", "gui.lyrics.status_carried");
            return;
        }
        if (info.ownLyrics() != null) {
            this.say(player, "\u00a7a", "gui.lyrics.status_found");
            return;
        }
        LyricsQuery query = LyricsQuery.of(info.author(), info.title(), info.duration());
        if (!query.isUsable()) {
            this.say(player, "\u00a77", "gui.lyrics.status_missing");
            return;
        }
        if (this.settled(player, this.service.lookup(query))) {
            return;
        }
        this.say(player, "\u00a77", "gui.lyrics.status_searching");
        this.awaitAnswer(player, block, query);
    }

    private boolean settled(Player player, LyricsService.Result result) {
        switch (result.state()) {
            case FOUND: {
                this.say(player, "\u00a7a", "gui.lyrics.status_found");
                break;
            }
            case MISSING: {
                this.say(player, "\u00a77", "gui.lyrics.status_missing");
                break;
            }
            default: {
                return false;
            }
        }
        return true;
    }

    private void awaitAnswer(Player player, Block block, LyricsQuery query) {
        UUID who = player.getUniqueId();
        if (!this.awaiting.add(who)) {
            return;
        }
        Tasks.Handle[] poll = new Tasks.Handle[1];
        int[] asked = new int[]{0};
        Runnable give = () -> {
            this.awaiting.remove(who);
            if (poll[0] != null) {
                poll[0].cancel();
            }
        };
        poll[0] = Tasks.entityTimer((Plugin)this.plugin, (Entity)player, () -> {
            if (!player.isOnline() || !LyricsPrefs.mode(player).showsLyrics()) {
                give.run();
                return;
            }
            PlaybackManager.PlaybackInfo now = this.plugin.getAudioPlayerManager().getPlaybackInfo(block);
            if (now == null || !query.cacheKey().equals(LyricsQuery.of(now.author(), now.title(), now.duration()).cacheKey())) {
                give.run();
                return;
            }
            if (this.settled(player, this.service.lookup(query))) {
                give.run();
                return;
            }
            asked[0] = asked[0] + 1;
            if (asked[0] >= 24) {
                this.say(player, "\u00a77", "gui.lyrics.status_slow");
                give.run();
            }
        }, 10L, 10L);
    }

    private void say(Player player, String colour, String key) {
        player.sendMessage(colour + this.plugin.getMessageManager().get(player, key, new Object[0]));
    }

    public int sweepOrphans() {
        if (Tasks.isFolia()) {
            return 0;
        }
        int removed = 0;
        for (World world : this.plugin.getServer().getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (!this.isOurs(entity) || this.isMine(entity)) continue;
                entity.remove();
                ++removed;
            }
        }
        return removed;
    }

    private boolean isOurs(Entity entity) {
        return entity.getPersistentDataContainer().has(this.displayKey, PersistentDataType.STRING);
    }

    private boolean isMine(Entity entity) {
        for (Hologram state : this.states.values()) {
            for (Variant variant : state.variants.values()) {
                if (!entity.equals((Object)variant.entity) && !entity.equals((Object)variant.footer)) continue;
                return true;
            }
        }
        return false;
    }

    public Drawn drawn() {
        int total = 0;
        int watching = 0;
        for (Hologram state : this.states.values()) {
            for (Variant variant : state.variants.values()) {
                if (!LyricsDisplay.alive(variant)) continue;
                ++total;
                watching += variant.viewers.size();
            }
        }
        return new Drawn(total, watching);
    }

    private static boolean alive(Variant variant) {
        return !LyricsDisplay.gone((Entity)variant.entity);
    }

    private static boolean gone(Entity entity) {
        return entity == null || entity.isDead();
    }

    private void clearVariants(Hologram state) {
        for (Variant variant : state.variants.values()) {
            this.dropEntity(variant);
        }
        state.variants.clear();
        state.seats.clear();
        state.live = List.of();
    }

    private void dropEntity(Variant variant) {
        if (variant.entity != null) {
            for (UUID id : variant.shownTo) {
                Player viewer = Bukkit.getPlayer((UUID)id);
                if (viewer == null || !this.plugin.isEnabled()) continue;
                viewer.hideEntity((Plugin)this.plugin, (Entity)variant.entity);
            }
            TextDisplay going = variant.entity;
            Tasks.onEntity((Plugin)this.plugin, (Entity)going, () -> ((TextDisplay)going).remove());
            variant.entity = null;
        }
        variant.shownTo.clear();
        variant.shownText = null;
        this.dropFooter(variant);
    }

    private void dropFooter(Variant variant) {
        if (variant.footer != null) {
            for (UUID id : variant.footerShownTo) {
                Player viewer = Bukkit.getPlayer((UUID)id);
                if (viewer == null || !this.plugin.isEnabled()) continue;
                viewer.hideEntity((Plugin)this.plugin, (Entity)variant.footer);
            }
            TextDisplay going = variant.footer;
            Tasks.onEntity((Plugin)this.plugin, (Entity)going, () -> ((TextDisplay)going).remove());
            variant.footer = null;
        }
        variant.footerShownTo.clear();
        variant.shownFooter = null;
    }

    private Settings settings(Config config) {
        Settings fresh;
        Settings last = this.settings;
        int generation = config.generation();
        if (last != null && last.config() == config && last.generation() == generation) {
            return last;
        }
        double range = Math.max(80.0, (double)config.getLyricsViewRange() * 64.0);
        this.settings = fresh = new Settings(config, generation, config.isLyricsEnabled(), range * range, (long)config.getLyricsCountdownSeconds() * 1000L, config.getLyricsCountdownFilled(), config.getLyricsCountdownEmpty(), Math.max(1, config.getLyricsUpdateTicks()));
        return fresh;
    }

    private void seatAll() {
        boolean sweep;
        Config config = this.plugin.cdiscConfig();
        Settings now = this.settings(config);
        if (!now.enabled()) {
            if (!this.states.isEmpty()) {
                this.clearAll();
            }
            return;
        }
        this.audienceRangeSquared = now.rangeSquared();
        boolean bl = sweep = --this.sweepIn <= 0;
        if (sweep) {
            this.sweepIn = 120;
        }
        this.seatBlocks(HologramStyle.fromConfig(config), sweep);
    }

    private void seatBlocks(HologramStyle defaults, boolean sweep) {
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        if (apm == null) {
            return;
        }
        Set<Block> active = apm.activeBlockView();
        if (active.isEmpty()) {
            return;
        }
        Map<UUID, Spot> spots = this.spots(defaults);
        for (Block block : active) {
            Tasks.inRegion((Plugin)this.plugin, block, () -> {
                this.seat(block, this.states.computeIfAbsent(block, b -> new Hologram()), spots);
                if (sweep) {
                    this.sweepAround(block);
                }
            });
        }
    }

    private Map<UUID, Spot> spots(HologramStyle defaults) {
        HologramPresets presets = this.plugin.getHologramPresets();
        HashMap<UUID, Spot> spots = new HashMap<UUID, Spot>();
        for (Player online : Bukkit.getOnlinePlayers()) {
            UUID id = online.getUniqueId();
            Location at = online.getLocation();
            spots.put(id, new Spot(online, at.getWorld(), at.getX(), at.getY(), at.getZ(), new Seat(presets.orDefault(id, defaults), LyricsPrefs.mode(online))));
        }
        return spots;
    }

    private void seat(Block block, Hologram state, Map<UUID, Spot> spots) {
        if (state.closed) {
            return;
        }
        this.seatAudience(block, state, spots);
        state.live = List.copyOf(state.variants.values());
        for (Variant variant : state.variants.values()) {
            boolean lost;
            Frame wanted = variant.wanted;
            boolean bl = lost = wanted != null && wanted.text() != null && (LyricsDisplay.gone((Entity)variant.entity) || wanted.footer() != null && LyricsDisplay.gone((Entity)variant.footer));
            if (lost) {
                this.show(block, variant, wanted);
                continue;
            }
            if (!LyricsDisplay.alive(variant)) continue;
            this.showToViewers(variant);
        }
    }

    private void sweepAround(Block block) {
        World world = block.getWorld();
        if (!world.isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)) {
            return;
        }
        int removed = 0;
        for (Entity entity : world.getNearbyEntities(block.getLocation().add(0.5, 0.5, 0.5), 4.0, 8.0, 4.0)) {
            if (!this.isOurs(entity) || this.isMine(entity)) continue;
            entity.remove();
            ++removed;
        }
        if (removed > 0) {
            this.plugin.getLogger().warning("Removed " + removed + " stale lyrics hologram(s) found floating over a playing jukebox.");
        }
    }

    private void apply(Block block, Hologram state) {
        state.scheduled.set(false);
        if (state.closed) {
            return;
        }
        for (Variant variant : state.variants.values()) {
            Frame next = variant.pending.getAndSet(null);
            if (next == null) continue;
            variant.wanted = next.still();
            this.show(block, variant, next);
        }
    }

    private void show(Block block, Variant variant, Frame frame) {
        if (frame.text() == null) {
            this.dropEntity(variant);
            return;
        }
        HologramStyle style = variant.style;
        Location base = this.hologramLocation(block, style.height());
        if (base == null) {
            this.dropEntity(variant);
            return;
        }
        float line = 0.25f * LyricsDisplay.scaleFor(style.size());
        Location footerAt = base.clone().subtract(0.0, (double)(1.0f * line), 0.0);
        Location location = frame.footer() == null ? base : footerAt.clone().add(0.0, (double)(2.0f * line), 0.0);
        Config config = this.plugin.cdiscConfig();
        if (LyricsDisplay.gone((Entity)variant.entity)) {
            this.dropEntity(variant);
            variant.entity = this.spawn(location, style, config);
            if (variant.entity == null) {
                return;
            }
        } else if (LyricsDisplay.moved(variant.entity.getLocation(), location)) {
            Tasks.teleport((Entity)variant.entity, location);
        }
        if (frame.footer() != null) {
            this.placeFooter(variant, footerAt, style, config);
            if (variant.footer != null && !frame.footer().equals(variant.shownFooter)) {
                variant.footer.setText(frame.footer());
                variant.shownFooter = frame.footer();
            }
        } else {
            this.dropFooter(variant);
        }
        if (!frame.text().equals(variant.shownText)) {
            variant.entity.setText(frame.text());
            variant.shownText = frame.text();
        }
        this.showToViewers(variant);
        if (frame.slide()) {
            this.slide(variant);
        }
    }

    private void placeFooter(Variant variant, Location at, HologramStyle style, Config config) {
        if (!LyricsDisplay.gone((Entity)variant.footer)) {
            if (LyricsDisplay.moved(variant.footer.getLocation(), at)) {
                Tasks.teleport((Entity)variant.footer, at);
            }
            return;
        }
        this.dropFooter(variant);
        variant.footer = this.spawn(at, style, config);
        if (variant.footer != null) {
            variant.footer.setLineWidth(1000);
        }
    }

    private void slide(Variant variant) {
        TextDisplay entity = variant.entity;
        float scale = LyricsDisplay.scaleFor(variant.style.size());
        int fadeTicks = variant.style.fadeTicks();
        LyricsDisplay.applyTransform(entity, -0.25f * scale, scale, 0);
        Tasks.entityLater((Plugin)this.plugin, (Entity)entity, () -> LyricsDisplay.applyTransform(entity, 0.0f, scale, fadeTicks), 1L);
    }

    private void seatAudience(Block block, Hologram state, Map<UUID, Spot> spots) {
        double rangeSquared = this.audienceRangeSquared;
        Iterator<Map.Entry<UUID, Variant>> seated = state.seats.entrySet().iterator();
        while (seated.hasNext()) {
            Map.Entry<UUID, Variant> entry = seated.next();
            Spot spot = spots.get(entry.getKey());
            Variant variant2 = entry.getValue();
            if (spot != null && spot.near(block, rangeSquared) && variant2.mode == spot.seat().mode() && variant2.style.equals(spot.seat().style())) continue;
            this.leave(variant2, entry.getKey(), spot == null ? null : spot.player());
            seated.remove();
        }
        for (Map.Entry<UUID, Spot> entry : spots.entrySet()) {
            UUID id = entry.getKey();
            Spot spot = entry.getValue();
            if (spot.seat().mode() == LyricsMode.OFF || state.seats.containsKey(id) || !spot.near(block, rangeSquared)) continue;
            Variant variant3 = state.variants.computeIfAbsent(spot.seat(), Variant::new);
            variant3.viewers.add(id);
            state.seats.put(id, variant3);
        }
        state.variants.values().removeIf(variant -> {
            if (!variant.viewers.isEmpty()) {
                return false;
            }
            this.dropEntity((Variant)variant);
            return true;
        });
    }

    private void leave(Variant variant, UUID id, Player viewer) {
        variant.viewers.remove(id);
        if (variant.shownTo.remove(id) && viewer != null && !LyricsDisplay.gone((Entity)variant.entity)) {
            viewer.hideEntity((Plugin)this.plugin, (Entity)variant.entity);
        }
        if (variant.footerShownTo.remove(id) && viewer != null && !LyricsDisplay.gone((Entity)variant.footer)) {
            viewer.hideEntity((Plugin)this.plugin, (Entity)variant.footer);
        }
    }

    private void showToViewers(Variant variant) {
        Player viewer;
        for (UUID id : variant.viewers) {
            if (variant.shownTo.contains(id) || (viewer = Bukkit.getPlayer((UUID)id)) == null) continue;
            viewer.showEntity((Plugin)this.plugin, (Entity)variant.entity);
            variant.shownTo.add(id);
        }
        if (LyricsDisplay.gone((Entity)variant.footer)) {
            return;
        }
        for (UUID id : variant.viewers) {
            if (variant.footerShownTo.contains(id) || (viewer = Bukkit.getPlayer((UUID)id)) == null) continue;
            viewer.showEntity((Plugin)this.plugin, (Entity)variant.footer);
            variant.footerShownTo.add(id);
        }
    }

    private void thinkSafely() {
        try {
            this.think();
        }
        catch (Throwable t) {
            this.report(t);
        }
    }

    private void report(Throwable t) {
        long now = System.currentTimeMillis();
        if (now - this.lastFailureAt < 60000L) {
            return;
        }
        this.lastFailureAt = now;
        this.plugin.getLogger().log(Level.WARNING, "The lyrics display failed a pass", t);
    }

    private void think() {
        Settings now = this.settings(this.plugin.cdiscConfig());
        if (!now.enabled()) {
            return;
        }
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        if (apm == null) {
            return;
        }
        Set<Block> active = apm.activeBlockView();
        Iterator<Map.Entry<Block, Hologram>> held = this.states.entrySet().iterator();
        while (held.hasNext()) {
            Map.Entry<Block, Hologram> entry = held.next();
            if (active.contains(entry.getKey())) continue;
            held.remove();
            Hologram state = entry.getValue();
            state.closed = true;
            Tasks.inRegion((Plugin)this.plugin, entry.getKey(), () -> this.clearVariants(state));
        }
        for (Block block : active) {
            Hologram state = this.states.computeIfAbsent(block, b -> new Hologram());
            try {
                this.think(block, state, apm, now);
            }
            catch (RuntimeException e) {
                this.report(e);
            }
            if (!state.dirty) continue;
            state.dirty = false;
            if (!state.scheduled.compareAndSet(false, true)) continue;
            Tasks.inRegion((Plugin)this.plugin, block, () -> this.apply(block, state));
        }
    }

    private void think(Block block, Hologram state, PlaybackManager apm, Settings now) {
        List<Variant> live = state.live;
        PlaybackManager.PlaybackInfo info = apm.getPlaybackInfo(block);
        if (info == null || this.plugin.getPortableJukeboxManager() != null && this.plugin.getPortableJukeboxManager().isCarried(block)) {
            LyricsDisplay.hideAll(state, live);
            return;
        }
        ChatFeed.Snapshot chat = null;
        if (info.live()) {
            ChatFeed.Snapshot snapshot = chat = this.plugin.getLiveChat() == null ? null : this.plugin.getLiveChat().read(info.uri());
            if (chat == null) {
                LyricsDisplay.hideAll(state, live);
                return;
            }
        }
        if (info.duration() != state.trackDuration || !info.title().equals(state.trackTitle)) {
            state.trackTitle = info.title();
            state.trackDuration = info.duration();
            state.resetForNewTrack(live);
        }
        if (live.isEmpty()) {
            return;
        }
        boolean wantsLyrics = false;
        for (Variant variant : live) {
            wantsLyrics |= variant.mode.showsLyrics() && chat == null;
        }
        if (wantsLyrics && !state.wantedLyrics) {
            state.recheckIn = 0;
        }
        state.wantedLyrics = wantsLyrics;
        if (--state.recheckIn <= 0) {
            state.recheckIn = now.updateTicks();
            SyncedLyrics syncedLyrics = state.lyrics = wantsLyrics ? this.lookup(state, info) : null;
        }
        if (chat != null) {
            this.renderChat(state, live, info, chat, now);
        } else {
            this.render(state, live, info, apm.lyricsPosition(block, info, state.lyrics), now);
        }
    }

    private SyncedLyrics lookup(Hologram state, PlaybackManager.PlaybackInfo info) {
        LyricsService.Result result;
        if (info.ownLyrics() != null) {
            return info.ownLyrics();
        }
        if (state.query == null || !info.author().equals(state.queryAuthor)) {
            state.query = LyricsQuery.of(info.author(), info.title(), info.duration());
            state.queryAuthor = info.author();
        }
        return (result = this.service.lookup(state.query)).isFound() ? result.lyrics() : null;
    }

    private void render(Hologram state, List<Variant> live, PlaybackManager.PlaybackInfo info, long position, Settings now) {
        SyncedLyrics found = state.lyrics;
        int foundIndex = found == null ? -1 : found.indexAt(position);
        long fullCountdownMs = now.countdownMs();
        int foundCountdown = LyricsRenderer.countdownStep(found, position, fullCountdownMs);
        for (Variant variant : live) {
            long beat;
            SyncedLyrics lyrics = variant.mode.showsLyrics() ? found : null;
            String header = variant.mode.header(info.title(), info.author(), info.position(), info.duration());
            if (lyrics == null && header == null) {
                LyricsDisplay.hide(state, variant);
                continue;
            }
            int index = lyrics == null ? -1 : foundIndex;
            int countdownStep = lyrics == null ? 0 : foundCountdown;
            LyricsDisplay.step(variant, index, index < 0 ? 0 : Math.max(0, index - variant.style.linesBefore()));
            long frame = (long)index << 32 | (long)(countdownStep & 0xFFFF) << 16 | (long)(variant.fadeLeft & 0xFFFF);
            long l = beat = variant.style.moves() ? Colors.beat() : 0L;
            if (frame != variant.lastFrame || beat != variant.lastBeat || !Objects.equals(header, variant.lastHeader)) {
                variant.lastFrame = frame;
                variant.lastBeat = beat;
                variant.lastHeader = header;
                LyricsDisplay.offer(state, variant, LyricsDisplay.compose(variant, lyrics == null ? null : options -> LyricsRenderer.window(lyrics, position, options), header, fullCountdownMs, now));
            }
            if (variant.fadeLeft <= 0) continue;
            --variant.fadeLeft;
        }
    }

    private void renderChat(Hologram state, List<Variant> live, PlaybackManager.PlaybackInfo info, ChatFeed.Snapshot chat, Settings now) {
        int index = chat.index();
        for (Variant variant : live) {
            long beat;
            String header = variant.mode.liveHeader(info.title(), info.author(), info.position());
            if (!variant.mode.showsLyrics() || index < 0 && header == null) {
                LyricsDisplay.hide(state, variant);
                continue;
            }
            LyricsDisplay.step(variant, index, index);
            long frame = (long)index << 32 | (long)(variant.fadeLeft & 0xFFFF);
            long l = beat = variant.style.moves() ? Colors.beat() : 0L;
            if (frame != variant.lastFrame || beat != variant.lastBeat || !Objects.equals(header, variant.lastHeader)) {
                variant.lastFrame = frame;
                variant.lastBeat = beat;
                variant.lastHeader = header;
                LyricsDisplay.offer(state, variant, LyricsDisplay.compose(variant, index < 0 ? null : options -> LyricsRenderer.chat(chat.messages(), options, variant.style.textOpacity()), header, 0L, now));
            }
            if (variant.fadeLeft <= 0) continue;
            --variant.fadeLeft;
        }
    }

    private static Frame compose(Variant variant, Function<LyricsRenderer.Options, List<String>> body, String header, long fullCountdownMs, Settings now) {
        HologramStyle style = variant.style;
        LyricsRenderer.Options options = new LyricsRenderer.Options(style.linesBefore(), style.linesAfter(), style.lyricsStyle(), style.countdown() ? fullCountdownMs : 0L, now.countdownFilled(), now.countdownEmpty(), LyricsDisplay.fadeProgress(variant));
        ArrayList<String> lines = new ArrayList<String>();
        if (body != null) {
            lines.addAll((Collection)body.apply(options));
        }
        if (body == null && header != null) {
            lines.add(LyricsStyle.paint(style.trackColor(), header));
        }
        if (lines.isEmpty()) {
            return NOTHING;
        }
        String footer = body != null && header != null ? LyricsStyle.paint(style.trackColor(), header) : null;
        boolean slide = variant.slidePending;
        variant.slidePending = false;
        return new Frame(String.join((CharSequence)"\n", lines), footer, slide);
    }

    private static void hideAll(Hologram state, List<Variant> live) {
        for (Variant variant : live) {
            LyricsDisplay.hide(state, variant);
        }
    }

    private static void hide(Hologram state, Variant variant) {
        variant.lastFrame = Long.MIN_VALUE;
        variant.lastHeader = null;
        LyricsDisplay.offer(state, variant, NOTHING);
    }

    private static void offer(Hologram state, Variant variant, Frame frame) {
        Frame still = frame.still();
        if (!frame.slide() && still.equals(variant.posted)) {
            return;
        }
        variant.posted = still;
        variant.pending.getAndUpdate(old -> old != null && old.slide() && !frame.slide() ? new Frame(frame.text(), frame.footer(), true) : frame);
        state.dirty = true;
    }

    private static void step(Variant variant, int index, int first) {
        if (index == variant.lastIndex) {
            return;
        }
        HologramStyle style = variant.style;
        boolean stepped = variant.lastIndex != Integer.MIN_VALUE && index == variant.lastIndex + 1;
        boolean scrolled = stepped && variant.lastFirst != Integer.MIN_VALUE && first == variant.lastFirst + 1;
        variant.fadeLeft = stepped ? style.fadeTicks() : 0;
        variant.lastIndex = index;
        variant.lastFirst = first;
        if (scrolled && style.fadeTicks() > 0 && style.slide()) {
            variant.slidePending = true;
        }
    }

    private boolean inRange(Player player, Block block) {
        return player.getWorld().equals((Object)block.getWorld()) && player.getLocation().distanceSquared(block.getLocation()) <= this.audienceRangeSquared;
    }

    private static float fadeProgress(Variant variant) {
        int fadeTicks = variant.style.fadeTicks();
        if (fadeTicks <= 0 || variant.fadeLeft <= 0) {
            return 1.0f;
        }
        return 1.0f - (float)variant.fadeLeft / (float)fadeTicks;
    }

    private Location hologramLocation(Block block, double height) {
        World world = block.getWorld();
        if (!world.isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)) {
            return null;
        }
        double lift = ChestPlaylist.coveredByChest(block) ? 1.0 : 0.0;
        return block.getLocation().add(0.5, 0.5 + height + lift, 0.5);
    }

    private static boolean moved(Location from, Location to) {
        if (from.getWorld() == null || !from.getWorld().equals((Object)to.getWorld())) {
            return true;
        }
        return from.distanceSquared(to) > 0.0025;
    }

    private TextDisplay spawn(Location location, HologramStyle style, Config config) {
        World world = location.getWorld();
        if (world == null) {
            return null;
        }
        try {
            return (TextDisplay)world.spawn(location, TextDisplay.class, display -> {
                display.setBillboard(Display.Billboard.CENTER);
                display.setAlignment(TextDisplay.TextAlignment.CENTER);
                display.setViewRange(config.getLyricsViewRange());
                LyricsDisplay.applyStyle(display, style);
                display.setText(" ");
                DisplayCompat.setTeleportDuration((Entity)display, 3);
                display.setPersistent(false);
                display.setVisibleByDefault(false);
                display.getPersistentDataContainer().set(this.displayKey, PersistentDataType.STRING, (Object)TAG_VALUE);
            });
        }
        catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static void applyStyle(TextDisplay display, HologramStyle style) {
        display.setLineWidth(style.lineWidth());
        display.setShadowed(style.shadow());
        display.setSeeThrough(style.seeThrough());
        display.setBackgroundColor(LyricsDisplay.background(style));
        LyricsDisplay.applyBrightness(display, style.brightness());
        LyricsDisplay.applyTransform(display, 0.0f, LyricsDisplay.scaleFor(style.size()), 0);
    }

    public boolean showsOwnStyleTo(Player player) {
        for (Map.Entry<Block, Hologram> entry : this.states.entrySet()) {
            if (!this.inRange(player, entry.getKey())) continue;
            for (Variant variant : entry.getValue().variants.values()) {
                if (!LyricsDisplay.alive(variant)) continue;
                return true;
            }
        }
        return false;
    }

    public void presetChanged(Player player) {
        UUID id = player.getUniqueId();
        for (Hologram state : this.states.values()) {
            Variant seat = state.seats.remove(id);
            if (seat == null) continue;
            this.leave(seat, id, player);
        }
        this.seatBlocks(HologramStyle.fromConfig(this.plugin.cdiscConfig()), false);
    }

    private static void applyBrightness(TextDisplay display, int brightness) {
        display.setBrightness(brightness < 0 ? null : new Display.Brightness(Math.min(15, brightness), Math.min(15, brightness)));
    }

    private static Color background(HologramStyle style) {
        int alpha = Math.max(0, Math.min(255, style.backgroundOpacity()));
        int rgb = style.backgroundColor();
        return Color.fromARGB((int)alpha, (int)(rgb >> 16 & 0xFF), (int)(rgb >> 8 & 0xFF), (int)(rgb & 0xFF));
    }

    private static float scaleFor(int size) {
        return SIZE_SCALE[Math.max(1, Math.min(SIZE_SCALE.length, size)) - 1];
    }

    private static void applyTransform(TextDisplay display, float translationY, float scale, int interpolationTicks) {
        if (display == null || display.isDead()) {
            return;
        }
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(Math.max(0, interpolationTicks));
        Transformation current = display.getTransformation();
        display.setTransformation(new Transformation(new Vector3f(0.0f, translationY, 0.0f), current.getLeftRotation(), new Vector3f(scale, scale, scale), current.getRightRotation()));
    }

    private static final class Hologram {
        final Map<Seat, Variant> variants = new HashMap<Seat, Variant>();
        final Map<UUID, Variant> seats = new HashMap<UUID, Variant>();
        volatile List<Variant> live = List.of();
        volatile boolean closed;
        final AtomicBoolean scheduled = new AtomicBoolean();
        String trackTitle;
        long trackDuration = Long.MIN_VALUE;
        int recheckIn;
        SyncedLyrics lyrics;
        LyricsQuery query;
        String queryAuthor;
        boolean wantedLyrics;
        boolean dirty;

        private Hologram() {
        }

        void resetForNewTrack(List<Variant> live) {
            this.lyrics = null;
            this.query = null;
            this.recheckIn = 0;
            for (Variant variant : live) {
                variant.rewind();
            }
        }
    }

    private static final class Variant {
        final HologramStyle style;
        final LyricsMode mode;
        final AtomicReference<Frame> pending = new AtomicReference();
        final Set<UUID> viewers = new HashSet<UUID>();
        final Set<UUID> shownTo = new HashSet<UUID>();
        final Set<UUID> footerShownTo = new HashSet<UUID>();
        TextDisplay entity;
        TextDisplay footer;
        Frame wanted;
        String shownText;
        String shownFooter;
        Frame posted;
        String lastHeader;
        long lastFrame = Long.MIN_VALUE;
        long lastBeat;
        int lastIndex = Integer.MIN_VALUE;
        int lastFirst = Integer.MIN_VALUE;
        int fadeLeft;
        boolean slidePending;

        Variant(Seat seat) {
            this.style = seat.style();
            this.mode = seat.mode();
        }

        void rewind() {
            this.lastHeader = null;
            this.lastFrame = Long.MIN_VALUE;
            this.lastIndex = Integer.MIN_VALUE;
            this.lastFirst = Integer.MIN_VALUE;
            this.fadeLeft = 0;
            this.slidePending = false;
        }
    }

    public record Drawn(int total, int watching) {
    }

    private record Settings(Config config, int generation, boolean enabled, double rangeSquared, long countdownMs, String countdownFilled, String countdownEmpty, int updateTicks) {
    }

    private record Spot(Player player, World world, double x, double y, double z, Seat seat) {
        boolean near(Block block, double rangeSquared) {
            double dz;
            double dy;
            if (!this.world.equals((Object)block.getWorld())) {
                return false;
            }
            double dx = this.x - (double)block.getX();
            return dx * dx + (dy = this.y - (double)block.getY()) * dy + (dz = this.z - (double)block.getZ()) * dz <= rangeSquared;
        }
    }

    private record Seat(HologramStyle style, LyricsMode mode) {
    }

    private record Frame(String text, String footer, boolean slide) {
        Frame still() {
            return this.slide ? new Frame(this.text, this.footer, false) : this;
        }
    }
}

