package com.mikiya.shabu.structure;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;

/** Builds the restaurant. Skeleton: currently only produces an empty layout record. */
public final class RestaurantGenerator {
    public static final int MIN_TABLES = 25;
    public static final int MAX_TABLES = 45;

    private RestaurantGenerator() {
    }

    public static int clampTables(int tables) {
        return Mth.clamp(tables, MIN_TABLES, MAX_TABLES);
    }

    public static RestaurantLayout generate(ServerLevel level, BlockPos origin, Direction facing, int tables) {
        int count = clampTables(tables);
        RestaurantLayout layout = new RestaurantLayout(origin, facing);
        for (int i = 1; i <= count; i++) {
            layout.tables().add(new TableInfo(i));
        }
        return layout;
    }
}
