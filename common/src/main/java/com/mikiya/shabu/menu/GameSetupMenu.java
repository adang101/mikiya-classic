package com.mikiya.shabu.menu;

import com.mikiya.shabu.game.GameManager;
import com.mikiya.shabu.structure.RestaurantGenerator;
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

/** Server-side chest menu: build mode (table count) or game mode (start / stop / restart). */
public class GameSetupMenu extends ChestMenu {
    public enum Mode {
        BUILD, GAME
    }

    private static final int MINUS = 11;
    private static final int COUNT = 13;
    private static final int PLUS = 15;
    private static final int ACTION_A = 20;
    private static final int ACTION_B = 22;
    private static final int ACTION_C = 24;

    private final Container container;
    private final Mode mode;
    private int tables = RestaurantGenerator.MIN_TABLES;

    private GameSetupMenu(int id, Inventory inventory, Container container, Mode mode) {
        super(MenuType.GENERIC_9x3, id, inventory, container, 3);
        this.container = container;
        this.mode = mode;
        refresh();
    }

    public static void open(ServerPlayer player, Mode mode) {
        player.openMenu(new SimpleMenuProvider(
                (id, inv, p) -> new GameSetupMenu(id, inv, new SimpleContainer(27), mode),
                Component.literal(mode == Mode.BUILD ? "Build Restaurant" : "Time Clock")));
    }

    private static ItemStack icon(net.minecraft.world.item.Item item, String name) {
        ItemStack stack = new ItemStack(item);
        stack.setHoverName(Component.literal(name));
        return stack;
    }

    private void refresh() {
        container.clearContent();
        if (mode == Mode.BUILD) {
            container.setItem(MINUS, icon(Items.RED_DYE, "-5 tables"));
            container.setItem(COUNT, icon(Items.PAPER, tables + " tables"));
            container.setItem(PLUS, icon(Items.LIME_DYE, "+5 tables"));
            container.setItem(ACTION_B, icon(Items.LIME_CONCRETE, "Build"));
        } else {
            container.setItem(ACTION_A, icon(Items.LIME_CONCRETE, "Start"));
            container.setItem(ACTION_B, icon(Items.RED_CONCRETE, "End early"));
            container.setItem(ACTION_C, icon(Items.YELLOW_CONCRETE, "Restart"));
        }
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (slotId >= 0 && slotId < 27) {
            if (mode == Mode.BUILD) {
                if (slotId == MINUS) {
                    tables = RestaurantGenerator.clampTables(tables - 5);
                } else if (slotId == PLUS) {
                    tables = RestaurantGenerator.clampTables(tables + 5);
                } else if (slotId == ACTION_B && player instanceof ServerPlayer sp) {
                    sp.closeContainer();
                    sp.displayClientMessage(Component.literal("Restaurant generation is not available yet ("
                            + tables + " tables selected)."), false);
                    return;
                }
            } else if (player instanceof ServerPlayer sp && sp.getServer() != null
                    && (slotId == ACTION_A || slotId == ACTION_B || slotId == ACTION_C)) {
                sp.closeContainer();
                sp.displayClientMessage(Component.literal(GameManager.get(sp.getServer()).statusMessage()), false);
                return;
            }
            refresh();
            return;
        }
        super.clicked(slotId, button, clickType, player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }
}
