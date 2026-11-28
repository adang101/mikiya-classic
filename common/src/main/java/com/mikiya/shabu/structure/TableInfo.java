package com.mikiya.shabu.structure;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

/** Layout data of a single table. */
public class TableInfo {
    private final int number;
    private final List<BlockPos> tablePositions = new ArrayList<>();
    @Nullable
    private BlockPos potPos;
    private final List<BlockPos> seatPositions = new ArrayList<>();
    private final List<Direction> seatFacings = new ArrayList<>();
    @Nullable
    private UUID labelEntity;
    private int activeSeats;

    public TableInfo(int number) {
        this.number = number;
    }

    public int number() {
        return number;
    }

    public List<BlockPos> tablePositions() {
        return tablePositions;
    }

    @Nullable
    public BlockPos potPos() {
        return potPos;
    }

    public void setPotPos(@Nullable BlockPos potPos) {
        this.potPos = potPos;
    }

    /** Only the seats that were physically placed (4-6). */
    public List<BlockPos> seatPositions() {
        return seatPositions;
    }

    public List<Direction> seatFacings() {
        return seatFacings;
    }

    /** Number of seats physically placed (4-6); equals seatPositions().size() once generated. */
    public int activeSeats() {
        return activeSeats > 0 ? activeSeats : seatPositions.size();
    }

    public void setActiveSeats(int activeSeats) {
        this.activeSeats = activeSeats;
    }

    @Nullable
    public UUID labelEntity() {
        return labelEntity;
    }

    public void setLabelEntity(@Nullable UUID labelEntity) {
        this.labelEntity = labelEntity;
    }

    public CompoundTag save(CompoundTag tag) {
        tag.putInt("number", number);
        tag.putInt("activeSeats", activeSeats());
        tag.putLongArray("tables", tablePositions.stream().mapToLong(BlockPos::asLong).toArray());
        if (potPos != null) {
            tag.putLong("pot", potPos.asLong());
        }
        tag.putLongArray("seats", seatPositions.stream().mapToLong(BlockPos::asLong).toArray());
        tag.putIntArray("seatFacings", seatFacings.stream().mapToInt(Direction::get3DDataValue).toArray());
        if (labelEntity != null) {
            tag.putUUID("label", labelEntity);
        }
        return tag;
    }

    public static TableInfo load(CompoundTag tag) {
        TableInfo info = new TableInfo(tag.getInt("number"));
        info.activeSeats = tag.getInt("activeSeats");
        for (long l : tag.getLongArray("tables")) {
            info.tablePositions.add(BlockPos.of(l));
        }
        if (tag.contains("pot")) {
            info.potPos = BlockPos.of(tag.getLong("pot"));
        }
        for (long l : tag.getLongArray("seats")) {
            info.seatPositions.add(BlockPos.of(l));
        }
        for (int i : tag.getIntArray("seatFacings")) {
            info.seatFacings.add(Direction.from3DDataValue(i));
        }
        if (tag.hasUUID("label")) {
            info.labelEntity = tag.getUUID("label");
        }
        return info;
    }
}
