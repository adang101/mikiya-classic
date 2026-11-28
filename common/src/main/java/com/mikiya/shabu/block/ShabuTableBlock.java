package com.mikiya.shabu.block;

import com.mikiya.shabu.block.entity.TableBlockEntity;
import com.mikiya.shabu.game.GameEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Table surface; the block entity stores the table number. Ordering/delivery is wired up by the game logic. */
public class ShabuTableBlock extends Block implements EntityBlock {
    public ShabuTableBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TableBlockEntity(pos, state);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                 BlockHitResult hit) {
        return GameEvents.onTableUse(level, pos, player, hand);
    }

    /** Furniture is never walked over: keeps customers from climbing onto it. */
    @Override
    public boolean isPathfindable(net.minecraft.world.level.block.state.BlockState state,
                                  net.minecraft.world.level.BlockGetter level, net.minecraft.core.BlockPos pos,
                                  net.minecraft.world.level.pathfinder.PathComputationType type) {
        return false;
    }
}
