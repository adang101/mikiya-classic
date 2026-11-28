package com.mikiya.shabu.game;

import com.mikiya.shabu.structure.TableInfo;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Mutable per-game state of one table. */
public class TableRuntime {
    private final TableInfo info;
    private final Vec3 center;
    private TableState state = TableState.CLEAN;
    @Nullable
    private CustomerGroup group;
    private long readyAtTick;
    private final List<BlockPos> dishes = new ArrayList<>();
    private boolean checkDishes;
    private long dirtyAtTick = -1;
    private int platesUsed;
    private final java.util.Map<BlockPos, Integer> dishPlates = new java.util.HashMap<>();
    private String lastLabel = "";
    @Nullable
    private StateListener stateListener;

    public TableRuntime(TableInfo info) {
        this.info = info;
        BlockPos pot = info.potPos();
        if (pot != null) {
            center = Vec3.atCenterOf(pot);
        } else if (!info.tablePositions().isEmpty()) {
            center = Vec3.atCenterOf(info.tablePositions().get(0));
        } else {
            center = Vec3.ZERO;
        }
    }

    public TableInfo info() {
        return info;
    }

    public int number() {
        return info.number();
    }

    public Vec3 center() {
        return center;
    }

    public TableState state() {
        return state;
    }

    public void setState(TableState state) {
        TableState old = this.state;
        this.state = state;
        if (stateListener != null && old != state) {
            stateListener.changed(this, old, state);
        }
    }

    /** Debug hook notified of every state change (developer self-test only). */
    @FunctionalInterface
    public interface StateListener {
        void changed(TableRuntime table, TableState from, TableState to);
    }

    public void setStateListener(@Nullable StateListener listener) {
        this.stateListener = listener;
    }

    @Nullable
    public CustomerGroup group() {
        return group;
    }

    public void setGroup(@Nullable CustomerGroup group) {
        this.group = group;
    }

    public long readyAtTick() {
        return readyAtTick;
    }

    public void setReadyAtTick(long tick) {
        this.readyAtTick = tick;
    }

    public List<BlockPos> dishes() {
        return dishes;
    }

    /** Tick the table became DIRTY (-1 when it is not). */
    public long dirtyAtTick() {
        return dirtyAtTick;
    }

    public void setDirtyAtTick(long tick) {
        this.dirtyAtTick = tick;
    }

    /** Plates the kitchen has used for the current/last group of this table. */
    public int platesUsed() {
        return platesUsed;
    }

    public void setPlatesUsed(int plates) {
        this.platesUsed = plates;
    }

    /** Plates each dirty-dishes block of this table represents (returned when bussed). */
    public java.util.Map<BlockPos, Integer> dishPlates() {
        return dishPlates;
    }

    public boolean checkDishes() {
        return checkDishes;
    }

    public void setCheckDishes(boolean value) {
        this.checkDishes = value;
    }

    public String lastLabel() {
        return lastLabel;
    }

    public void setLastLabel(String label) {
        this.lastLabel = label;
    }

    /** True while a group occupies the table (spawned, seating, ordering or dining). */
    public boolean hasActiveGroup() {
        return state == TableState.SEATING || state == TableState.READY_TO_ORDER || state == TableState.DINING;
    }
}
