package com.mikiya.shabu.command;

import com.mikiya.shabu.game.GameManager;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/** /shabu root command. */
public final class ShabuCommand {
    private ShabuCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext context,
                                Commands.CommandSelection selection) {
        dispatcher.register(Commands.literal("shabu")
                .then(Commands.literal("status").executes(ctx -> {
                    String msg = GameManager.get(ctx.getSource().getServer()).statusMessage();
                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                    return 1;
                })));
    }
}
