/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.Location
 *  org.bukkit.Material
 *  org.bukkit.World
 *  org.bukkit.block.Block
 *  org.bukkit.block.BlockState
 *  org.bukkit.block.Jukebox
 *  org.bukkit.boss.BarColor
 *  org.bukkit.boss.BarFlag
 *  org.bukkit.boss.BarStyle
 *  org.bukkit.boss.BossBar
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.Listener
 *  org.bukkit.event.player.PlayerQuitEvent
 *  org.bukkit.event.player.PlayerToggleSneakEvent
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.jukebox;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.config.PlayerPrefs;
import dev.valkdz.cdisc.config.SneakMode;
import dev.valkdz.cdisc.disc.ItemUtils;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import dev.valkdz.cdisc.util.Chat;
import dev.valkdz.cdisc.util.Colors;
import dev.valkdz.cdisc.util.Tasks;
import dev.valkdz.cdisc.util.TimeUtils;
import dev.valkdz.cdisc.util.Titles;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Jukebox;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarFlag;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.plugin.Plugin;

public class TrackProgressDisplay
implements Listener {
    private static final int MAX_TARGET_DISTANCE = 6;
    private static final int PASS_TICKS = 5;
    private static final int SIGHT_REFRESH_PASSES = 4;
    private static final int HINT_RESEND_PASSES = 8;
    private static final double PROGRESS_STEPS = 200.0;
    private static final int HINT_RED = 255;
    private static final int HINT_GREEN = 217;
    private static final int HINT_BLUE = 102;
    private final Set<UUID> watching = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Bar> bars = new ConcurrentHashMap<UUID, Bar>();
    private final Map<UUID, Block> watchedBlocks = new ConcurrentHashMap<UUID, Block>();
    private final Map<UUID, Integer> hintAge = new ConcurrentHashMap<UUID, Integer>();
    private final Set<UUID> sneakHeld = ConcurrentHashMap.newKeySet();
    private final Set<UUID> crouching = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Sight> sights = new ConcurrentHashMap<UUID, Sight>();
    private final Main plugin;
    private Tasks.Handle task;
    private long ticks;

    public TrackProgressDisplay(Main plugin) {
        this.plugin = plugin;
    }

    public boolean isWatching(Player player) {
        return this.watching.contains(player.getUniqueId());
    }

    public boolean toggleWatching(Player player, Block block) {
        UUID id = player.getUniqueId();
        if (this.watching.remove(id)) {
            this.dropState(id);
            return false;
        }
        this.watching.add(id);
        this.watchedBlocks.put(id, block);
        return true;
    }

    public void stopWatching(Player player) {
        this.watching.remove(player.getUniqueId());
        this.dropState(player.getUniqueId());
    }

    public SneakMode sneakMode(Player player) {
        return PlayerPrefs.sneakMode(player, this.plugin.cdiscConfig().getSneakMode());
    }

    @EventHandler
    public void onToggleSneak(PlayerToggleSneakEvent e) {
        Player player = e.getPlayer();
        UUID id = player.getUniqueId();
        if (!e.isSneaking()) {
            this.crouching.remove(id);
            if (this.sneakHeld.contains(id)) {
                this.stopWatching(player);
            }
            return;
        }
        this.crouching.add(id);
        SneakMode mode = this.sneakMode(player);
        if (mode == SneakMode.OFF) {
            return;
        }
        Block target = this.raycast(player);
        if (!this.isPlayableJukebox(target)) {
            return;
        }
        if (mode == SneakMode.RELEASE) {
            this.hold(id, target);
            return;
        }
        if (!this.watching.remove(id)) {
            this.watching.add(id);
            this.watchedBlocks.put(id, target);
        } else {
            this.dropState(id);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player player = e.getPlayer();
        UUID id = player.getUniqueId();
        this.stopWatching(player);
        this.crouching.remove(id);
        this.sights.remove(id);
        PlayerPrefs.forget(id);
    }

    private void hold(UUID id, Block block) {
        this.watching.add(id);
        this.watchedBlocks.put(id, block);
        this.sneakHeld.add(id);
    }

    private Block raycast(Player player) {
        try {
            return player.getTargetBlockExact(6);
        }
        catch (Exception e) {
            return null;
        }
    }

    private Block look(Player player) {
        Location eye = player.getEyeLocation();
        Sight sight = this.sights.computeIfAbsent(player.getUniqueId(), id -> new Sight());
        if (sight.age > 0 && sight.age < 4 && sight.sees(eye)) {
            ++sight.age;
            return sight.block;
        }
        sight.remember(eye, this.raycast(player));
        return sight.block;
    }

    private void pickUpHeldSneaks() {
        for (UUID id : this.crouching) {
            if (this.watching.contains(id)) continue;
            Player player = this.plugin.getServer().getPlayer(id);
            if (player == null) {
                this.crouching.remove(id);
                continue;
            }
            if (this.sneakMode(player) != SneakMode.RELEASE) continue;
            Tasks.onEntity((Plugin)this.plugin, (Entity)player, () -> {
                if (!player.isSneaking()) {
                    this.crouching.remove(id);
                    return;
                }
                Block target = this.look(player);
                if (TrackProgressDisplay.isPlayingJukebox(this.plugin.getAudioPlayerManager(), target)) {
                    this.hold(id, target);
                }
            });
        }
    }

    private void run() {
        if (!this.crouching.isEmpty()) {
            this.pickUpHeldSneaks();
        }
        if (this.watching.isEmpty()) {
            return;
        }
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        for (UUID id : Set.copyOf(this.watching)) {
            Player player = this.plugin.getServer().getPlayer(id);
            if (player == null) {
                this.watching.remove(id);
                this.dropState(id);
                continue;
            }
            Tasks.onEntity((Plugin)this.plugin, (Entity)player, () -> this.follow(apm, id, player));
        }
    }

    private void follow(PlaybackManager apm, UUID id, Player player) {
        Block block;
        if (!this.watching.contains(id)) {
            return;
        }
        if (this.sneakHeld.contains(id) && !player.isSneaking()) {
            this.stopWatching(player);
            return;
        }
        Block target = this.look(player);
        boolean lookingAtPlayer = TrackProgressDisplay.isPlayingJukebox(apm, target);
        if (lookingAtPlayer) {
            this.watchedBlocks.put(id, target);
        }
        if ((block = this.watchedBlocks.get(id)) == null) {
            this.clearHint(id, player);
            return;
        }
        PlaybackManager.PlaybackInfo info = apm.getPlaybackInfo(block);
        if (info == null) {
            if (!apm.hasActiveSession(block)) {
                this.stopWatching(player);
            }
            return;
        }
        if (!apm.canHear(block, player.getLocation())) {
            this.clearHint(id, player);
            this.stopWatching(player);
            return;
        }
        this.updateBossBar(player, info);
        if (lookingAtPlayer) {
            this.showHint(id, player);
        } else {
            this.clearHint(id, player);
        }
    }

    private static boolean isPlayingJukebox(PlaybackManager apm, Block target) {
        return target != null && target.getType() == Material.JUKEBOX && apm.hasActiveSession(target);
    }

    private boolean isPlayableJukebox(Block target) {
        Jukebox jukebox;
        if (target == null || target.getType() != Material.JUKEBOX) {
            return false;
        }
        BlockState blockState = target.getState();
        if (!(blockState instanceof Jukebox) || !(jukebox = (Jukebox)blockState).hasRecord()) {
            return false;
        }
        return ItemUtils.isCdiscDisc(jukebox.getRecord());
    }

    private void updateBossBar(Player player, PlaybackManager.PlaybackInfo info) {
        double progress;
        String title;
        UUID id = player.getUniqueId();
        long second = info.position() / 1000L;
        BarColor color = this.plugin.cdiscConfig().getBossBarColor(info.live());
        Bar bar = this.bars.get(id);
        boolean changed = bar == null || bar.differs(info, second);
        String marked = changed ? this.title(player, info) : bar.marked;
        String string = title = changed ? Colors.finish(marked, Colors.phase()) : null;
        if (bar == null) {
            bar = new Bar(Bukkit.createBossBar((String)title, (BarColor)color, (BarStyle)BarStyle.SOLID, (BarFlag[])new BarFlag[0]));
            bar.marked = marked;
            this.bars.put(id, bar);
            bar.boss.addPlayer(player);
        } else {
            if (changed) {
                bar.boss.setTitle(title);
            }
            if (bar.boss.getColor() != color) {
                bar.boss.setColor(color);
            }
        }
        bar.marked = marked;
        if (changed) {
            bar.remember(info, second);
        }
        double d = progress = info.live() ? 1.0 : Math.rint(this.progressRatio(info.position(), info.duration()) * 200.0) / 200.0;
        if (progress != bar.progress) {
            bar.boss.setProgress(progress);
            bar.progress = progress;
        }
    }

    private String title(Player player, PlaybackManager.PlaybackInfo info) {
        String shown = Titles.shorten(info.title(), this.plugin.cdiscConfig().getTitleShowLimit());
        if (info.live()) {
            return this.plugin.getMessageManager().markedTrack(player, "bossbar.title_live", 0, info.author(), shown);
        }
        String progress = TimeUtils.formatProgress(info.position(), info.duration());
        return this.plugin.getMessageManager().markedTrack(player, "bossbar.title", 0, info.author(), shown, progress);
    }

    private void showHint(UUID id, Player player) {
        Integer age = this.hintAge.get(id);
        if (age != null && age < 8) {
            this.hintAge.put(id, age + 1);
            return;
        }
        this.sendHint(player, this.plugin.getMessageManager().marked(player, "actionbar.open_hint", new Object[0]));
        this.hintAge.put(id, 1);
    }

    private void sendHint(Player player, String marked) {
        Chat.actionBar(player, Colors.finish(marked, Colors.phase()), 255, 217, 102);
    }

    private void moveWaves() {
        for (UUID id : this.bars.keySet()) {
            Player player = this.plugin.getServer().getPlayer(id);
            if (player == null) continue;
            Tasks.onEntity((Plugin)this.plugin, (Entity)player, () -> this.moveWaves(id, player));
        }
    }

    private void moveWaves(UUID id, Player player) {
        Bar bar = this.bars.get(id);
        if (bar != null && Colors.moves(bar.marked)) {
            bar.boss.setTitle(Colors.finish(bar.marked, Colors.phase()));
        }
        if (!this.hintAge.containsKey(id)) {
            return;
        }
        String hint = this.plugin.getMessageManager().marked(player, "actionbar.open_hint", new Object[0]);
        if (Colors.moves(hint)) {
            this.sendHint(player, hint);
        }
    }

    private void tick() {
        long now;
        if ((now = this.ticks++) % 5L == 0L) {
            this.run();
        }
        if (!this.bars.isEmpty() && now % (long)Colors.waveTicks() == 0L) {
            this.moveWaves();
        }
    }

    private void clearHint(UUID id, Player player) {
        if (this.hintAge.remove(id) != null) {
            Chat.clearActionBar(player);
        }
    }

    private double progressRatio(long position, long duration) {
        if (duration <= 0L || duration == Long.MAX_VALUE) {
            return 0.0;
        }
        double ratio = (double)position / (double)duration;
        return Math.max(0.0, Math.min(1.0, ratio));
    }

    private void dropState(UUID id) {
        Bar bar = this.bars.remove(id);
        if (bar != null) {
            bar.boss.removeAll();
        }
        this.watchedBlocks.remove(id);
        this.hintAge.remove(id);
        this.sneakHeld.remove(id);
    }

    public void clearAll() {
        for (Bar bar : this.bars.values()) {
            bar.boss.removeAll();
        }
        this.bars.clear();
        this.watchedBlocks.clear();
        this.hintAge.clear();
        this.sneakHeld.clear();
        this.watching.clear();
        this.crouching.clear();
        this.sights.clear();
    }

    public void start() {
        for (Player player : this.plugin.getServer().getOnlinePlayers()) {
            if (!player.isSneaking()) continue;
            this.crouching.add(player.getUniqueId());
        }
        this.task = Tasks.globalTimer((Plugin)this.plugin, this::tick, 1L, 1L);
    }

    public void stop() {
        if (this.task != null) {
            this.task.cancel();
            this.task = null;
        }
    }

    private static final class Sight {
        World world;
        double x;
        double y;
        double z;
        float yaw;
        float pitch;
        Block block;
        int age;

        private Sight() {
        }

        boolean sees(Location eye) {
            return eye.getWorld() == this.world && eye.getX() == this.x && eye.getY() == this.y && eye.getZ() == this.z && eye.getYaw() == this.yaw && eye.getPitch() == this.pitch;
        }

        void remember(Location eye, Block found) {
            this.world = eye.getWorld();
            this.x = eye.getX();
            this.y = eye.getY();
            this.z = eye.getZ();
            this.yaw = eye.getYaw();
            this.pitch = eye.getPitch();
            this.block = found;
            this.age = 1;
        }
    }

    private static final class Bar {
        final BossBar boss;
        String author;
        String title;
        long second;
        long duration;
        boolean live;
        double progress = -1.0;
        volatile String marked;

        Bar(BossBar boss) {
            this.boss = boss;
        }

        boolean differs(PlaybackManager.PlaybackInfo info, long second) {
            return this.second != second || this.duration != info.duration() || this.live != info.live() || !info.title().equals(this.title) || !info.author().equals(this.author);
        }

        void remember(PlaybackManager.PlaybackInfo info, long second) {
            this.author = info.author();
            this.title = info.title();
            this.second = second;
            this.duration = info.duration();
            this.live = info.live();
        }
    }
}

