package com.mikiya.shabu.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Dropped tray / chair pile that blocks an aisle. Breaks in about one second by hand. */
public class MessObstacleBlock extends Block implements MessBlock {
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 15, 15);

    public MessObstacleBlock(Properties properties) {
        super(properties);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }
}
