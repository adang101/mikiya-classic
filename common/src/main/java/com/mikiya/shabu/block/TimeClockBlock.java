package com.mikiya.shabu.block;

import com.mikiya.shabu.menu.GameSetupMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Opens the game menu (start / end early / restart). */
public class TimeClockBlock extends Block {
    public TimeClockBlock(Properties properties) {
        super(properties);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            GameSetupMenu.open(sp, GameSetupMenu.Mode.GAME);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
