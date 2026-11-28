package com.mikiya.shabu.game;

import com.mikiya.shabu.structure.RestaurantLayout;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;

/**
 * The line of groups waiting at the host stand. Each group occupies one queue slot of the layout (a 2x2 patch of
 * floor); its members stand on the cells of that slot. The queue only holds state, the session spawns, walks and
 * despawns the villagers.
 */
public final class HostQueue {
    /** A queued group with the slot it stands in. */
    public static final class Entry {
        private final CustomerGroup group;
        private final int slot;

        Entry(CustomerGroup group, int slot) {
            this.group = group;
            this.slot = slot;
        }

        public CustomerGroup group() {
            return group;
        }

        public int slot() {
            return slot;
        }

        /** Ticks the group has been waiting. */
        public long waited(long now) {
            return now - group.queuedAtTick();
        }

        public int remainingPatience(long now) {
            return (int) Math.max(0, group.queuePatienceTicks() - waited(now));
        }
    }

    private final RestaurantLayout layout;
    private final List<Entry> entries = new ArrayList<>();
    private final int capacity;

    public HostQueue(RestaurantLayout layout) {
        this.layout = layout;
        int slots = layout.queueSlots().size();
        this.capacity = slots == 0 ? GameTuning.QUEUE_MAX_GROUPS : Math.min(slots, GameTuning.QUEUE_MAX_GROUPS);
    }

    public int capacity() {
        return capacity;
    }

    public int size() {
        return entries.size();
    }

    public boolean isFull() {
        return entries.size() >= capacity;
    }

    /** Entries in arrival order. */
    public List<Entry> entries() {
        return Collections.unmodifiableList(entries);
    }

    @Nullable
    public Entry find(UUID groupId) {
        for (Entry e : entries) {
            if (e.group.id().equals(groupId)) {
                return e;
            }
        }
        return null;
    }

    @Nullable
    public Entry findByGroup(CustomerGroup g) {
        return find(g.id());
    }

    /** Adds the group to the first free slot. @return the entry, or null if the queue is full */
    @Nullable
    public Entry add(CustomerGroup group, long now) {
        if (isFull()) {
            return null;
        }
        boolean[] used = new boolean[capacity];
        for (Entry e : entries) {
            used[e.slot] = true;
        }
        int slot = 0;
        while (slot < capacity && used[slot]) {
            slot++;
        }
        group.setQueuedAtTick(now);
        Entry entry = new Entry(group, slot);
        entries.add(entry);
        return entry;
    }

    public boolean remove(CustomerGroup group) {
        return entries.removeIf(e -> e.group == group);
    }

    public void clear() {
        entries.clear();
    }

    /** Standing cell of member {@code index} of the group in {@code entry}. */
    public BlockPos memberSpot(Entry entry, int index) {
        List<BlockPos> slots = layout.queueSlots();
        BlockPos base;
        if (slots.isEmpty()) {
            BlockPos ent = layout.entrance();
            base = (ent == null ? layout.origin() : ent).relative(layout.facing().getClockWise(), 2 + 2 * entry.slot);
        } else {
            base = slots.get(Math.min(entry.slot, slots.size() - 1));
        }
        Direction right = layout.facing().getClockWise();
        Direction fwd = layout.facing();
        return base.relative(right, index % 2).relative(fwd, (index / 2) % 2);
    }

    /** Where a villager of this queue arrives (the layout entrance, or the origin if missing). */
    public BlockPos entranceSpot() {
        BlockPos ent = layout.entrance();
        return ent == null ? layout.origin() : ent;
    }
}
