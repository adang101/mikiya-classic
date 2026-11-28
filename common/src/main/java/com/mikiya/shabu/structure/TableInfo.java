package com.mikiya.shabu.structure;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

    public List<BlockPos> seatPositions() {
        return seatPositions;
    }

    public List<Direction> seatFacings() {
        return seatFacings;
    }

    @Nullable
    public UUID labelEntity() {
        return labelEntity;
    }

    public void setLabelEntity(@Nullable UUID labelEntity) {
        this.labelEntity = labelEntity;
    }
}
