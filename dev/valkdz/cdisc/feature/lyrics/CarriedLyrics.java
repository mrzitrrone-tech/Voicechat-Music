/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.ChatColor
 *  org.bukkit.Color
 *  org.bukkit.Location
 *  org.bukkit.NamespacedKey
 *  org.bukkit.World
 *  org.bukkit.block.Block
 *  org.bukkit.entity.Display$Billboard
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.entity.TextDisplay
 *  org.bukkit.entity.TextDisplay$TextAlignment
 *  org.bukkit.persistence.PersistentDataType
 *  org.bukkit.plugin.Plugin
 *  org.bukkit.scoreboard.DisplaySlot
 *  org.bukkit.scoreboard.Objective
 *  org.bukkit.scoreboard.Scoreboard
 *  org.bukkit.scoreboard.Team
 *  org.bukkit.util.Transformation
 *  org.joml.Vector3f
 */
package dev.valkdz.cdisc.feature.lyrics;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.config.Config;
import dev.valkdz.cdisc.config.PlayerPrefs;
import dev.valkdz.cdisc.feature.lyrics.HologramPresets;
import dev.valkdz.cdisc.feature.lyrics.HologramStyle;
import dev.valkdz.cdisc.feature.lyrics.LyricsPrefs;
import dev.valkdz.cdisc.feature.lyrics.LyricsRenderer;
import dev.valkdz.cdisc.feature.lyrics.LyricsService;
import dev.valkdz.cdisc.feature.lyrics.LyricsStyle;
import dev.valkdz.cdisc.feature.lyrics.SyncedLyrics;
import dev.valkdz.cdisc.feature.portable.PortableJukeboxManager;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import dev.valkdz.cdisc.util.DisplayCompat;
import dev.valkdz.cdisc.util.Tasks;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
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
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.Transformation;
import org.joml.Vector3f;

public final class CarriedLyrics {
    private static final String TAG_VALUE = "cdisc-carried-lyrics";
    private static final double HEIGHT = 2.5;
    private static final double MOVED_ENOUGH = 1.0E-4;
    private static final double MIN_AUDIENCE_RANGE = 80.0;
    private static final double VIEW_RANGE_BLOCKS = 64.0;
    private static final int AUDIENCE_PASSES = 2;
    private static final String OBJECTIVE = "cdisc_lyrics";
    private static final ChatColor[] ROW_KEYS = ChatColor.values();
    private static final int PREFIX_LIMIT = 64;
    private static final long THINK_MS = 50L;
    private static final long FAILURE_LOG_MS = 60000L;
    private final Main plugin;
    private final LyricsService service;
    private final NamespacedKey displayKey;
    private final Map<UUID, Shown> shown = new ConcurrentHashMap<UUID, Shown>();
    private Tasks.Handle task;
    private Tasks.Handle followTask;
    private ScheduledExecutorService brain;
    private long lastFailureAt;
    private volatile double audienceRangeSquared = 6400.0;
    private static final Plan HIDDEN = new Plan(null, List.of(), Map.of());

    public CarriedLyrics(Main plugin, LyricsService service) {
        this.plugin = plugin;
        this.service = service;
        this.displayKey = new NamespacedKey((Plugin)plugin, "cdisc_carried_lyrics");
    }

    public void start() {
        this.stop();
        this.task = Tasks.globalTimer((Plugin)this.plugin, this::tick, 5L, 5L);
        this.followTask = Tasks.globalTimer((Plugin)this.plugin, this::follow, 1L, 1L);
        this.brain = Executors.newSingleThreadScheduledExecutor(work -> {
            Thread thread = new Thread(work, TAG_VALUE);
            thread.setDaemon(true);
            return thread;
        });
        this.brain.scheduleAtFixedRate(this::thinkSafely, 50L, 50L, TimeUnit.MILLISECONDS);
    }

