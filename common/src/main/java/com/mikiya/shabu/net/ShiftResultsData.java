package com.mikiya.shabu.net;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;

/** Payload of the ShiftResults packet: everything the end-of-shift screen shows. */
public final class ShiftResultsData {
    public record Row(String name, int tips, int dishesRun, int tablesSeated, int platesBussed, int messesCleaned,
                      float avgUsherSec, float avgRunSec) {
        void write(FriendlyByteBuf b) {
            b.writeUtf(name, 48);
            b.writeVarInt(tips);
            b.writeVarInt(dishesRun);
            b.writeVarInt(tablesSeated);
            b.writeVarInt(platesBussed);
            b.writeVarInt(messesCleaned);
            b.writeFloat(avgUsherSec);
            b.writeFloat(avgRunSec);
        }

        static Row read(FriendlyByteBuf b) {
            return new Row(b.readUtf(48), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                    b.readVarInt(), b.readFloat(), b.readFloat());
        }
    }

    public final int shiftOrdinal;
    public final int stars;
    public final int totalTips;
    /** Tip totals for 1, 2, 3 (and a hidden 4th) star. */
    public final int[] thresholds;
    public final int tablesServed;
    public final int missedTables;
    public final int walkouts;
    public final int bestCombo;
    public final boolean newRecord;
    /** Best stars before this game, -1 if none. */
    public final int previousBestStars;
    public final boolean endedEarly;
    public final List<Row> rows;
    public final List<String> awards;

    public ShiftResultsData(int shiftOrdinal, int stars, int totalTips, int[] thresholds, int tablesServed,
                            int missedTables, int walkouts, int bestCombo, boolean newRecord, int previousBestStars,
                            boolean endedEarly, List<Row> rows, List<String> awards) {
        this.shiftOrdinal = shiftOrdinal;
        this.stars = stars;
        this.totalTips = totalTips;
        this.thresholds = thresholds.clone();
        this.tablesServed = tablesServed;
        this.missedTables = missedTables;
        this.walkouts = walkouts;
        this.bestCombo = bestCombo;
        this.newRecord = newRecord;
        this.previousBestStars = previousBestStars;
        this.endedEarly = endedEarly;
        this.rows = rows;
        this.awards = awards;
    }

    public void write(FriendlyByteBuf b) {
        b.writeVarInt(shiftOrdinal);
        b.writeVarInt(stars);
        b.writeInt(totalTips);
        b.writeVarIntArray(thresholds);
        b.writeVarInt(tablesServed);
        b.writeVarInt(missedTables);
        b.writeVarInt(walkouts);
        b.writeVarInt(bestCombo);
        b.writeBoolean(newRecord);
        b.writeVarInt(previousBestStars + 1);
        b.writeBoolean(endedEarly);
        b.writeVarInt(Math.min(16, rows.size()));
        for (int i = 0; i < Math.min(16, rows.size()); i++) {
            rows.get(i).write(b);
        }
        b.writeVarInt(Math.min(16, awards.size()));
        for (int i = 0; i < Math.min(16, awards.size()); i++) {
            b.writeUtf(awards.get(i), 96);
        }
    }

    public static ShiftResultsData read(FriendlyByteBuf b) {
        int shift = b.readVarInt();
        int stars = b.readVarInt();
        int tips = b.readInt();
        int[] th = b.readVarIntArray();
        int served = b.readVarInt();
        int missed = b.readVarInt();
        int walk = b.readVarInt();
        int combo = b.readVarInt();
        boolean rec = b.readBoolean();
        int prev = b.readVarInt() - 1;
        boolean early = b.readBoolean();
        int rn = Math.min(16, b.readVarInt());
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < rn; i++) {
            rows.add(Row.read(b));
        }
        int an = Math.min(16, b.readVarInt());
        List<String> awards = new ArrayList<>();
        for (int i = 0; i < an; i++) {
            awards.add(b.readUtf(96));
        }
        return new ShiftResultsData(shift, stars, tips, th, served, missed, walk, combo, rec, prev, early, rows, awards);
    }
}
