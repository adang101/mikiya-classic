package com.mikiya.shabu.game;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/** Immutable, network-serialisable snapshot of one ticket shown on the HUD ticket rail. */
public final class TicketView {
    public enum TicketKind { SEAT_GROUP, TAKE_ORDER, RING_IN, FOOD, CLEAN_TABLE, EVENT, CHECK, REFILL }

    public static final int FLAG_VIP = 1;
    public static final int FLAG_BIRTHDAY = 2;
    public static final int FLAG_LATE = 4;

    public final int id;
    public final int tableNumber;
    public final TicketKind kind;
    @Nullable
    public final ResourceLocation itemId;
    public final int count;
    public final int remainingTicks;
    public final int totalTicks;
    public final int flags;

    public TicketView(int id, int tableNumber, TicketKind kind, @Nullable ResourceLocation itemId, int count,
                      int remainingTicks, int totalTicks, int flags) {
        this.id = id;
        this.tableNumber = tableNumber;
        this.kind = kind;
        this.itemId = itemId;
        this.count = count;
        this.remainingTicks = remainingTicks;
        this.totalTicks = Math.max(1, totalTicks);
        this.flags = flags;
    }

    public boolean has(int flag) {
        return (flags & flag) != 0;
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(id);
        buf.writeVarInt(tableNumber);
        buf.writeEnum(kind);
        buf.writeBoolean(itemId != null);
        if (itemId != null) {
            buf.writeResourceLocation(itemId);
        }
        buf.writeVarInt(count);
        buf.writeInt(remainingTicks);
        buf.writeVarInt(totalTicks);
        buf.writeVarInt(flags);
    }

    public static TicketView read(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        int table = buf.readVarInt();
        TicketKind kind = buf.readEnum(TicketKind.class);
        ResourceLocation item = buf.readBoolean() ? buf.readResourceLocation() : null;
        int count = buf.readVarInt();
        int remaining = buf.readInt();
        int total = buf.readVarInt();
        int flags = buf.readVarInt();
        return new TicketView(id, table, kind, item, count, remaining, total, flags);
    }
}
