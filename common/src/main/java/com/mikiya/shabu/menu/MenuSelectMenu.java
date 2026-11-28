package com.mikiya.shabu.menu;

import com.mikiya.shabu.game.MenuTier;
import com.mikiya.shabu.game.SoupBase;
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

/** Server-side chest menu to choose tier + soup for a table. */
public class MenuSelectMenu extends ChestMenu {
    private static final int[] TIER_SLOTS = {2, 4, 6};
    private static final int[] SOUP_SLOTS = {10, 11, 12, 13, 14};
    private static final int CONFIRM_SLOT = 22;
    private static final int WANTS_SLOT = 24;

    private final Container container;
    private final int tableNumber;
    private final String wants;
    @Nullable
    private final Callback callback;
    @Nullable
    private MenuTier tier;
    @Nullable
    private SoupBase soup;

    /** Called server-side when a player confirms a complete selection. */
    @FunctionalInterface
    public interface Callback {
        void confirmed(ServerPlayer player, MenuTier tier, SoupBase soup);
    }

    public MenuSelectMenu(int id, Inventory inventory, int tableNumber) {
        this(id, inventory, new SimpleContainer(27), tableNumber, "", null);
    }

    private MenuSelectMenu(int id, Inventory inventory, Container container, int tableNumber, String wants,
                           @Nullable Callback callback) {
        super(MenuType.GENERIC_9x3, id, inventory, container, 3);
        this.container = container;
        this.tableNumber = tableNumber;
        this.wants = wants;
        this.callback = callback;
        refresh();
    }

    public static void open(ServerPlayer player, int tableNumber) {
        open(player, tableNumber, "", null);
    }

    /** Opens the menu; {@code wants} is e.g. "Group wants: Gold + Tom Yum" (shown in the title and a paper icon). */
    public static void open(ServerPlayer player, int tableNumber, String wants, @Nullable Callback callback) {
        player.openMenu(new SimpleMenuProvider(
                (id, inv, p) -> new MenuSelectMenu(id, inv, new SimpleContainer(27), tableNumber, wants, callback),
                Component.literal("Table " + tableNumber + (wants.isEmpty() ? " - Menu" : " - " + wants))));
    }

    @Nullable
    public MenuTier selectedTier() {
        return tier;
    }

    @Nullable
    public SoupBase selectedSoup() {
        return soup;
    }

    public int tableNumber() {
        return tableNumber;
    }

    private void refresh() {
        container.clearContent();
        MenuTier[] tiers = MenuTier.values();
        for (int i = 0; i < tiers.length; i++) {
            ItemStack icon = new ItemStack(i == 0 ? Items.IRON_INGOT : i == 1 ? Items.GOLD_INGOT : Items.DIAMOND);
            icon.setHoverName(Component.literal((tiers[i] == tier ? "> " : "") + tiers[i].displayName()));
            container.setItem(TIER_SLOTS[i], icon);
        }
        SoupBase[] soups = SoupBase.values();
        for (int i = 0; i < soups.length; i++) {
            ItemStack icon = new ItemStack(Items.BOWL);
            icon.setHoverName(Component.literal((soups[i] == soup ? "> " : "") + soups[i].displayName()));
            container.setItem(SOUP_SLOTS[i], icon);
        }
        ItemStack confirm = new ItemStack(Items.LIME_CONCRETE);
        confirm.setHoverName(Component.literal("Confirm"));
        container.setItem(CONFIRM_SLOT, confirm);
        if (!wants.isEmpty()) {
            ItemStack paper = new ItemStack(Items.PAPER);
            paper.setHoverName(Component.literal(wants));
            container.setItem(WANTS_SLOT, paper);
        }
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (slotId >= 0 && slotId < 27) {
            for (int i = 0; i < TIER_SLOTS.length; i++) {
                if (slotId == TIER_SLOTS[i]) {
                    tier = MenuTier.values()[i];
                }
            }
            for (int i = 0; i < SOUP_SLOTS.length; i++) {
                if (slotId == SOUP_SLOTS[i]) {
                    soup = SoupBase.values()[i];
                }
            }
            if (slotId == CONFIRM_SLOT && tier != null && soup != null && player instanceof ServerPlayer sp) {
                sp.closeContainer();
                if (callback != null) {
                    callback.confirmed(sp, tier, soup);
                }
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
