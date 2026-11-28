package com.mikiya.shabu.item;

import com.mikiya.shabu.block.MessBlock;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** Plain tool: instantly cleans mess blocks. */
public class MopItem extends Item {
    public MopItem(Properties properties) {
        super(properties);
    }

    @Override
    public float getDestroySpeed(ItemStack stack, BlockState state) {
        if (state.getBlock() instanceof MessBlock) {
            return 1000.0F;
        }
        return super.getDestroySpeed(stack, state);
    }
}
