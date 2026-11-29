package com.mikiya.shabu.net;

import net.minecraft.network.FriendlyByteBuf;

/** Payload of the ShiftStatus packet (also the client HUD's copy of it). */
public final class ShiftStatusData {
    public final int shiftOrdinal;
    public final int ticksLeft;
    public final int totalTicks;
    public final int comboMultiplier;
    public final int comboStreak;
    public final int teamTips;
    /** Star thresholds (1, 2, 3 stars; a 4th hidden entry is ignored by the HUD). */
    public final int[] starThresholds;
    public final int cleanPlates;
    public final int queueLength;
    public final int ownTips;

    public ShiftStatusData(int shiftOrdinal, int ticksLeft, int totalTicks, int comboMultiplier, int comboStreak,
                           int teamTips, int[] starThresholds, int cleanPlates, int queueLength, int ownTips) {
        this.shiftOrdinal = shiftOrdinal;
        this.ticksLeft = ticksLeft;
        this.totalTicks = Math.max(1, totalTicks);
        this.comboMultiplier = comboMultiplier;
        this.comboStreak = comboStreak;
        this.teamTips = teamTips;
        this.starThresholds = starThresholds.clone();
        this.cleanPlates = cleanPlates;
        this.queueLength = queueLength;
        this.ownTips = ownTips;
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(shiftOrdinal);
        buf.writeInt(ticksLeft);
        buf.writeInt(totalTicks);
        buf.writeVarInt(comboMultiplier);
        buf.writeVarInt(comboStreak);
        buf.writeInt(teamTips);
        buf.writeVarIntArray(starThresholds);
        buf.writeVarInt(cleanPlates);
        buf.writeVarInt(queueLength);
        buf.writeInt(ownTips);
    }

    public static ShiftStatusData read(FriendlyByteBuf buf) {
        return new ShiftStatusData(buf.readVarInt(), buf.readInt(), buf.readInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readInt(), buf.readVarIntArray(), buf.readVarInt(), buf.readVarInt(), buf.readInt());
    }
}
