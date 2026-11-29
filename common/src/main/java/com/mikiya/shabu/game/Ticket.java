package com.mikiya.shabu.game;

import java.util.UUID;
import net.minecraft.world.item.Item;
import org.jetbrains.annotations.Nullable;

/**
 * One outstanding thing with a patience timer (what the ticket rail HUD shows).
 *
 * @param id            stable identity of the thing (group id, order id, ...); unique together with {@code kind}
 * @param table         table number, 0 for a group that is still queued at the host stand
 * @param kind          what has to be done
 * @param item          the food item for {@link Kind#FOOD} tickets, otherwise null
 * @param count         units still wanted (FOOD) or party size (SEAT_GROUP), else 1
 * @param createdTick   session tick the ticket started
 * @param patienceTicks total patience; {@link #remaining(long)} reaches 0 when it has expired
 */
public record Ticket(UUID id, int table, Kind kind, @Nullable Item item, int count, long createdTick,
                     int patienceTicks) {
    public enum Kind {
        SEAT_GROUP, TAKE_ORDER, RING_IN, FOOD, CLEAN_TABLE
    }

    /** Ticks of patience left (never negative). */
    public int remaining(long now) {
        return (int) Math.max(0, patienceTicks - (now - createdTick));
    }

    /** 1.0 = fresh, 0.0 = expired. */
    public float fraction(long now) {
        return patienceTicks <= 0 ? 0.0F : Math.min(1.0F, remaining(now) / (float) patienceTicks);
    }

    public boolean expired(long now) {
        return remaining(now) <= 0;
    }
}
