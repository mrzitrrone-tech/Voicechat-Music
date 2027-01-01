/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Material
 *  org.bukkit.SoundCategory
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Player
 *  org.bukkit.event.Event$Result
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.EventPriority
 *  org.bukkit.event.Listener
 *  org.bukkit.event.block.Action
 *  org.bukkit.event.player.PlayerInteractEvent
 *  org.bukkit.event.player.PlayerItemHeldEvent
 *  org.bukkit.event.player.PlayerJoinEvent
 *  org.bukkit.event.player.PlayerSwapHandItemsEvent
 *  org.bukkit.inventory.ItemStack
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.feature.horn;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.disc.ItemUtils;
import dev.valkdz.cdisc.feature.horn.GoatHorns;
import dev.valkdz.cdisc.feature.horn.HornClips;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import dev.valkdz.cdisc.util.Tasks;
import dev.valkdz.cdisc.voice.VoiceSession;
import dev.valkdz.cdisc.voice.anchor.SoundAnchor;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.bukkit.Material;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

public final class HornPlayer
implements Listener {
    private static final long LOAD_TIMEOUT_MS = 15000L;
    private final Main plugin;
    private final HornClips clips;
    private final Map<UUID, Blast> blasts = new ConcurrentHashMap<UUID, Blast>();
    private final ScheduledExecutorService pump = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "cdisc-horn-pump");
        thread.setDaemon(true);
        return thread;
    });
    private Tasks.Handle task;

    public HornPlayer(Main plugin) {
        this.plugin = plugin;
        this.clips = new HornClips(plugin);
    }

    public void start() {
        this.task = Tasks.globalTimer((Plugin)this.plugin, this::tick, 1L, 1L);
    }

    public void stop() {
        if (this.task != null) {
            this.task.cancel();
            this.task = null;
        }
        for (Blast blast : new ArrayList<Blast>(this.blasts.values())) {
            this.end(blast);
        }
        this.pump.shutdownNow();
        this.clips.shutdown();
    }

    public void prefetch(ItemStack item) {
        if (!GoatHorns.isRecorded(item) || !this.plugin.cdiscConfig().isGoatHornEnabled()) {
            return;
        }
        if (!this.plugin.getAudioPlayerManager().hasVoiceBackend()) {
            return;
        }
        this.clips.get(ItemUtils.readDiscData(item), GoatHorns.clipOf(this.plugin, item));
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void onHold(PlayerItemHeldEvent e) {
        this.prefetch(e.getPlayer().getInventory().getItem(e.getNewSlot()));
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        this.prefetch(e.getMainHandItem());
        this.prefetch(e.getOffHandItem());
    }

    @EventHandler(priority=EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        this.prefetch(e.getPlayer().getInventory().getItemInMainHand());
        this.prefetch(e.getPlayer().getInventory().getItemInOffHand());
    }

    @EventHandler(priority=EventPriority.HIGH)
    public void onBlow(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (e.useItemInHand() == Event.Result.DENY) {
            return;
        }
        ItemStack item = e.getItem();
        if (!GoatHorns.isRecorded(item) || !this.plugin.cdiscConfig().isGoatHornEnabled()) {
            return;
        }
        if (!this.plugin.getAudioPlayerManager().hasVoiceBackend()) {
            return;
        }
        e.setUseItemInHand(Event.Result.DENY);
        Player player = e.getPlayer();
        HornPlayer.silenceVanillaCall(player);
        if (this.blasts.containsKey(player.getUniqueId()) || player.hasCooldown(Material.GOAT_HORN)) {
            return;
        }
        this.blow(player, item);
    }

    private static void silenceVanillaCall(Player player) {
        for (int i = 0; i < 8; ++i) {
            player.stopSound("minecraft:item.goat_horn.sound." + i, SoundCategory.RECORDS);
        }
    }

    private void blow(Player player, ItemStack item) {
        SoundAnchor anchor;
        long clipMs = GoatHorns.clipOf(this.plugin, item);
        HornClips.Clip clip = this.clips.get(ItemUtils.readDiscData(item), clipMs);
        if (clip.failed()) {
            return;
        }
        PlaybackManager apm = this.plugin.getAudioPlayerManager();
        VoiceSession voice = apm.createFollowingSession((anchor = apm.getAnchorManager().createAt(player.getLocation())).entity(), (float)this.plugin.cdiscConfig().getGoatHornDistance());
        if (voice == null) {
            anchor.remove();
            return;
        }
        anchor.setTeleportSmoothing(2);
        Blast blast = new Blast(player, anchor, voice, clip);
        this.blasts.put(player.getUniqueId(), blast);
        player.setCooldown(Material.GOAT_HORN, (int)Math.max(20L, clipMs / 50L));
        blast.sender = this.pump.scheduleAtFixedRate(() -> this.send(blast), 0L, 20L, TimeUnit.MILLISECONDS);
    }

    private void send(Blast blast) {
        try {
            HornClips.Clip clip = blast.clip;
            if (blast.sent >= clip.wanted || clip.done() && blast.sent >= clip.available()) {
                blast.finished = true;
                return;
            }
            if (blast.sent >= clip.available()) {
                return;
            }
            blast.started = true;
            blast.voice.sendFrame(clip.frame(blast.sent++));
        }
        catch (RuntimeException e) {
            blast.finished = true;
        }
    }

    private void tick() {
        if (this.blasts.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Blast blast : new ArrayList<Blast>(this.blasts.values())) {
            Tasks.onEntity((Plugin)this.plugin, (Entity)blast.player, () -> this.follow(blast, now));
        }
    }

    private void follow(Blast blast, long now) {
        Player player = blast.player;
        if (blast.finished || !player.isOnline() || player.isDead() || !blast.anchor.isAlive() || !blast.anchor.inWorld(player.getWorld())) {
            this.end(blast);
            return;
        }
        blast.anchor.followAt(player.getLocation());
        if (!blast.started && now - blast.blownAt > 15000L) {
            this.end(blast);
        }
    }

    private void end(Blast blast) {
        if (!this.blasts.remove(blast.player.getUniqueId(), blast)) {
            return;
        }
        if (blast.sender != null) {
            blast.sender.cancel(false);
        }
        blast.voice.close();
        blast.anchor.remove();
    }

    private static final class Blast {
        final Player player;
        final SoundAnchor anchor;
        final VoiceSession voice;
        final HornClips.Clip clip;
        final long blownAt = System.currentTimeMillis();
        ScheduledFuture<?> sender;
        int sent;
        volatile boolean started;
        volatile boolean finished;

        Blast(Player player, SoundAnchor anchor, VoiceSession voice, HornClips.Clip clip) {
            this.player = player;
            this.anchor = anchor;
            this.voice = voice;
            this.clip = clip;
        }
    }
}

