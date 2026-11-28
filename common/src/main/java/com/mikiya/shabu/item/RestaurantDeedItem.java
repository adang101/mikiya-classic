package com.mikiya.shabu.item;

import com.mikiya.shabu.menu.GameSetupMenu;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Right-click opens the build menu (table count selection). */
public class RestaurantDeedItem extends Item {
    public RestaurantDeedItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            GameSetupMenu.open(sp, GameSetupMenu.Mode.BUILD);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
