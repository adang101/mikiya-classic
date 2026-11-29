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
            container.setItem(TIER_SLOTS[i], MenuIcons.icon(
                    i == 0 ? Items.IRON_INGOT : i == 1 ? Items.GOLD_INGOT : Items.DIAMOND,
                    (tiers[i] == tier ? "> " : "") + tiers[i].displayName(), tiers[i] == tier,
                    tiers[i] == tier ? "Selected" : "Click to select"));
        }
        SoupBase[] soups = SoupBase.values();
        for (int i = 0; i < soups.length; i++) {
            container.setItem(SOUP_SLOTS[i], MenuIcons.icon(Items.BOWL,
                    (soups[i] == soup ? "> " : "") + soups[i].displayName(), soups[i] == soup,
                    soups[i] == soup ? "Selected" : "Click to select"));
        }
        boolean ready = tier != null && soup != null;
        container.setItem(CONFIRM_SLOT, MenuIcons.icon(ready ? Items.LIME_CONCRETE : Items.GRAY_CONCRETE, "Confirm", ready,
                "Tier: " + (tier == null ? "(none)" : tier.displayName()),
                "Soup: " + (soup == null ? "(none)" : soup.displayName()),
                ready ? "Click to confirm" : "Select a tier and a soup first"));
        if (!wants.isEmpty()) {
            container.setItem(WANTS_SLOT, MenuIcons.icon(Items.PAPER, wants, false));
        }
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (slotId >= 0 && slotId < 27) {
            if (!MenuIcons.isButtonClick(clickType)) {
                MenuIcons.resync(this, player);
                return;
            }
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
