package com.mikiya.shabu.game;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Persistent all-time best record per leaderboard category. */
public class LeaderboardSavedData extends SavedData {
    public static final String NAME = "mikiya_leaderboard";

    private final Map<String, Double> records = new HashMap<>();
    private final Map<String, String> holders = new HashMap<>();
    private final Map<String, String> dates = new HashMap<>();

    public static LeaderboardSavedData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage()
                .computeIfAbsent(LeaderboardSavedData::load, LeaderboardSavedData::new, NAME);
    }

    public static LeaderboardSavedData load(CompoundTag tag) {
        LeaderboardSavedData data = new LeaderboardSavedData();
        CompoundTag rec = tag.getCompound("records");
        CompoundTag who = tag.getCompound("holders");
        CompoundTag when = tag.getCompound("dates");
        for (String key : rec.getAllKeys()) {
            data.records.put(key, rec.getDouble(key));
            data.holders.put(key, who.getString(key));
            data.dates.put(key, when.getString(key));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        CompoundTag rec = new CompoundTag();
        CompoundTag who = new CompoundTag();
        CompoundTag when = new CompoundTag();
        records.forEach(rec::putDouble);
        holders.forEach(who::putString);
        dates.forEach(when::putString);
        tag.put("dates", when);
        tag.put("records", rec);
        tag.put("holders", who);
        return tag;
    }

    public Double getRecord(String category) {
        return records.get(category);
    }

    public String getHolder(String category) {
        return holders.get(category);
    }

    public String getDate(String category) {
        return dates.getOrDefault(category, "");
    }

    /** Stores the value if it beats the current record. */
    public boolean offer(String category, String holder, double value, boolean higherIsBetter) {
        Double current = records.get(category);
        boolean better = current == null || (higherIsBetter ? value > current : value < current);
        if (better) {
            records.put(category, value);
            holders.put(category, holder);
            dates.put(category, java.time.LocalDate.now().toString());
            setDirty();
        }
        return better;
    }
}
