package com.mikiya.shabu.block.entity;

import com.mikiya.shabu.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class HotPotBlockEntity extends BlockEntity {
    private boolean steaming;

    public HotPotBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.HOT_POT.get(), pos, state);
    }

    public boolean isSteaming() {
        return steaming;
    }

    public void setSteaming(boolean steaming) {
        this.steaming = steaming;
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putBoolean("steaming", steaming);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        steaming = tag.getBoolean("steaming");
    }
}
