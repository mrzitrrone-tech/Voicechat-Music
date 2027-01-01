/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Material
 *  org.bukkit.block.Block
 *  org.bukkit.inventory.ItemStack
 *  org.bukkit.plugin.Plugin
 */
package dev.valkdz.cdisc.api;

import dev.valkdz.cdisc.Main;
import dev.valkdz.cdisc.api.ApiDiscs;
import dev.valkdz.cdisc.api.CDiscApi;
import dev.valkdz.cdisc.api.QueueControl;
import dev.valkdz.cdisc.api.QueueEntry;
import dev.valkdz.cdisc.api.QueueException;
import dev.valkdz.cdisc.disc.ItemUtils;
import dev.valkdz.cdisc.jukebox.PlaybackManager;
import dev.valkdz.cdisc.jukebox.queue.DiscQueue;
import dev.valkdz.cdisc.jukebox.queue.PlayedPolicy;
import dev.valkdz.cdisc.util.Tasks;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

final class ApiQueue
implements QueueControl {
    private final Main plugin;
    private final Block block;

    ApiQueue(Main plugin, Block block) {
        this.plugin = plugin;
        this.block = block;
    }

    private static PlaybackManager apm() {
        PlaybackManager apm = CDiscApi.manager();
        if (apm == null) {
            throw new QueueException(QueueException.Reason.CDISC_DISABLED, "CDisc is not enabled");
        }
        return apm;
    }

    private DiscQueue readable() {
        PlaybackManager apm = ApiQueue.apm();
        return Tasks.owns(this.block.getLocation()) ? apm.getQueue(this.block) : apm.liveQueue(this.block);
    }

    private <T> CompletableFuture<T> onBlock(Supplier<T> work) {
        CompletableFuture result = new CompletableFuture();
        try {
            Tasks.inRegion((Plugin)this.plugin, this.block, () -> {
                try {
                    result.complete(work.get());
                }
                catch (Throwable t) {
                    result.completeExceptionally(t);
                }
            });
        }
        catch (RuntimeException e) {
            result.completeExceptionally(e);
        }
        return result;
    }

    private void requireJukebox() {
        if (this.block.getType() != Material.JUKEBOX) {
            throw new QueueException(QueueException.Reason.NOT_JUKEBOX, "The jukebox is gone");
        }
    }

    private static void checkSlot(int slot) {
        if (slot < 0 || slot >= 42) {
            throw new QueueException(QueueException.Reason.BAD_SLOT, "Slot " + slot + " is outside 0-41");
        }
    }

    private void refresh() {
        if (this.plugin.getQueueGuiManager() != null) {
            this.plugin.getQueueGuiManager().refreshOpen(this.block);
        }
    }

    private void drop(ItemStack disc) {
        if (disc == null || ItemUtils.isLocked(disc)) {
            return;
        }
        this.block.getWorld().dropItemNaturally(this.block.getLocation().add(0.5, 1.1, 0.5), disc);
    }

    private static QueueEntry entryOf(DiscQueue queue, int slot) {
        ItemStack disc = queue.getSlot(slot);
        if (disc == null) {
            return null;
        }
        ItemUtils.DiscData data = ItemUtils.readDiscData(disc);
        ItemUtils.Hint hint = data == null ? null : data.hint();
        return new QueueEntry(slot, data == null ? null : data.query(), data == null ? null : data.title(), data == null ? null : data.author(), hint == null ? 0L : hint.lengthMs(), hint != null && hint.live(), slot == queue.getCurrentIndex(), ItemUtils.isLocked(disc));
    }

    @Override
    public Block block() {
        return this.block;
    }

    @Override
    public int capacity() {
        return 42;
    }

    @Override
    public int size() {
        DiscQueue queue = this.readable();
        return queue == null ? 0 : queue.filledCount();
    }

    @Override
    public List<QueueEntry> entries() {
        DiscQueue queue = this.readable();
        if (queue == null) {
            return List.of();
        }
        ArrayList<QueueEntry> out = new ArrayList<QueueEntry>();
        for (int slot = 0; slot < 42; ++slot) {
            QueueEntry entry = ApiQueue.entryOf(queue, slot);
            if (entry == null) continue;
            out.add(entry);
        }
        return out;
    }

    @Override
    public Optional<QueueEntry> entry(int slot) {
        ApiQueue.checkSlot(slot);
        DiscQueue queue = this.readable();
        return queue == null ? Optional.empty() : Optional.ofNullable(ApiQueue.entryOf(queue, slot));
    }

    @Override
    public int currentSlot() {
        DiscQueue queue = this.readable();
        return queue == null ? -1 : queue.getCurrentIndex();
    }

    @Override
    public boolean addsRealDiscs() {
        return this.plugin.cdiscConfig().isApiDiscsReal();
    }

    @Override
    public CompletableFuture<List<QueueEntry>> add(String source) {
        return this.add(source, null, null);
    }

    @Override
    public CompletableFuture<List<QueueEntry>> add(String source, String title, String author) {
        ApiQueue.apm();
        boolean locked = !this.plugin.cdiscConfig().isApiDiscsReal();
        Material material = ApiDiscs.material(this.plugin);
        return ApiDiscs.resolve(source, title, author, 42).thenCompose(tracks -> this.onBlock(() -> {
            this.requireJukebox();
            DiscQueue queue = ApiQueue.apm().getOrCreateQueue(this.block);
            ArrayList<QueueEntry> added = new ArrayList<QueueEntry>();
            for (ApiDiscs.Track track : tracks) {
                int slot = queue.firstEmpty();
                if (slot < 0) break;
                queue.setSlot(slot, ApiDiscs.item(track, material, locked));
                added.add(ApiQueue.entryOf(queue, slot));
            }
            if (added.isEmpty()) {
                throw new QueueException(QueueException.Reason.FULL, "The queue is full (42)");
            }
            this.refresh();
            return added;
        }));
    }

    @Override
    public CompletableFuture<Boolean> remove(int slot) {
        ApiQueue.checkSlot(slot);
        ApiQueue.apm();
        return this.onBlock(() -> {
            PlaybackManager apm = ApiQueue.apm();
            DiscQueue queue = apm.getQueue(this.block);
            if (queue == null || queue.getSlot(slot) == null) {
                return false;
            }
            if (slot == queue.getCurrentIndex()) {
                this.leaveCurrent(apm, queue, queue.filledCount() > 1);
            }
            ItemStack disc = queue.getSlot(slot);
            queue.setSlot(slot, null);
            this.drop(disc);
            this.refresh();
            return true;
        });
    }

    private void leaveCurrent(PlaybackManager apm, DiscQueue queue, boolean playNext) {
        ItemStack disc;
        int current = queue.getCurrentIndex();
        if (apm.hasActiveSession(this.block)) {
            if (playNext) {
                apm.skipToNext(this.block);
                if (queue.getCurrentIndex() != current) {
                    return;
                }
            }
            apm.stopPlaying(this.block, apm.getGeneration(this.block));
        }
        if ((disc = queue.getSlot(current)) != null) {
            apm.releaseCurrentDisc(this.block, disc);
        } else {
            queue.setCurrentIndex(-1);
        }
    }

    @Override
    public CompletableFuture<Boolean> move(int from, int to) {
        ApiQueue.checkSlot(from);
        ApiQueue.checkSlot(to);
        ApiQueue.apm();
        return this.onBlock(() -> {
            DiscQueue queue = ApiQueue.apm().getQueue(this.block);
            if (queue == null || queue.getSlot(from) == null) {
                return false;
            }
            if (from == to) {
                return true;
            }
            ItemStack moving = queue.getSlot(from);
            ItemStack other = queue.getSlot(to);
            int current = queue.getCurrentIndex();
            queue.setSlot(to, moving);
            queue.setSlot(from, other);
            if (current == from) {
                queue.setCurrentIndex(to);
            } else if (current == to) {
                queue.setCurrentIndex(from);
            }
            this.refresh();
            return true;
        });
    }

    @Override
    public CompletableFuture<Integer> clear() {
        ApiQueue.apm();
        return this.onBlock(() -> {
            PlaybackManager apm = ApiQueue.apm();
            DiscQueue queue = apm.getQueue(this.block);
            if (queue == null) {
                return 0;
            }
            if (queue.getCurrentIndex() >= 0) {
                this.leaveCurrent(apm, queue, false);
            }
            int removed = 0;
            for (int slot = 0; slot < 42; ++slot) {
                ItemStack disc = queue.getSlot(slot);
                if (disc == null) continue;
                queue.setSlot(slot, null);
                this.drop(disc);
                ++removed;
            }
            queue.setCurrentIndex(-1);
            this.refresh();
            return removed;
        });
    }

    @Override
    public void play(int slot) {
        ApiQueue.checkSlot(slot);
        PlaybackManager apm = ApiQueue.apm();
        this.onBlock(() -> {
            this.requireJukebox();
            DiscQueue queue = apm.getQueue(this.block);
            if (queue == null || queue.getSlot(slot) == null) {
                throw new QueueException(QueueException.Reason.BAD_SLOT, "Slot " + slot + " is empty");
            }
            apm.playQueueEntry(this.block, slot);
            return null;
        });
    }

    @Override
    public QueueControl.AfterPlay afterPlay() {
        DiscQueue queue = this.readable();
        PlayedPolicy policy = queue == null ? PlayedPolicy.NOTHING : queue.getPolicy();
        return switch (policy) {
            default -> throw new IncompatibleClassChangeError();
            case PlayedPolicy.NOTHING -> QueueControl.AfterPlay.KEEP;
            case PlayedPolicy.EJECT -> QueueControl.AfterPlay.EJECT;
            case PlayedPolicy.MOVE_TO_END -> QueueControl.AfterPlay.MOVE_TO_END;
        };
    }

    @Override
    public void afterPlay(QueueControl.AfterPlay policy) {
        PlayedPolicy mapped = switch (policy) {
            default -> throw new IncompatibleClassChangeError();
            case QueueControl.AfterPlay.KEEP -> PlayedPolicy.NOTHING;
            case QueueControl.AfterPlay.EJECT -> PlayedPolicy.EJECT;
            case QueueControl.AfterPlay.MOVE_TO_END -> PlayedPolicy.MOVE_TO_END;
        };
        ApiQueue.apm();
        this.onBlock(() -> {
            ApiQueue.apm().getOrCreateQueue(this.block).setPolicy(mapped);
            this.refresh();
            return null;
        });
    }

    @Override
    public boolean crossfade() {
        DiscQueue queue = this.readable();
        return queue == null || queue.isCrossfade();
    }

    @Override
    public void crossfade(boolean on) {
        ApiQueue.apm();
        this.onBlock(() -> {
            DiscQueue queue = ApiQueue.apm().getOrCreateQueue(this.block);
            if (queue.isCrossfade() != on) {
                queue.setCrossfade(on);
            }
            return null;
        });
    }
}

