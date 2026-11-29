package com.mikiya.shabu.menu;

import com.mikiya.shabu.game.MenuTier;
import com.mikiya.shabu.game.SoupBase;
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

    private static final net.minecraft.world.item.Item[] TIER_ITEMS = {Items.IRON_INGOT, Items.GOLD_INGOT, Items.DIAMOND};
    private static final ChatFormatting[] TIER_COLORS = {ChatFormatting.WHITE, ChatFormatting.GOLD, ChatFormatting.AQUA};
    private static final net.minecraft.world.item.Item[] SOUP_ITEMS = {Items.RED_DYE, Items.BOWL, Items.ORANGE_DYE,
            Items.YELLOW_DYE, Items.APPLE};
    private static final ChatFormatting[] SOUP_COLORS = {ChatFormatting.RED, ChatFormatting.WHITE, ChatFormatting.GOLD,
            ChatFormatting.YELLOW, ChatFormatting.DARK_RED};

    private void refresh() {
        MenuIcons.fillBackground(container);
        // headers
        container.setItem(1, MenuIcons.icon(Items.NAME_TAG, MenuIcons.text("Menu tier", ChatFormatting.YELLOW,
                ChatFormatting.BOLD), false, List.of(MenuIcons.text("Pick what the group ordered", ChatFormatting.GRAY))));
        container.setItem(9, MenuIcons.icon(Items.CAULDRON, MenuIcons.text("Soup base", ChatFormatting.YELLOW,
                ChatFormatting.BOLD), false, List.of(MenuIcons.text("Pick the pot's broth", ChatFormatting.GRAY))));
        MenuTier[] tiers = MenuTier.values();
        for (int i = 0; i < tiers.length; i++) {
            boolean sel = tiers[i] == tier;
            boolean wanted = !wants.isEmpty() && wants.contains(tiers[i].displayName());
            List<Component> lore = new ArrayList<>();
            lore.add(MenuIcons.text("Base tip: " + tiers[i].baseTip() + " coins per guest", ChatFormatting.GOLD));
            if (wanted) {
                lore.add(MenuIcons.text("\u2605 The group asked for this", ChatFormatting.YELLOW));
            }
            lore.add(sel ? MenuIcons.text("\u2714 Selected", ChatFormatting.GREEN)
                    : MenuIcons.text("Click to select", ChatFormatting.DARK_GRAY));
            container.setItem(TIER_SLOTS[i], MenuIcons.icon(TIER_ITEMS[i],
                    MenuIcons.text((sel ? "\u25b6 " : "") + tiers[i].displayName(), TIER_COLORS[i], ChatFormatting.BOLD),
                    sel, lore));
        }
        SoupBase[] soups = SoupBase.values();
        for (int i = 0; i < soups.length; i++) {
            boolean sel = soups[i] == soup;
            boolean wanted = !wants.isEmpty() && wants.contains(soups[i].displayName());
            List<Component> lore = new ArrayList<>();
            if (wanted) {
                lore.add(MenuIcons.text("\u2605 The group asked for this", ChatFormatting.YELLOW));
            }
            lore.add(sel ? MenuIcons.text("\u2714 Selected", ChatFormatting.GREEN)
                    : MenuIcons.text("Click to select", ChatFormatting.DARK_GRAY));
            container.setItem(SOUP_SLOTS[i], MenuIcons.icon(SOUP_ITEMS[i % SOUP_ITEMS.length],
                    MenuIcons.text((sel ? "\u25b6 " : "") + soups[i].displayName(), SOUP_COLORS[i % SOUP_COLORS.length],
                            ChatFormatting.BOLD), sel, lore));
        }
        boolean ready = tier != null && soup != null;
        container.setItem(CONFIRM_SLOT, MenuIcons.icon(ready ? Items.LIME_CONCRETE : Items.GRAY_CONCRETE,
                MenuIcons.text(ready ? "\u2714 Confirm order" : "Confirm order",
                        ready ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY, ChatFormatting.BOLD), ready,
                List.of(MenuIcons.text("Tier: " + (tier == null ? "(none)" : tier.displayName()),
                                tier == null ? ChatFormatting.DARK_GRAY : ChatFormatting.WHITE),
                        MenuIcons.text("Soup: " + (soup == null ? "(none)" : soup.displayName()),
                                soup == null ? ChatFormatting.DARK_GRAY : ChatFormatting.WHITE),
                        ready ? MenuIcons.text("Click to print the order slip", ChatFormatting.GREEN)
                                : MenuIcons.text("Select a tier and a soup first", ChatFormatting.RED))));
        if (!wants.isEmpty()) {
            container.setItem(WANTS_SLOT, MenuIcons.icon(Items.PAPER, MenuIcons.text(wants, ChatFormatting.AQUA,
                    ChatFormatting.BOLD), false, List.of(MenuIcons.text("Table " + tableNumber + " is waiting",
                    ChatFormatting.GRAY))));
        }
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (slotId >= 0 && slotId < 27) {
            if (!MenuIcons.isButtonClick(clickType)) {
                MenuIcons.resync(this, player);
                return;
            }
            boolean picked = false;
            for (int i = 0; i < TIER_SLOTS.length; i++) {
                if (slotId == TIER_SLOTS[i]) {
                    tier = MenuTier.values()[i];
                    picked = true;
                }
            }
            for (int i = 0; i < SOUP_SLOTS.length; i++) {
                if (slotId == SOUP_SLOTS[i]) {
                    soup = SoupBase.values()[i];
                    picked = true;
                }
            }
            if (picked) {
                MenuIcons.select(player);
            }
            if (slotId == CONFIRM_SLOT) {
                if (tier != null && soup != null && player instanceof ServerPlayer sp) {
                    MenuIcons.confirm(player);
                    sp.closeContainer();
                    if (callback != null) {
                        callback.confirmed(sp, tier, soup);
                    }
                    return;
                }
                MenuIcons.error(player);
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
