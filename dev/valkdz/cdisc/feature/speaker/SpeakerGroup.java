/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Location
 */
package dev.valkdz.cdisc.feature.speaker;

import dev.valkdz.cdisc.feature.speaker.SpeakerGroupManager;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Location;

public final class SpeakerGroup {
    private final UUID id;
    private volatile String name;
    private volatile UUID owner;
    private volatile Location main;
    private final Set<Location> speakers = new LinkedHashSet<Location>();

    public SpeakerGroup(UUID id, String name, UUID owner, Location main) {
        this.id = id;
        this.name = name;
        this.owner = owner;
        this.main = main;
    }

    public UUID id() {
        return this.id;
    }

    public String name() {
        return this.name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public UUID owner() {
        return this.owner;
    }

    public void setOwner(UUID owner) {
        this.owner = owner;
    }

    public Location main() {
        return this.main;
    }

    public synchronized Set<Location> speakers() {
        return new LinkedHashSet<Location>(this.speakers);
    }

    public synchronized int size() {
        return this.speakers.size() + 1;
    }

    public synchronized boolean addSpeaker(Location location) {
        if (SpeakerGroupManager.sameBlock(location, this.main)) {
            return false;
        }
        return this.speakers.add(location.getBlock().getLocation());
    }

    public synchronized boolean removeSpeaker(Location location) {
        return this.speakers.removeIf(l -> SpeakerGroupManager.sameBlock(l, location));
    }

    public synchronized boolean contains(Location location) {
        if (SpeakerGroupManager.sameBlock(location, this.main)) {
            return true;
        }
        return this.speakers.stream().anyMatch(l -> SpeakerGroupManager.sameBlock(l, location));
    }

    public synchronized boolean isMain(Location location) {
        return SpeakerGroupManager.sameBlock(location, this.main);
    }

    public synchronized boolean promote(Location location) {
        if (SpeakerGroupManager.sameBlock(location, this.main)) {
            return true;
        }
        if (!this.speakers.removeIf(l -> SpeakerGroupManager.sameBlock(l, location))) {
            return false;
        }
        this.speakers.add(this.main);
        this.main = location.getBlock().getLocation();
        return true;
    }
}

