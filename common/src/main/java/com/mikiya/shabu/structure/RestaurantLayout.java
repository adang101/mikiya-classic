package com.mikiya.shabu.structure;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/** Everything the game needs to know about a generated restaurant. */
public class RestaurantLayout {
    private final BlockPos origin;
    private final Direction facing;
    @Nullable
    private AABB bounds;
    private final List<TableInfo> tables = new ArrayList<>();
    @Nullable
    private BlockPos entrance;
    @Nullable
    private AABB kitchen;
    @Nullable
    private AABB breakRoom;
    private final List<BlockPos> restrooms = new ArrayList<>();
    private final List<BlockPos> veggieBars = new ArrayList<>();
    private final List<BlockPos> drinkBars = new ArrayList<>();
    @Nullable
    private BlockPos timeClock;

    public RestaurantLayout(BlockPos origin, Direction facing) {
        this.origin = origin;
        this.facing = facing;
    }

    public BlockPos origin() {
        return origin;
    }

    public Direction facing() {
        return facing;
    }

    @Nullable
    public AABB bounds() {
        return bounds;
    }

    public void setBounds(@Nullable AABB bounds) {
        this.bounds = bounds;
    }

    public List<TableInfo> tables() {
        return tables;
    }

    @Nullable
    public BlockPos entrance() {
        return entrance;
    }

    public void setEntrance(@Nullable BlockPos entrance) {
        this.entrance = entrance;
    }

    @Nullable
    public AABB kitchen() {
        return kitchen;
    }

    public void setKitchen(@Nullable AABB kitchen) {
        this.kitchen = kitchen;
    }

    @Nullable
    public AABB breakRoom() {
        return breakRoom;
    }

    public void setBreakRoom(@Nullable AABB breakRoom) {
        this.breakRoom = breakRoom;
    }

    public List<BlockPos> restrooms() {
        return restrooms;
    }

    public List<BlockPos> veggieBars() {
        return veggieBars;
    }

    public List<BlockPos> drinkBars() {
        return drinkBars;
    }

    @Nullable
    public BlockPos timeClock() {
        return timeClock;
    }

    public void setTimeClock(@Nullable BlockPos timeClock) {
        this.timeClock = timeClock;
    }
}
