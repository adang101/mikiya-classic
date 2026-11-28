package com.mikiya.shabu.game;

import com.mikiya.shabu.item.ServiceItems;
import com.mikiya.shabu.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Block-use entry points of the front-of-house blocks (host stand, POS, counters, dish return, tray rack). */
public final class ServiceActions {
    private ServiceActions() {
    }

    @Nullable
    private static GameSession running(Level level) {
        if (level.isClientSide || level.getServer() == null) {
            return null;
        }
        return GameManager.get(level.getServer()).runningSession();
    }

    private static InteractionResult clientResult(Level level) {
        return level.isClientSide ? InteractionResult.SUCCESS : InteractionResult.PASS;
    }

    /** Right-click on the host stand. */
    public static InteractionResult onHostStandUse(Level level, BlockPos pos, Player player, InteractionHand hand) {
        if (level.isClientSide) {
            return hand == InteractionHand.MAIN_HAND ? InteractionResult.SUCCESS : InteractionResult.PASS;
        }
        GameSession s = running(level);
        if (s == null || !(player instanceof ServerPlayer sp) || hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        s.openHostMenu(sp);
        return InteractionResult.CONSUME;
    }

    /** Hit (left-click) on the host stand also opens the menu. */
    public static void onHostStandHit(ServerPlayer player) {
        GameSession s = running(player.level());
        if (s != null && ClickCooldown.tryAcquire(player, "host_left", 12)) {
            s.openHostMenu(player);
        }
    }

    public static InteractionResult onPosUse(Level level, BlockPos pos, Player player, InteractionHand hand) {
        if (level.isClientSide) {
            return ServiceItems.isOrderSlip(player.getItemInHand(hand)) || hand == InteractionHand.MAIN_HAND
                    ? InteractionResult.SUCCESS : InteractionResult.PASS;
        }
        GameSession s = running(level);
        if (s == null || !(player instanceof ServerPlayer sp)) {
            return InteractionResult.PASS;
        }
        return s.handlePosUse(sp, hand);
    }

    public static InteractionResult onDishReturnUse(Level level, BlockPos pos, Player player, InteractionHand hand) {
        if (level.isClientSide) {
            return ServiceItems.isDirtyStack(player.getItemInHand(hand)) || hand == InteractionHand.MAIN_HAND
                    ? InteractionResult.SUCCESS : InteractionResult.PASS;
        }
        GameSession s = running(level);
        if (s == null || !(player instanceof ServerPlayer sp)) {
            return InteractionResult.PASS;
        }
        return s.handleDishReturn(sp, hand);
    }

    public static InteractionResult onCounterUse(Level level, BlockPos pos, Player player, InteractionHand hand,
                                                 boolean pass) {
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        GameSession s = running(level);
        if (s == null || !(player instanceof ServerPlayer sp)) {
            return InteractionResult.CONSUME;
        }
        return s.handleCounter(sp, pos, pass);
    }

    /** Tray rack: hands out a serving tray (into the offhand when it is free). */
    public static InteractionResult onTrayRackUse(Level level, BlockPos pos, Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(player instanceof ServerPlayer sp)) {
            return InteractionResult.PASS;
        }
        for (int i = 0; i < sp.getInventory().getContainerSize(); i++) {
            if (sp.getInventory().getItem(i).is(ModItems.SERVING_TRAY.get())) {
                sp.displayClientMessage(Component.literal("You already have a serving tray (offhand = carry "
                        + GameTuning.CARRY_LIMIT_TRAY + ").").withStyle(ChatFormatting.GRAY), true);
                return InteractionResult.CONSUME;
            }
        }
        ItemStack tray = new ItemStack(ModItems.SERVING_TRAY.get());
        if (sp.getOffhandItem().isEmpty()) {
            sp.setItemInHand(InteractionHand.OFF_HAND, tray);
        } else if (!sp.getInventory().add(tray)) {
            sp.drop(tray, false);
        }
        sp.displayClientMessage(Component.literal("Serving tray: keep it in your offhand to carry "
                + GameTuning.CARRY_LIMIT_TRAY + " dishes (you walk a bit slower).").withStyle(ChatFormatting.GREEN),
                true);
        return InteractionResult.CONSUME;
    }
}