    public void stop() {
        if (this.task != null) {
            this.task.cancel();
            this.task = null;
        }
        if (this.followTask != null) {
            this.followTask.cancel();
            this.followTask = null;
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

    private void follow() {
        if (this.shown.isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, Shown> entry : this.shown.entrySet()) {
            Player player;
            Shown state = entry.getValue();
            if (state.overhead.isEmpty() || (player = Bukkit.getPlayer((UUID)entry.getKey())) == null) continue;
            Tasks.onEntity((Plugin)this.plugin, (Entity)player, () -> {
                Location at = player.getLocation().add(0.0, 2.5, 0.0);
                for (Overhead group : state.overhead.values()) {
                    if (CarriedLyrics.gone((Entity)group.entity)) continue;
                    this.moveTo(group, at);
                }
            });
        }
    }

    private void moveTo(Overhead group, Location at) {
        if (!group.entity.getWorld().equals((Object)at.getWorld())) {
            this.dropEntity(group);
            return;
        }
        Location sent = group.sentTo;
        if (sent != null && sent.getWorld() == at.getWorld() && sent.distanceSquared(at) <= 1.0E-4) {
            return;
        }
        group.sentTo = at;
        Tasks.teleport((Entity)group.entity, at);
    }

    public void clearAll() {
        for (UUID id : new ArrayList<UUID>(this.shown.keySet())) {
            this.clear(id);
        }
    }

    public int sweepOrphans() {
        if (Tasks.isFolia()) {
            return 0;
        }
        int removed = 0;
        for (World world : this.plugin.getServer().getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (!entity.getPersistentDataContainer().has(this.displayKey, PersistentDataType.STRING)) continue;
                entity.remove();
                ++removed;
            }
        }
        return removed;
    }

    private void tick() {
        Config config = this.plugin.cdiscConfig();
        PortableJukeboxManager portable = this.plugin.getPortableJukeboxManager();
        if (!config.isLyricsEnabled() || portable == null) {
            if (!this.shown.isEmpty()) {
                this.clearAll();
            }
            return;
        }
        Iterator<Map.Entry<UUID, Shown>> open = this.shown.entrySet().iterator();
        while (open.hasNext()) {
            UUID id = open.next().getKey();
            Player player = Bukkit.getPlayer((UUID)id);
            if (player != null && this.wants(player, portable)) continue;
            this.take(this.shown.get(id), player);
            open.remove();
        }
        double range = Math.max(80.0, (double)config.getLyricsViewRange() * 64.0);
        this.audienceRangeSquared = range * range;
        HologramStyle defaults = HologramStyle.fromConfig(config);
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!this.wants(player, portable)) continue;
            Tasks.onEntity((Plugin)this.plugin, (Entity)player, () -> this.draw(player, portable, config, defaults));
        }
    }

    private boolean wants(Player player, PortableJukeboxManager portable) {
        return portable.carryOf(player) != null && PlayerPrefs.showsLyricsScoreboard(player);
    }

    private void draw(Player player, PortableJukeboxManager portable, Config config, HologramStyle defaults) {
        PortableJukeboxManager.Carry carry = portable.carryOf(player);
        if (carry == null) {
            return;
        }
        Shown state = this.shown.computeIfAbsent(player.getUniqueId(), id -> new Shown());
        state.origin = carry.origin();
        Plan plan = state.plan;
        if (plan == null) {
            return;
        }
        if (plan == HIDDEN) {
            this.take(state, player);
            return;
        }
        if (!plan.lines().equals(state.lastLines)) {
            this.writeSidebar(player, state, plan);
            state.lastLines = plan.lines();
        }
        this.writeOverhead(player, state, plan, config, defaults);
    }

    private void thinkSafely() {
        try {
            this.think();
        }
        catch (Throwable t) {
            long now = System.currentTimeMillis();
            if (now - this.lastFailureAt < 60000L) {
                return;
            }
            this.lastFailureAt = now;
            this.plugin.getLogger().log(Level.WARNING, "The carried lyrics failed a pass", t);
        }
    }

    private void think() {
        if (this.shown.isEmpty()) {
            return;
        }
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        if (apm == null) {
            return;
        }
        Config config = this.plugin.cdiscConfig();
        HologramStyle defaults = HologramStyle.fromConfig(config);
        HologramPresets presets = this.plugin.getHologramPresets();
        for (Map.Entry<UUID, Shown> entry : this.shown.entrySet()) {
            Plan next;
            Shown state = entry.getValue();
            Block origin = state.origin;
            if (origin == null || (next = this.plan(state, origin, apm, presets.orDefault(entry.getKey(), defaults), config)).equals(state.plan)) continue;
            state.plan = next;
        }
    }

    private Plan plan(Shown state, Block origin, PlaybackManager apm, HologramStyle own, Config config) {
        PlaybackManager.PlaybackInfo info = apm.getPlaybackInfo(origin);
        if (info == null || info.live()) {
            return HIDDEN;
        }
        LyricsService.Result result = this.service.lookup(info);
        if (!result.isFound()) {
            return HIDDEN;
        }
        long at = apm.lyricsPosition(origin, info, result.lyrics());
        List<String> lines = this.window(result.lyrics(), at, own, own.lyricsStyle().withoutGradients(), config);
        if (lines.isEmpty()) {
            return HIDDEN;
        }
        HashMap<HologramStyle, String> overhead = new HashMap<HologramStyle, String>();
        for (HologramStyle style : state.styles) {
            overhead.put(style, String.join((CharSequence)"\n", this.window(result.lyrics(), at, style, style.lyricsStyle(), config)));
        }
        return new Plan(info.title(), lines, overhead);
    }

    private List<String> window(SyncedLyrics lyrics, long position, HologramStyle style, LyricsStyle colours, Config config) {
        return LyricsRenderer.window(lyrics, position, new LyricsRenderer.Options(style.linesBefore(), style.linesAfter(), colours, style.countdown() ? (long)config.getLyricsCountdownSeconds() * 1000L : 0L, config.getLyricsCountdownFilled(), config.getLyricsCountdownEmpty(), 1.0f));
    }

    private void writeSidebar(Player player, Shown state, Plan plan) {
        String key;
        int i;
        List<String> lines = plan.lines();
        if (state.board == null) {
            state.board = Bukkit.getScoreboardManager().getNewScoreboard();
            state.objective = state.board.registerNewObjective(OBJECTIVE, "dummy", this.plugin.getMessageManager().get(player, "gui.lyrics.sidebar_title", new Object[0]));
            state.objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        }
        state.objective.setDisplayName("\u00a7b" + CarriedLyrics.trim(plan.title(), 30));
        int score = lines.size();
        for (i = 0; i < lines.size() && i < ROW_KEYS.length; ++i) {
            key = ROW_KEYS[i].toString();
            Team row = state.board.getTeam("row" + i);
            if (row == null) {
                row = state.board.registerNewTeam("row" + i);
            }
            if (!row.hasEntry(key)) {
                row.addEntry(key);
            }
            row.setPrefix(CarriedLyrics.trim(lines.get(i), 64));
            state.objective.getScore(key).setScore(score--);
        }
        for (i = lines.size(); i < ROW_KEYS.length; ++i) {
            key = ROW_KEYS[i].toString();
            if (!state.board.getEntries().contains(key)) continue;
            state.board.resetScores(key);
        }
        if (!player.getScoreboard().equals((Object)state.board)) {
            player.setScoreboard(state.board);
        }
    }

    private void writeOverhead(Player carrier, Shown state, Plan plan, Config config, HologramStyle defaults) {
        if (--state.audienceIn <= 0) {
            state.audienceIn = 2;
            this.seatAudience(carrier, state, defaults);
            state.styles = List.copyOf(state.overhead.keySet());
        }
        if (state.overhead.isEmpty()) {
            return;
        }
        Location at = carrier.getLocation().add(0.0, 2.5, 0.0);
        for (Overhead group : state.overhead.values()) {
            String text;
            if (CarriedLyrics.gone((Entity)group.entity)) {
                this.dropEntity(group);
                group.entity = this.spawn(at, group.style, config);
                if (group.entity == null) continue;
                group.sentTo = at;
                group.viewersChanged = true;
            } else {
                this.moveTo(group, at);
                if (group.entity == null) continue;
            }
            if (group.viewersChanged) {
                this.showToViewers(group);
            }
            if ((text = plan.overhead().get(group.style)) == null || text.equals(group.lastText)) continue;
            group.entity.setText(text);
            group.lastText = text;
        }
    }

    private void seatAudience(Player carrier, Shown state, HologramStyle defaults) {
        HologramPresets presets = this.plugin.getHologramPresets();
        Iterator<Map.Entry<UUID, Overhead>> seated = state.seats.entrySet().iterator();
        while (seated.hasNext()) {
            Map.Entry<UUID, Overhead> entry = seated.next();
            Player viewer = Bukkit.getPlayer((UUID)entry.getKey());
            if (viewer != null && this.inRange(viewer, carrier) && LyricsPrefs.mode(viewer).showsLyrics() && entry.getValue().style.equals(presets.orDefault(entry.getKey(), defaults))) continue;
            this.leave(entry.getValue(), entry.getKey(), viewer);
            seated.remove();
        }
        for (Player online : Bukkit.getOnlinePlayers()) {
            UUID id = online.getUniqueId();
            if (state.seats.containsKey(id) || !this.inRange(online, carrier) || !LyricsPrefs.mode(online).showsLyrics()) continue;
            Overhead group2 = state.overhead.computeIfAbsent(presets.orDefault(id, defaults), Overhead::new);
            group2.viewers.add(id);
            group2.viewersChanged = true;
            state.seats.put(id, group2);
        }
        state.overhead.values().removeIf(group -> {
            if (!group.viewers.isEmpty()) {
                return false;
            }
            this.dropEntity((Overhead)group);
            return true;
        });
    }

    private boolean inRange(Player viewer, Player carrier) {
        return !viewer.getUniqueId().equals(carrier.getUniqueId()) && viewer.getWorld().equals((Object)carrier.getWorld()) && viewer.getLocation().distanceSquared(carrier.getLocation()) <= this.audienceRangeSquared;
    }

    private void leave(Overhead group, UUID id, Player viewer) {
        group.viewers.remove(id);
        if (group.shownTo.remove(id) && viewer != null && !CarriedLyrics.gone((Entity)group.entity)) {
            viewer.hideEntity((Plugin)this.plugin, (Entity)group.entity);
        }
    }

    private void showToViewers(Overhead group) {
        group.viewersChanged = false;
        for (UUID id : group.viewers) {
            Player viewer;
            if (group.shownTo.contains(id) || (viewer = Bukkit.getPlayer((UUID)id)) == null) continue;
            viewer.showEntity((Plugin)this.plugin, (Entity)group.entity);
            group.shownTo.add(id);
        }
    }

    private void dropEntity(Overhead group) {
        if (group.entity != null) {
            for (UUID id : group.shownTo) {
                Player viewer = Bukkit.getPlayer((UUID)id);
                if (viewer == null || !this.plugin.isEnabled()) continue;
                viewer.hideEntity((Plugin)this.plugin, (Entity)group.entity);
            }
            TextDisplay going = group.entity;
            Tasks.onEntity((Plugin)this.plugin, (Entity)going, () -> ((TextDisplay)going).remove());
            group.entity = null;
        }
        group.shownTo.clear();
        group.sentTo = null;
        group.lastText = null;
    }

    private TextDisplay spawn(Location at, HologramStyle style, Config config) {
        World world = at.getWorld();
        if (world == null) {
            return null;
        }
        try {
            return (TextDisplay)world.spawn(at, TextDisplay.class, display -> {
                display.setBillboard(Display.Billboard.CENTER);
                display.setAlignment(TextDisplay.TextAlignment.CENTER);
                display.setLineWidth(style.lineWidth());
                display.setShadowed(style.shadow());
                display.setSeeThrough(style.seeThrough());
                display.setViewRange(config.getLyricsViewRange());
                display.setBackgroundColor(Color.fromARGB((int)Math.max(0, Math.min(255, style.backgroundOpacity())), (int)(style.backgroundColor() >> 16 & 0xFF), (int)(style.backgroundColor() >> 8 & 0xFF), (int)(style.backgroundColor() & 0xFF)));
                float scale = 0.8f;
                display.setTransformation(new Transformation(new Vector3f(0.0f, 0.0f, 0.0f), display.getTransformation().getLeftRotation(), new Vector3f(scale, scale, scale), display.getTransformation().getRightRotation()));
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

    public void clear(UUID id) {
        Shown state = this.shown.remove(id);
        if (state != null) {
            this.take(state, Bukkit.getPlayer((UUID)id));
        }
    }

    public void presetChanged(Player player) {
        UUID id = player.getUniqueId();
        for (Shown state : this.shown.values()) {
            Overhead seat = state.seats.remove(id);
            if (seat != null) {
                this.leave(seat, id, player);
            }
            state.audienceIn = 0;
        }
    }

    private void take(Shown state, Player player) {
        if (state == null) {
            return;
        }
        for (Overhead group : state.overhead.values()) {
            this.dropEntity(group);
        }
        state.overhead.clear();
        state.seats.clear();
        state.styles = List.of();
        state.audienceIn = 0;
        if (player != null && player.isOnline() && state.board != null && player.getScoreboard().equals((Object)state.board)) {
            Tasks.onEntity((Plugin)this.plugin, (Entity)player, () -> player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard()));
        }
        state.board = null;
        state.objective = null;
        state.lastLines = List.of();
    }

    private static boolean gone(Entity entity) {
        return entity == null || entity.isDead();
    }

    private static String trim(String text, int limit) {
        if (text == null) {
            return "";
        }
        return text.length() <= limit ? text : text.substring(0, limit);
    }

    private static final class Shown {
        volatile Block origin;
        volatile List<HologramStyle> styles = List.of();
        volatile Plan plan;
        Scoreboard board;
        Objective objective;
        final Map<HologramStyle, Overhead> overhead = new HashMap<HologramStyle, Overhead>();
        final Map<UUID, Overhead> seats = new HashMap<UUID, Overhead>();
        int audienceIn;
        List<String> lastLines = List.of();

        private Shown() {
        }
    }

    private static final class Overhead {
        final HologramStyle style;
        final Set<UUID> viewers = new HashSet<UUID>();
        final Set<UUID> shownTo = new HashSet<UUID>();
        TextDisplay entity;
        Location sentTo;
        String lastText;
        boolean viewersChanged;

        Overhead(HologramStyle style) {
            this.style = style;
        }
    }

    private record Plan(String title, List<String> lines, Map<HologramStyle, String> overhead) {
    }
}

