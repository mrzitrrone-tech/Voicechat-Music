/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.inventory.ItemStack
 */
package dev.valkdz.cdisc.jukebox.queue;

import dev.valkdz.cdisc.jukebox.queue.PlayedPolicy;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.inventory.ItemStack;

public class DiscQueue {
    public static final int CAPACITY = 42;
    private final ItemStack[] slots = new ItemStack[42];
    private int currentIndex = -1;
    private PlayedPolicy policy = PlayedPolicy.NOTHING;
    private boolean crossfade = true;
    private int revision;

    public int getRevision() {
        return this.revision;
    }

    public ItemStack getSlot(int index) {
        if (index < 0 || index >= 42) {
            return null;
        }
        return this.slots[index];
    }

    public void setSlot(int index, ItemStack item) {
        if (index < 0 || index >= 42) {
            return;
        }
        this.slots[index] = item == null || item.getType().isAir() ? null : item;
        ++this.revision;
    }

    public int getCurrentIndex() {
        return this.currentIndex;
    }

    public void setCurrentIndex(int index) {
        this.currentIndex = index;
        ++this.revision;
    }

    public ItemStack getCurrent() {
        return this.getSlot(this.currentIndex);
    }

    public PlayedPolicy getPolicy() {
        return this.policy;
    }

    public void setPolicy(PlayedPolicy policy) {
        this.policy = policy;
        ++this.revision;
    }

    public boolean isCrossfade() {
        return this.crossfade;
    }

    public void setCrossfade(boolean crossfade) {
        this.crossfade = crossfade;
        ++this.revision;
    }

    public PlayedPolicy cyclePolicy() {
        this.policy = this.policy.next();
        ++this.revision;
        return this.policy;
    }

    public boolean isEmpty() {
        for (ItemStack slot : this.slots) {
            if (slot == null) continue;
            return false;
        }
        return true;
    }

    public int firstFilled() {
        for (int i = 0; i < 42; ++i) {
            if (this.slots[i] == null) continue;
            return i;
        }
        return -1;
    }

    public int nextFilledAfter(int from) {
        for (int i = Math.max(from, -1) + 1; i < 42; ++i) {
            if (this.slots[i] == null) continue;
            return i;
        }
        return -1;
    }

    public int prevFilledBefore(int from) {
        int start;
        for (int i = start = Math.min(from, 42) - 1; i >= 0; --i) {
            if (this.slots[i] == null) continue;
            return i;
        }
        return -1;
    }

    public int filledCount() {
        int n = 0;
        for (ItemStack slot : this.slots) {
            if (slot == null) continue;
            ++n;
        }
        return n;
    }

    public int lastFilled() {
        for (int i = 41; i >= 0; --i) {
            if (this.slots[i] == null) continue;
            return i;
        }
        return -1;
    }

    public int firstEmpty() {
        for (int i = 0; i < 42; ++i) {
            if (this.slots[i] != null) continue;
            return i;
        }
        return -1;
    }

    public int moveToEnd(int index) {
        ItemStack disc = this.getSlot(index);
        if (disc == null) {
            return index;
        }
        this.slots[index] = null;
        int target = this.lastFilled() + 1;
        if (target >= 42 || target < 0) {
            this.slots[index] = disc;
            return index;
        }
        this.slots[target] = disc;
        ++this.revision;
        return target;
    }

    public List<ItemStack> drainAll() {
        ArrayList<ItemStack> out = new ArrayList<ItemStack>();
        for (int i = 0; i < 42; ++i) {
            if (this.slots[i] == null) continue;
            out.add(this.slots[i]);
            this.slots[i] = null;
        }
        this.currentIndex = -1;
        ++this.revision;
        return out;
    }

    public List<ItemStack> drainAllExcept(int discardIndex) {
        ArrayList<ItemStack> out = new ArrayList<ItemStack>();
        for (int i = 0; i < 42; ++i) {
            if (this.slots[i] != null && i != discardIndex) {
                out.add(this.slots[i]);
            }
            this.slots[i] = null;
        }
        this.currentIndex = -1;
        ++this.revision;
        return out;
    }
}

