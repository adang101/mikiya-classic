package com.mikiya.shabu.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Small pile of dirty plates left on a table. */
public class DirtyDishesBlock extends Block implements MessBlock {
    private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 3, 13);

    public DirtyDishesBlock(Properties properties) {
        super(properties);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }
}
