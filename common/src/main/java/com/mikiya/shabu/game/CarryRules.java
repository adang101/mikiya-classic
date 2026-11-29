package com.mikiya.shabu.game;

import com.mikiya.shabu.item.ServiceItems;
import com.mikiya.shabu.registry.ModItems;
import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.PlayerEvent;
import dev.architectury.event.events.common.TickEvent;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Overcooked-style "hands are full" rules: a player carries at most {@link GameTuning#CARRY_LIMIT} service items
 * (plated dishes + dirty plate stacks, counted by stack), or {@link GameTuning#CARRY_LIMIT_TRAY} with a serving tray in
 * the offhand, which also slows walking by 10 %.
 *
 * <p>Known limitation: service items put into containers (chests...) are not deleted; they are harmless there (a
 * plated dish is tied to a table of a finished game) and are removed from every participant inventory at game end.
 */
public final class CarryRules {
    private static final UUID TRAY_MODIFIER_ID = UUID.fromString("5a1f0a3c-7d2e-4c11-9b6a-3f0d2b7e41aa");

    private CarryRules() {
    }

    public static void init() {
        PlayerEvent.PICKUP_ITEM_PRE.register((player, entity, stack) -> {
            if (!player.level().isClientSide && ServiceItems.isServiceItem(stack)
                    && !canCarry(player, stack.getCount())) {
                if (player instanceof ServerPlayer sp && entity.tickCount % 10 == 0) {
                    warnFull(sp);
                }
                return EventResult.interruptFalse();
            }
            return EventResult.pass();
        });
        TickEvent.PLAYER_POST.register(player -> {
            if (player instanceof ServerPlayer sp && sp.tickCount % 5 == 0) {
                tickTray(sp);
            }
        });
    }

    public static boolean hasTray(Player player) {
        return player.getOffhandItem().is(ModItems.SERVING_TRAY.get());
    }

    public static int limit(Player player) {
        return hasTray(player) ? GameTuning.CARRY_LIMIT_TRAY : GameTuning.CARRY_LIMIT;
    }

    /** Number of service-item stacks in the whole inventory (main, armor, offhand). */
    public static int carried(Player player) {
        Inventory inv = player.getInventory();
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (ServiceItems.isServiceItem(s)) {
                n += s.getCount();
            }
        }
        return n;
    }

    public static boolean canCarry(Player player, int extra) {
        return carried(player) + extra <= limit(player);
    }

    public static void warnFull(ServerPlayer player) {
        player.displayClientMessage(Component.literal("Your hands are full! (" + carried(player) + "/" + limit(player)
                + ")").withStyle(ChatFormatting.RED), true);
    }

    /** Gives a service item if the carry limit allows. @return false (with an actionbar warning) when full. */
    public static boolean give(ServerPlayer player, ItemStack stack) {
        if (!canCarry(player, stack.getCount())) {
            warnFull(player);
            return false;
        }
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
        return true;
    }

    /** Applies / removes the -10 % speed modifier depending on the offhand. */
    public static void tickTray(ServerPlayer player) {
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) {
            return;
        }
        boolean tray = hasTray(player);
        boolean has = speed.getModifier(TRAY_MODIFIER_ID) != null;
        if (tray && !has) {
            speed.addTransientModifier(new AttributeModifier(TRAY_MODIFIER_ID, "Mikiya serving tray",
                    GameTuning.TRAY_SPEED_MODIFIER, AttributeModifier.Operation.MULTIPLY_TOTAL));
        } else if (!tray && has) {
            speed.removeModifier(TRAY_MODIFIER_ID);
        }
    }

    /** Deletes every service item (plated dish, dirty plate stack, order slip) from the player's inventory. */
    public static void clearServiceItems(ServerPlayer player) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (ServiceItems.isServiceItem(s) || ServiceItems.isOrderSlip(s)) {
                inv.setItem(i, ItemStack.EMPTY);
            }
        }
    }
}
