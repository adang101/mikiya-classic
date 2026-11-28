package com.mikiya.shabu.menu;

import com.mikiya.shabu.game.GameManager;
import com.mikiya.shabu.structure.RestaurantGenerator;
import com.mikiya.shabu.structure.RestaurantService;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** Server-side chest menu: build mode (table count) or game mode (start / stop / restart). */
public class GameSetupMenu extends ChestMenu {
    public enum Mode {
        BUILD, GAME
    }

    private static final int MINUS5 = 10;
    private static final int MINUS1 = 11;
    private static final int COUNT = 13;
    private static final int PLUS1 = 15;
    private static final int PLUS5 = 16;
    private static final int ACTION_A = 20;
    private static final int ACTION_B = 22;
    private static final int ACTION_C = 24;
    private static final int LEADERBOARD = 26;
    private static final int STATUS = 4;

    private static final int DEFAULT_TABLES = 35;

    private final Container container;
    private final Mode mode;
    private int tables = DEFAULT_TABLES;
    @Nullable
    private final ServerPlayer player;

    private GameSetupMenu(int id, Inventory inventory, Container container, Mode mode) {
        super(MenuType.GENERIC_9x3, id, inventory, container, 3);
        this.container = container;
        this.mode = mode;
        this.player = inventory.player instanceof ServerPlayer sp ? sp : null;
        refresh();
    }

    public static void open(ServerPlayer player, Mode mode) {
        player.openMenu(new SimpleMenuProvider(
                (id, inv, p) -> new GameSetupMenu(id, inv, new SimpleContainer(27), mode),
                Component.literal(mode == Mode.BUILD ? "Build Restaurant" : "Time Clock")));
    }

    private static ItemStack icon(net.minecraft.world.item.Item item, String name) {
        return MenuIcons.icon(item, name, false, "Click");
    }

    @Nullable
    private com.mikiya.shabu.game.GameSession runningSession() {
        return player == null || player.getServer() == null ? null
                : GameManager.get(player.getServer()).runningSession();
    }

    private boolean running() {
        return runningSession() != null;
    }

    private ItemStack statusIcon() {
        var s = runningSession();
        if (s == null) {
            return icon(Items.CLOCK, "No game running");
        }
        if (s.isCountdown()) {
            return icon(Items.CLOCK, "Starting...");
        }
        int sec = s.ticksRemaining() / 20;
        return icon(Items.CLOCK, String.format("%02d:%02d left - tips %d", sec / 60, sec % 60, s.totalTips()));
    }

    private void refresh() {
        container.clearContent();
        if (mode == Mode.BUILD) {
            container.setItem(MINUS5, icon(Items.RED_DYE, "-5 tables"));
            container.setItem(MINUS1, icon(Items.ORANGE_DYE, "-1 table"));
            ItemStack count = icon(Items.PAPER, tables + " tables");
            count.setCount(Math.max(1, Math.min(64, tables)));
            container.setItem(COUNT, count);
            container.setItem(PLUS1, icon(Items.GREEN_DYE, "+1 table"));
            container.setItem(PLUS5, icon(Items.LIME_DYE, "+5 tables"));
            container.setItem(ACTION_B, icon(Items.LIME_CONCRETE, "Build here"));
        } else {
            boolean running = running();
            container.setItem(STATUS, statusIcon());
            if (!running) {
                container.setItem(ACTION_A, icon(Items.LIME_CONCRETE, "Start (everyone in the break room plays)"));
            }
            container.setItem(ACTION_B, icon(Items.RED_CONCRETE, "End early"));
            container.setItem(ACTION_C, icon(Items.YELLOW_CONCRETE, "Restart"));
            container.setItem(LEADERBOARD, icon(Items.GOLD_INGOT, "Leaderboard (prints to chat)"));
        }
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (slotId >= 0 && slotId < 27) {
            if (!MenuIcons.isButtonClick(clickType)) {
                MenuIcons.resync(this, player);
                return;
            }
            if (mode == Mode.BUILD) {
                switch (slotId) {
                    case MINUS5 -> tables = RestaurantGenerator.clampTables(tables - 5);
                    case MINUS1 -> tables = RestaurantGenerator.clampTables(tables - 1);
                    case PLUS1 -> tables = RestaurantGenerator.clampTables(tables + 1);
                    case PLUS5 -> tables = RestaurantGenerator.clampTables(tables + 5);
                    case ACTION_B -> {
                        if (player instanceof ServerPlayer sp) {
                            sp.closeContainer();
                            String error = RestaurantService.build(sp, tables, true);
                            if (error != null) {
                                sp.displayClientMessage(Component.literal(error), false);
                            }
                        }
                        return;
                    }
                    default -> {
                    }
                }
            } else if (player instanceof ServerPlayer sp && sp.getServer() != null) {
                GameManager manager = GameManager.get(sp.getServer());
                if (slotId == LEADERBOARD) {
                    sp.closeContainer();
                    for (Component line : manager.leaderboardLines(sp.getServer())) {
                        sp.sendSystemMessage(line);
                    }
                    return;
                }
                if (slotId == ACTION_A && !manager.isRunning()) {
                    sp.closeContainer();
                    manager.startGame(sp);
                    return;
                } else if (slotId == ACTION_B) {
                    sp.closeContainer();
                    manager.stopGame(sp);
                    return;
                } else if (slotId == ACTION_C) {
                    sp.closeContainer();
                    manager.restartGame(sp);
                    return;
                }
            }
            refresh();
            MenuIcons.resync(this, player);
            return;
        }
        super.clicked(slotId, button, clickType, player);
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, net.minecraft.world.inventory.Slot slot) {
        return false;
    }

    @Override
    public boolean canDragTo(net.minecraft.world.inventory.Slot slot) {
        return slot.container != container;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }
}
