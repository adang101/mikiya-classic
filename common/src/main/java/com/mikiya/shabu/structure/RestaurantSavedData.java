package com.mikiya.shabu.structure;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

/** Persists the restaurant layout (one restaurant per world, stored with the overworld data). */
public class RestaurantSavedData extends SavedData {
    public static final String NAME = "mikiya_restaurant";

    @Nullable
    private RestaurantLayout layout;

    public static RestaurantSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(RestaurantSavedData::load, RestaurantSavedData::new, NAME);
    }

    public static RestaurantSavedData load(CompoundTag tag) {
        RestaurantSavedData data = new RestaurantSavedData();
        if (tag.contains("layout")) {
            data.layout = RestaurantLayout.load(tag.getCompound("layout"));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        if (layout != null) {
            tag.put("layout", layout.save(new CompoundTag()));
        }
        return tag;
    }

    @Nullable
    public RestaurantLayout layout() {
        return layout;
    }

    public void setLayout(@Nullable RestaurantLayout layout) {
        this.layout = layout;
        setDirty();
    }
}
