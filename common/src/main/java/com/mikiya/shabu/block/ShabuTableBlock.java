package com.mikiya.shabu.block;

import com.mikiya.shabu.block.entity.TableBlockEntity;
import net.minecraft.core.BlockPos;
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
}
