package com.mikiya.shabu.structure;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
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
    @Nullable
    private AABB diningArea;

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

    /** Dining hall volume where messes may spawn and lost villagers wander. */
    @Nullable
    public AABB diningArea() {
        return diningArea;
    }

    public void setDiningArea(@Nullable AABB diningArea) {
        this.diningArea = diningArea;
    }

    @Nullable
    public TableInfo tableByNumber(int number) {
        for (TableInfo t : tables) {
            if (t.number() == number) {
                return t;
            }
        }
        return null;
    }

    private static void putAabb(CompoundTag tag, String key, @Nullable AABB box) {
        if (box != null) {
            CompoundTag c = new CompoundTag();
            c.putDouble("x0", box.minX);
            c.putDouble("y0", box.minY);
            c.putDouble("z0", box.minZ);
            c.putDouble("x1", box.maxX);
            c.putDouble("y1", box.maxY);
            c.putDouble("z1", box.maxZ);
            tag.put(key, c);
        }
    }

    @Nullable
    private static AABB getAabb(CompoundTag tag, String key) {
        if (!tag.contains(key)) {
            return null;
        }
        CompoundTag c = tag.getCompound(key);
        return new AABB(c.getDouble("x0"), c.getDouble("y0"), c.getDouble("z0"),
                c.getDouble("x1"), c.getDouble("y1"), c.getDouble("z1"));
    }

    private static void putPosList(CompoundTag tag, String key, List<BlockPos> list) {
        tag.putLongArray(key, list.stream().mapToLong(BlockPos::asLong).toArray());
    }

    private static void getPosList(CompoundTag tag, String key, List<BlockPos> out) {
        for (long l : tag.getLongArray(key)) {
            out.add(BlockPos.of(l));
        }
    }

    public CompoundTag save(CompoundTag tag) {
        tag.putLong("origin", origin.asLong());
        tag.putInt("facing", facing.get3DDataValue());
        putAabb(tag, "bounds", bounds);
        putAabb(tag, "kitchen", kitchen);
        putAabb(tag, "breakRoom", breakRoom);
        putAabb(tag, "diningArea", diningArea);
        if (entrance != null) {
            tag.putLong("entrance", entrance.asLong());
        }
        if (timeClock != null) {
            tag.putLong("timeClock", timeClock.asLong());
        }
        putPosList(tag, "restrooms", restrooms);
        putPosList(tag, "veggieBars", veggieBars);
        putPosList(tag, "drinkBars", drinkBars);
        ListTag list = new ListTag();
        for (TableInfo t : tables) {
            list.add(t.save(new CompoundTag()));
        }
        tag.put("tables", list);
        return tag;
    }

    public static RestaurantLayout load(CompoundTag tag) {
        RestaurantLayout layout = new RestaurantLayout(BlockPos.of(tag.getLong("origin")),
                Direction.from3DDataValue(tag.getInt("facing")));
        layout.bounds = getAabb(tag, "bounds");
        layout.kitchen = getAabb(tag, "kitchen");
        layout.breakRoom = getAabb(tag, "breakRoom");
        layout.diningArea = getAabb(tag, "diningArea");
        if (tag.contains("entrance")) {
            layout.entrance = BlockPos.of(tag.getLong("entrance"));
        }
        if (tag.contains("timeClock")) {
            layout.timeClock = BlockPos.of(tag.getLong("timeClock"));
        }
        getPosList(tag, "restrooms", layout.restrooms);
        getPosList(tag, "veggieBars", layout.veggieBars);
        getPosList(tag, "drinkBars", layout.drinkBars);
        ListTag list = tag.getList("tables", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            layout.tables.add(TableInfo.load(list.getCompound(i)));
        }
        return layout;
    }
}
