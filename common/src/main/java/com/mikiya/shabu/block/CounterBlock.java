package com.mikiya.shabu.block;

import com.mikiya.shabu.block.entity.CounterBlockEntity;
import com.mikiya.shabu.game.ServiceActions;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Pass counter (the kitchen places finished dishes here; players only take them) or service counter (players put a
 * service item down / pick it up: a hand-off point). Holds one item, rendered on top of the block.
 */
public class CounterBlock extends Block implements EntityBlock {
    private final boolean pass;

    public CounterBlock(boolean pass, Properties properties) {
        super(properties);
        this.pass = pass;
    }

    public boolean isPass() {
        return pass;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CounterBlockEntity(pos, state);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                 BlockHitResult hit) {
        return ServiceActions.onCounterUse(level, pos, player, hand, pass);
    }

    /** Furniture is never walked over: keeps customers from climbing onto it. */
    @Override
    public boolean isPathfindable(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos,
                                  net.minecraft.world.level.pathfinder.PathComputationType type) {
        return false;
    }
}
