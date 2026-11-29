package com.mikiya.shabu.game;

import net.minecraft.world.item.Item;

/** A single food request from a group. */
public class Order {
    private final java.util.UUID id = java.util.UUID.randomUUID();
    private final Item item;
    private int remaining;
    private boolean lateApplied;
    private final long requestedAtTick;

    public Order(Item item, int count, long requestedAtTick) {
        this.item = item;
        this.remaining = count;
        this.requestedAtTick = requestedAtTick;
    }

    public java.util.UUID id() {
        return id;
    }

    public Item item() {
        return item;
    }

    public int remaining() {
        return remaining;
    }

    public long requestedAtTick() {
        return requestedAtTick;
    }

    public boolean lateApplied() {
        return lateApplied;
    }

    public void markLate() {
        lateApplied = true;
    }

    public boolean isFulfilled() {
        return remaining <= 0;
    }

    public void deliverOne() {
        if (remaining > 0) {
            remaining--;
        }
    }
}
