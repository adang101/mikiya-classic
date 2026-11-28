package com.mikiya.shabu.command;

import com.mikiya.shabu.game.GameManager;
import com.mikiya.shabu.game.SelfTest;
import com.mikiya.shabu.structure.RestaurantGenerator;
import com.mikiya.shabu.structure.RestaurantService;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
                .then(Commands.literal("build").requires(src -> src.hasPermission(2))
                        .then(Commands.argument("tables", IntegerArgumentType.integer(
                                        RestaurantGenerator.MIN_TABLES, RestaurantGenerator.MAX_TABLES))
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .then(Commands.argument("facing", StringArgumentType.word())
                                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                        new String[]{"north", "south", "east", "west"}, b))
                                                .executes(ctx -> {
                                                    CommandSourceStack src = ctx.getSource();
                                                    String f = StringArgumentType.getString(ctx, "facing");
                                                    Direction dir = Direction.byName(f);
                                                    if (dir == null || dir.getAxis().isVertical()) {
                                                        src.sendFailure(Component.literal(
                                                                "facing must be north, south, east or west"));
                                                        return 0;
                                                    }
                                                    BlockPos pos = BlockPosArgument.getBlockPos(ctx, "pos");
                                                    String error = RestaurantService.buildAt(src.getServer(), pos, dir,
                                                            IntegerArgumentType.getInteger(ctx, "tables"));
                                                    if (error != null) {
                                                        src.sendFailure(Component.literal(error));
                                                        return 0;
                                                    }
                                                    src.sendSuccess(() -> Component.literal("Restaurant built at "
                                                            + pos.toShortString() + " facing " + dir.getName()), true);
                                                    return 1;
                                                })))))
                .then(Commands.literal("selftest").requires(src -> src.hasPermission(2))
                        .executes(ctx -> selftest(ctx.getSource(), RestaurantGenerator.MIN_TABLES,
                                SelfTest.DEFAULT_SECONDS))
                        .then(Commands.argument("tables", IntegerArgumentType.integer(
                                        RestaurantGenerator.MIN_TABLES, RestaurantGenerator.MAX_TABLES))
                                .executes(ctx -> selftest(ctx.getSource(),
                                        IntegerArgumentType.getInteger(ctx, "tables"), SelfTest.DEFAULT_SECONDS))
                                .then(Commands.argument("durationSeconds", IntegerArgumentType.integer(
                                                SelfTest.MIN_SECONDS, SelfTest.MAX_SECONDS))
                                        .executes(ctx -> selftest(ctx.getSource(),
                                                IntegerArgumentType.getInteger(ctx, "tables"),
                                                IntegerArgumentType.getInteger(ctx, "durationSeconds"))))))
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
                .then(Commands.literal("start")
                        .executes(ctx -> start(ctx.getSource(), null))
                        .then(Commands.argument("tables", IntegerArgumentType.integer(1, 200))
                                .executes(ctx -> start(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "tables")))))
                .then(Commands.literal("stop").executes(ctx -> {
                    CommandSourceStack src = ctx.getSource();
                    String error = GameManager.get(src.getServer()).tryStop(src.getPlayer(), src.hasPermission(2));
                    return result(src, error, "Game ended.");
                }))
                .then(Commands.literal("restart").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    String error = GameManager.get(ctx.getSource().getServer()).tryRestart(player);
                    return result(ctx.getSource(), error, "Game restarted.");
                }))
                .then(Commands.literal("leaderboard").executes(ctx -> {
                    for (Component line : GameManager.get(ctx.getSource().getServer())
                            .leaderboardLines(ctx.getSource().getServer())) {
                        ctx.getSource().sendSuccess(() -> line, false);
                    }
                    return 1;
                }))
                .then(Commands.literal("status").executes(ctx -> {
                    String msg = GameManager.get(ctx.getSource().getServer()).statusMessage();
                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                    return 1;
                })));
    }

    private static int selftest(CommandSourceStack src, int tables, int seconds) {
        String error = GameManager.get(src.getServer()).startSelfTest(tables, seconds);
        return result(src, error, "Self-test started (" + seconds + " s). Watch the log for [selftest] lines; "
                + "stop early with /shabu stop.");
    }

    private static int start(CommandSourceStack src, Integer tables) throws CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        String error = GameManager.get(src.getServer()).tryStart(player, tables);
        return result(src, error, "Game starting!");
    }

    private static int result(CommandSourceStack src, String error, String success) {
        if (error != null) {
            src.sendFailure(Component.literal(error));
            return 0;
        }
        src.sendSuccess(() -> Component.literal(success), false);
        return 1;
    }
}
