package com.mikiya.shabu.menu;

import com.mikiya.shabu.game.GameManager;
import com.mikiya.shabu.structure.RestaurantGenerator;
import com.mikiya.shabu.structure.RestaurantService;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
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
    private static final int SHIFT_LUNCH = 11;
    private static final int SHIFT_DINNER = 13;
    private static final int SHIFT_WEEKEND = 15;

    private static final int DEFAULT_TABLES = 35;

    private final Container container;
    private final Mode mode;
    private int tables = DEFAULT_TABLES;
    private com.mikiya.shabu.game.ShiftType shift = com.mikiya.shabu.game.ShiftType.DEFAULT;
    @Nullable
    private final ServerPlayer player;

    private GameSetupMenu(int id, Inventory inventory, Container container, Mode mode) {
        super(MenuType.GENERIC_9x3, id, inventory, container, 3);
        this.container = container;
        this.mode = mode;
        this.player = inventory.player instanceof ServerPlayer sp ? sp : null;
        if (this.player != null && this.player.getServer() != null) {
            this.shift = GameManager.get(this.player.getServer()).selectedShift();
        }
        refresh();
    }

    public static void open(ServerPlayer player, Mode mode) {
        player.openMenu(new SimpleMenuProvider(
                (id, inv, p) -> new GameSetupMenu(id, inv, new SimpleContainer(27), mode),
                Component.literal(mode == Mode.BUILD ? "Build Restaurant" : "Time Clock")));
    }

    private static ItemStack icon(net.minecraft.world.item.Item item, String name, ChatFormatting color, String... lore) {
        List<Component> lines = new ArrayList<>();
        for (String l : lore) {
            lines.add(MenuIcons.text(l, ChatFormatting.GRAY));
        }
        return MenuIcons.icon(item, MenuIcons.text(name, color, ChatFormatting.BOLD), false, lines);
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
            return icon(Items.CLOCK, "No game running", ChatFormatting.GRAY, "Pick a shift and press Start");
        }
        if (s.isCountdown()) {
            return icon(Items.CLOCK, "Starting...", ChatFormatting.YELLOW, "Get to your stations!");
        }
        int sec = s.ticksRemaining() / 20;
        return icon(Items.CLOCK, String.format("%02d:%02d left", sec / 60, sec % 60),
                sec <= 60 ? ChatFormatting.RED : ChatFormatting.GREEN,
                "Team tips: " + s.totalTips() + " coins", s.shift().displayName + " shift");
    }

    private ItemStack shiftIcon(com.mikiya.shabu.game.ShiftType type, net.minecraft.world.item.Item item,
                                ChatFormatting color, String difficulty, String... info) {
        boolean selected = type == shift;
        List<Component> lore = new ArrayList<>();
        lore.add(MenuIcons.text(difficulty, color));
        for (String l : info) {
            lore.add(MenuIcons.text(l, ChatFormatting.GRAY));
        }
        lore.add(selected ? MenuIcons.text("\u2714 Selected \u2014 press Start", ChatFormatting.GREEN)
                : MenuIcons.text("Click to select", ChatFormatting.DARK_GRAY));
        return MenuIcons.icon(item, MenuIcons.text((selected ? "\u25b6 " : "") + type.displayName + " shift", color,
                ChatFormatting.BOLD), selected, lore);
    }

    private void refresh() {
        MenuIcons.fillBackground(container);
        if (mode == Mode.BUILD) {
            container.setItem(MINUS5, icon(Items.RED_DYE, "-5 tables", ChatFormatting.RED));
            container.setItem(MINUS1, icon(Items.ORANGE_DYE, "-1 table", ChatFormatting.GOLD));
            ItemStack count = icon(Items.PAPER, tables + " tables", ChatFormatting.YELLOW,
                    "More tables = a bigger dining hall,", "bigger star targets and more chefs.",
                    "Allowed: " + RestaurantGenerator.clampTables(0) + " to " + RestaurantGenerator.clampTables(1000));
            count.setCount(Math.max(1, Math.min(64, tables)));
            container.setItem(COUNT, count);
            container.setItem(PLUS1, icon(Items.GREEN_DYE, "+1 table", ChatFormatting.GREEN));
            container.setItem(PLUS5, icon(Items.LIME_DYE, "+5 tables", ChatFormatting.GREEN));
            container.setItem(ACTION_B, MenuIcons.icon(Items.LIME_CONCRETE,
                    MenuIcons.text("\u2714 Build here", ChatFormatting.GREEN, ChatFormatting.BOLD), true,
                    List.of(MenuIcons.text("Builds a " + tables + " table restaurant", ChatFormatting.GRAY),
                            MenuIcons.text("in front of you.", ChatFormatting.GRAY))));
        } else {
            boolean running = running();
            container.setItem(STATUS, statusIcon());
            if (!running) {
                container.setItem(SHIFT_LUNCH, shiftIcon(com.mikiya.shabu.game.ShiftType.LUNCH, Items.BREAD,
                        ChatFormatting.GREEN, "Relaxed", "Slow arrivals, long patience", "No special events"));
                container.setItem(SHIFT_DINNER, shiftIcon(com.mikiya.shabu.game.ShiftType.DINNER_RUSH,
                        Items.COOKED_BEEF, ChatFormatting.GOLD, "Normal", "Steady arrivals", "1-2 rush waves"));
                container.setItem(SHIFT_WEEKEND, shiftIcon(com.mikiya.shabu.game.ShiftType.WEEKEND_MADNESS,
                        Items.FIREWORK_ROCKET, ChatFormatting.RED, "Hard", "Fast arrivals, short patience",
                        "VIPs, birthdays, inspector, spill storms"));
                container.setItem(ACTION_A, MenuIcons.icon(Items.LIME_CONCRETE,
                        MenuIcons.text("\u25b6 START SHIFT", ChatFormatting.GREEN, ChatFormatting.BOLD), true,
                        List.of(MenuIcons.text("Everyone standing in the", ChatFormatting.GRAY),
                                MenuIcons.text("break room plays.", ChatFormatting.GRAY),
                                MenuIcons.text(shift.displayName + " shift", ChatFormatting.WHITE))));
            }
            container.setItem(ACTION_B, icon(Items.RED_CONCRETE, "End early", ChatFormatting.RED,
                    "Stops the running game", "and shows the results."));
            container.setItem(ACTION_C, icon(Items.YELLOW_CONCRETE, "Restart", ChatFormatting.YELLOW,
                    "Stop, clean up and start again."));
            container.setItem(LEADERBOARD, icon(Items.GOLD_INGOT, "Leaderboard", ChatFormatting.GOLD,
                    "Prints the records to chat."));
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
                    case MINUS5 -> { tables = RestaurantGenerator.clampTables(tables - 5); MenuIcons.click(player); }
                    case MINUS1 -> { tables = RestaurantGenerator.clampTables(tables - 1); MenuIcons.click(player); }
                    case PLUS1 -> { tables = RestaurantGenerator.clampTables(tables + 1); MenuIcons.click(player); }
                    case PLUS5 -> { tables = RestaurantGenerator.clampTables(tables + 5); MenuIcons.click(player); }
                    case ACTION_B -> {
                        MenuIcons.confirm(player);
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
                    MenuIcons.click(player);
                    sp.closeContainer();
                    for (Component line : manager.leaderboardLines(sp.getServer())) {
                        sp.sendSystemMessage(line);
                    }
                    return;
                }
                if (!manager.isRunning() && (slotId == SHIFT_LUNCH || slotId == SHIFT_DINNER
                        || slotId == SHIFT_WEEKEND)) {
                    MenuIcons.select(player);
                    shift = slotId == SHIFT_LUNCH ? com.mikiya.shabu.game.ShiftType.LUNCH
                            : slotId == SHIFT_DINNER ? com.mikiya.shabu.game.ShiftType.DINNER_RUSH
                            : com.mikiya.shabu.game.ShiftType.WEEKEND_MADNESS;
                    manager.setSelectedShift(shift);
                } else if (slotId == ACTION_A && !manager.isRunning()) {
                    MenuIcons.confirm(player);
                    sp.closeContainer();
                    manager.startGame(sp, shift);
                    return;
                } else if (slotId == ACTION_B) {
                    MenuIcons.click(player);
                    sp.closeContainer();
                    manager.stopGame(sp);
                    return;
                } else if (slotId == ACTION_C) {
                    MenuIcons.click(player);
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
