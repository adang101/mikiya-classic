package com.mikiya.shabu.command;

import com.mikiya.shabu.game.GameManager;
import com.mikiya.shabu.structure.RestaurantGenerator;
import com.mikiya.shabu.structure.RestaurantService;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** /shabu root command. */
public final class ShabuCommand {
    private ShabuCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext context,
                                Commands.CommandSelection selection) {
        dispatcher.register(Commands.literal("shabu")
                .then(Commands.literal("build").requires(src -> src.hasPermission(2))
                        .then(Commands.argument("tables", IntegerArgumentType.integer(
                                        RestaurantGenerator.MIN_TABLES, RestaurantGenerator.MAX_TABLES))
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    String error = RestaurantService.build(player,
                                            IntegerArgumentType.getInteger(ctx, "tables"), false);
                                    if (error != null) {
                                        ctx.getSource().sendFailure(Component.literal(error));
                                        return 0;
                                    }
                                    return 1;
                                })))
                .then(Commands.literal("demolish").requires(src -> src.hasPermission(2))
                        .executes(ctx -> {
                            String error = RestaurantService.demolish(ctx.getSource().getServer());
                            if (error != null) {
                                ctx.getSource().sendFailure(Component.literal(error));
                                return 0;
                            }
                            ctx.getSource().sendSuccess(() -> Component.literal("Restaurant demolished."), true);
                            return 1;
                        }))
                .then(Commands.literal("status").executes(ctx -> {
                    String msg = GameManager.get(ctx.getSource().getServer()).statusMessage();
                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                    return 1;
                })));
    }
}
