package com.mikiya.shabu.structure;

import com.mikiya.shabu.game.GameManager;
import com.mikiya.shabu.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Shared build / demolish entry points used by the deed menu and the /shabu commands. */
public final class RestaurantService {
    private RestaurantService() {
    }

    /**
     * Builds a restaurant in front of the player.
     *
     * @return null on success, otherwise a human readable reason why nothing was built
     */
    @Nullable
    public static String build(ServerPlayer player, int tables, boolean consumeDeed) {
        if (player.getServer() == null || !(player.level() instanceof ServerLevel level)) {
            return "Not on a server.";
        }
        if (level.dimension() != Level.OVERWORLD) {
            return "Restaurants can only be built in the Overworld.";
        }
        GameManager manager = GameManager.get(player.getServer());
        if (manager.layout() != null) {
            return "A restaurant already exists in this world. Use /shabu demolish first.";
        }
        if (manager.isRunning()) {
            return "A game is running.";
        }
        Direction facing = player.getDirection();
        BlockPos origin = player.blockPosition().relative(facing, 3);
        if (!RestaurantGenerator.fitsHeight(level, origin)) {
            return "Not enough vertical space to build here.";
        }
        ItemStack deed = null;
        if (consumeDeed && !player.getAbilities().instabuild) {
            deed = findDeed(player);
            if (deed == null) {
                return "You need a Restaurant Deed in your inventory.";
            }
        }
        RestaurantLayout layout = RestaurantGenerator.generate(level, origin, facing, tables);
        manager.setLayout(layout);
        if (deed != null) {
            deed.shrink(1);
        }
        player.displayClientMessage(Component.literal("Your restaurant with " + layout.tables().size()
                + " tables has been built!"), false);
        return null;
    }

    /** Pre-flight checks shared by every build path. */
    @Nullable
    private static String checkCanBuildAt(ServerLevel level, BlockPos origin, GameManager manager) {
        if (level.dimension() != Level.OVERWORLD) {
            return "Restaurants can only be built in the Overworld.";
        }
        if (manager.layout() != null) {
            return "A restaurant already exists in this world. Use /shabu demolish first.";
        }
        if (manager.isRunning()) {
            return "A game is running.";
        }
        if (!RestaurantGenerator.fitsHeight(level, origin)) {
            return "Not enough vertical space to build here.";
        }
        return null;
    }

    /**
     * Console-friendly build: places the restaurant at {@code origin} (centre of the front wall, first air layer)
     * extending towards {@code facing}.
     *
     * @return null on success, otherwise a human readable reason why nothing was built
     */
    @Nullable
    public static String buildAt(net.minecraft.server.MinecraftServer server, BlockPos origin, Direction facing,
                                 int tables) {
        if (facing.getAxis().isVertical()) {
            return "Facing must be north, south, east or west.";
        }
        ServerLevel level = server.overworld();
        GameManager manager = GameManager.get(server);
        String error = checkCanBuildAt(level, origin, manager);
        if (error != null) {
            return error;
        }
        RestaurantLayout layout = RestaurantGenerator.generate(level, origin, facing, tables);
        manager.setLayout(layout);
        return null;
    }

    @Nullable
    private static ItemStack findDeed(ServerPlayer player) {
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(ModItems.RESTAURANT_DEED.get())) {
                return stack;
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (stack.is(ModItems.RESTAURANT_DEED.get())) {
                return stack;
            }
        }
        return null;
    }

    /** @return null on success, otherwise the reason */
    @Nullable
    public static String demolish(net.minecraft.server.MinecraftServer server) {
        GameManager manager = GameManager.get(server);
        RestaurantLayout layout = manager.layout();
        if (layout == null) {
            return "There is no restaurant to demolish.";
        }
        if (manager.isRunning()) {
            return "A game is running. Stop it first.";
        }
        RestaurantGenerator.demolish(server.overworld(), layout);
        manager.setLayout(null);
        return null;
    }
}
