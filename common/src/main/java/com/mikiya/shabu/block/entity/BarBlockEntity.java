package com.mikiya.shabu.block.entity;

import com.mikiya.shabu.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class BarBlockEntity extends BlockEntity {
    public static final int MAX_STOCK = 100;

    private int stock = MAX_STOCK;

    public BarBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BAR.get(), pos, state);
    }

    public int getStock() {
        return stock;
    }

    public void setStock(int stock) {
        this.stock = Mth.clamp(stock, 0, MAX_STOCK);
        setChanged();
    }

    public void addStock(int amount) {
        setStock(stock + amount);
    }

    /** Consumes up to {@code amount}; returns true if the full amount was available. */
    public boolean consume(int amount) {
        boolean enough = stock >= amount;
        setStock(stock - amount);
        return enough;
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("stock", stock);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        stock = tag.contains("stock") ? tag.getInt("stock") : MAX_STOCK;
    }
}
