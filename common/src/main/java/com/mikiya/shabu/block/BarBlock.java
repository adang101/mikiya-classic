package com.mikiya.shabu.block;

import com.mikiya.shabu.block.entity.BarBlockEntity;
import com.mikiya.shabu.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Veggie / drink bar with a 0-100 stock. Right-click with the matching crate to restock (+50). */
public class BarBlock extends Block implements EntityBlock {
    public enum Kind {
        VEGGIE, DRINK;

        public Item crate() {
            return this == VEGGIE ? ModItems.VEGGIE_CRATE.get() : ModItems.DRINK_CRATE.get();
        }
    }

    public static final int RESTOCK_AMOUNT = 50;

    private final Kind kind;

    public BarBlock(Kind kind, Properties properties) {
        super(properties);
        this.kind = kind;
    }

    public Kind getKind() {
        return kind;
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        if (!held.is(kind.crate())) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof BarBlockEntity bar) {
            if (bar.getStock() >= BarBlockEntity.MAX_STOCK) {
                player.displayClientMessage(Component.literal("Already full!"), true);
            } else {
                bar.addStock(RESTOCK_AMOUNT);
                if (!player.getAbilities().instabuild) {
                    held.shrink(1);
                }
                player.displayClientMessage(Component.literal("Stock: " + bar.getStock() + "/" + BarBlockEntity.MAX_STOCK), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BarBlockEntity(pos, state);
    }

    /** Furniture is never walked over: keeps customers from climbing onto it. */
    @Override
    public boolean isPathfindable(net.minecraft.world.level.block.state.BlockState state,
                                  net.minecraft.world.level.BlockGetter level, net.minecraft.core.BlockPos pos,
                                  net.minecraft.world.level.pathfinder.PathComputationType type) {
        return false;
    }
}
