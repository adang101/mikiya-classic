package com.mikiya.shabu.menu;

import com.mikiya.shabu.game.GameManager;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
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

/**
 * Server-side chest menu of the host stand: waiting groups on the left, free clean tables (with enough seats for the
 * selected group) on the right. Pick a group, pick a table, confirm.
 */
public class HostStandMenu extends ChestMenu {
    /** A queued group as shown in the menu. */
    public record GroupView(UUID id, int size, long waitedTicks, int patienceTicks, boolean vip) {
    }

    /** A free table as shown in the menu. */
    public record TableView(int number, int seats) {
    }

    /** Data/action source (implemented by the game session). */
    public interface Host {
        List<GroupView> groups();

        /** Clean tables that can seat the group (all clean tables when {@code groupId} is null). */
        List<TableView> tables(@Nullable UUID groupId);

        /** @return null on success, otherwise a message for the player */
        @Nullable
        String seat(ServerPlayer player, UUID groupId, int tableNumber);
    }

    private static final int GROUP_COLS = 4;
    private static final int GROUP_ROWS = 5;
    private static final int TABLE_COL0 = 5;
    private static final int PAGE_SIZE = 4 * 5;
    private static final int SLOT_INFO = 45;
    private static final int SLOT_CONFIRM = 49;
    private static final int SLOT_PREV = 52;
    private static final int SLOT_NEXT = 53;

    private final Container container;
    private final Host host;
    @Nullable
    private final ServerPlayer viewer;
    @Nullable
    private UUID selectedGroup;
    private int selectedTable = -1;
    private int page;
    private int refreshCounter;

    private HostStandMenu(int id, Inventory inventory, Container container, Host host) {
        super(MenuType.GENERIC_9x6, id, inventory, container, 6);
        this.container = container;
        this.host = host;
        this.viewer = inventory.player instanceof ServerPlayer sp ? sp : null;
        refresh();
    }

    public static void open(ServerPlayer player, Host host) {
        player.openMenu(new SimpleMenuProvider(
                (id, inv, p) -> new HostStandMenu(id, inv, new SimpleContainer(54), host),
                Component.literal("Host stand - seat a group")));
    }

    private void refresh() {
        MenuIcons.fillBackground(container);
        List<GroupView> groups = host.groups();
        if (selectedGroup != null && groups.stream().noneMatch(g -> g.id().equals(selectedGroup))) {
            selectedGroup = null;
            selectedTable = -1;
        }
        GroupView selected = null;
        for (int i = 0; i < groups.size() && i < GROUP_COLS * GROUP_ROWS; i++) {
            GroupView g = groups.get(i);
            boolean sel = g.id().equals(selectedGroup);
            if (sel) {
                selected = g;
            }
            int slot = (i / GROUP_COLS) * 9 + (i % GROUP_COLS);
            int leftSeconds = (int) Math.max(0, (g.patienceTicks() - g.waitedTicks()) / 20);
            float frac = g.patienceTicks() <= 0 ? 0f
                    : Math.max(0f, Math.min(1f, 1f - g.waitedTicks() / (float) g.patienceTicks()));
            ChatFormatting pc = MenuIcons.patienceColor(frac);
            List<Component> lore = new ArrayList<>();
            lore.add(MenuIcons.text("Party of " + g.size(), ChatFormatting.WHITE));
            lore.add(MenuIcons.text("Waiting " + (g.waitedTicks() / 20) + "s", ChatFormatting.GRAY));
            lore.add(MenuIcons.bar(frac, 12));
            lore.add(MenuIcons.text("Walks out in " + leftSeconds + "s", pc));
            if (g.vip()) {
                lore.add(MenuIcons.text("★ VIP: double tip, half patience", ChatFormatting.GOLD));
            }
            lore.add(sel ? MenuIcons.text("✔ Selected", ChatFormatting.GREEN)
                    : MenuIcons.text("Click to select", ChatFormatting.DARK_GRAY));
            ItemStack icon = MenuIcons.icon(g.vip() ? Items.GOLD_BLOCK
                            : frac > 0.6f ? Items.LIME_WOOL : frac > 0.3f ? Items.YELLOW_WOOL : Items.RED_WOOL,
                    MenuIcons.text((sel ? "▶ " : "") + (g.vip() ? "★ VIP party of " : "Party of ") + g.size(),
                            g.vip() ? ChatFormatting.GOLD : pc, ChatFormatting.BOLD), sel, lore);
            icon.setCount(Math.max(1, Math.min(g.size(), 64)));
            container.setItem(slot, icon);
        }
        for (int r = 0; r < 6; r++) {
            container.setItem(r * 9 + 4, MenuIcons.pane(Items.GRAY_STAINED_GLASS_PANE));
        }
        List<TableView> tables = host.tables(selectedGroup);
        int pages = Math.max(1, (tables.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        page = Math.max(0, Math.min(page, pages - 1));
        boolean selectedStillFree = false;
        int bestFit = Integer.MAX_VALUE;
        if (selected != null) {
            for (TableView t : tables) {
                if (t.seats() >= selected.size()) {
                    bestFit = Math.min(bestFit, t.seats());
                }
            }
        }
        for (int i = 0; i < PAGE_SIZE; i++) {
            int idx = page * PAGE_SIZE + i;
            if (idx >= tables.size()) {
                break;
            }
            TableView t = tables.get(idx);
            boolean sel = t.number() == selectedTable;
            boolean best = selected != null && t.seats() == bestFit;
            int slot = (i / 4) * 9 + TABLE_COL0 + (i % 4);
            List<Component> lore = new ArrayList<>();
            lore.add(MenuIcons.text(t.seats() + " seats", ChatFormatting.WHITE));
            int dist = distanceTo(t.number());
            if (dist >= 0) {
                lore.add(MenuIcons.text(dist + " m from here", dist <= 12 ? ChatFormatting.GREEN
                        : dist <= 25 ? ChatFormatting.YELLOW : ChatFormatting.GOLD));
            }
            if (best) {
                lore.add(MenuIcons.text("✔ Best fit", ChatFormatting.GREEN));
            }
            lore.add(sel ? MenuIcons.text("✔ Selected", ChatFormatting.GREEN)
                    : MenuIcons.text("Click to select", ChatFormatting.DARK_GRAY));
            ItemStack icon = MenuIcons.icon(best ? Items.EMERALD_BLOCK : Items.CRAFTING_TABLE,
                    MenuIcons.text((sel ? "▶ " : "") + "Table " + t.number(),
                            sel ? ChatFormatting.GREEN : ChatFormatting.AQUA, ChatFormatting.BOLD), sel, lore);
            icon.setCount(Math.max(1, Math.min(t.seats(), 64)));
            container.setItem(slot, icon);
        }
        for (TableView t : tables) {
            selectedStillFree |= t.number() == selectedTable;
        }
        if (!selectedStillFree) {
            selectedTable = -1;
        }
        container.setItem(SLOT_INFO, MenuIcons.icon(Items.PAPER,
                MenuIcons.text("Waiting: " + groups.size() + " group(s)", ChatFormatting.YELLOW, ChatFormatting.BOLD),
                false, List.of(MenuIcons.text("Left: waiting parties", ChatFormatting.GRAY),
                        MenuIcons.text("Right: free clean tables" + (selected == null ? "" : " that fit"),
                                ChatFormatting.GRAY),
                        MenuIcons.text("Seating fast earns a tip bonus!", ChatFormatting.GOLD))));
        boolean ready = selected != null && selectedTable > 0;
        container.setItem(SLOT_CONFIRM, MenuIcons.icon(ready ? Items.LIME_CONCRETE : Items.GRAY_CONCRETE,
                MenuIcons.text(ready ? "✔ Seat group" : "Seat group",
                        ready ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY, ChatFormatting.BOLD), ready,
                List.of(MenuIcons.text("Group: " + (selected == null ? "(none)" : "party of " + selected.size()),
                                selected == null ? ChatFormatting.DARK_GRAY : ChatFormatting.WHITE),
                        MenuIcons.text("Table: " + (selectedTable > 0 ? String.valueOf(selectedTable) : "(none)"),
                                selectedTable > 0 ? ChatFormatting.WHITE : ChatFormatting.DARK_GRAY),
                        ready ? MenuIcons.text("Click to seat", ChatFormatting.GREEN)
                                : MenuIcons.text("Select a group and a table", ChatFormatting.RED))));
        if (pages > 1) {
            container.setItem(SLOT_PREV, MenuIcons.icon(Items.ARROW, MenuIcons.text("◀ Previous page",
                    ChatFormatting.WHITE), false, List.of(MenuIcons.text("Page " + (page + 1) + "/" + pages,
                    ChatFormatting.GRAY))));
            container.setItem(SLOT_NEXT, MenuIcons.icon(Items.ARROW, MenuIcons.text("Next page ▶",
                    ChatFormatting.WHITE), false, List.of(MenuIcons.text("Page " + (page + 1) + "/" + pages,
                    ChatFormatting.GRAY))));
        }
    }

    /** Horizontal distance in blocks from the viewer to the table, -1 if unknown. */
    private int distanceTo(int tableNumber) {
        try {
            if (viewer == null || viewer.getServer() == null) {
                return -1;
            }
            var session = GameManager.get(viewer.getServer()).runningSession();
            if (session == null) {
                return -1;
            }
            var info = session.layout().tableByNumber(tableNumber);
            if (info == null) {
                return -1;
            }
            BlockPos p = info.potPos() != null ? info.potPos()
                    : info.tablePositions().isEmpty() ? null : info.tablePositions().get(0);
            if (p == null) {
                return -1;
            }
            double dx = p.getX() + 0.5 - viewer.getX();
            double dz = p.getZ() + 0.5 - viewer.getZ();
            return (int) Math.round(Math.sqrt(dx * dx + dz * dz));
        } catch (RuntimeException e) {
            return -1;
        }
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (slotId >= 0 && slotId < 54) {
            if (!MenuIcons.isButtonClick(clickType)) {
                MenuIcons.resync(this, player);
                return;
            }
            if (handleButton(slotId, player)) {
                return;
            }
            refresh();
            MenuIcons.resync(this, player);
            return;
        }
        super.clicked(slotId, button, clickType, player);
    }

    /** @return true if the menu was closed */
    private boolean handleButton(int slot, Player player) {
        int row = slot / 9;
        int col = slot % 9;
        if (row < GROUP_ROWS && col < GROUP_COLS) {
            List<GroupView> groups = host.groups();
            int idx = row * GROUP_COLS + col;
            if (idx < groups.size()) {
                MenuIcons.select(player);
                selectedGroup = groups.get(idx).id();
                selectedTable = -1;
                page = 0;
            }
        } else if (row < GROUP_ROWS && col >= TABLE_COL0) {
            List<TableView> tables = host.tables(selectedGroup);
            int idx = page * PAGE_SIZE + row * 4 + (col - TABLE_COL0);
            if (idx < tables.size()) {
                MenuIcons.select(player);
                selectedTable = tables.get(idx).number();
            }
        } else if (slot == SLOT_PREV) {
            MenuIcons.click(player);
            page = Math.max(0, page - 1);
        } else if (slot == SLOT_NEXT) {
            MenuIcons.click(player);
            page++;
        } else if (slot == SLOT_CONFIRM && (selectedGroup == null || selectedTable <= 0)) {
            MenuIcons.error(player);
        } else if (slot == SLOT_CONFIRM && player instanceof ServerPlayer sp) {
            UUID group = selectedGroup;
            int table = selectedTable;
            String error = host.seat(sp, group, table);
            if (error != null) {
                MenuIcons.error(player);
                sp.displayClientMessage(Component.literal(error).withStyle(ChatFormatting.RED), true);
                selectedTable = -1;
            } else {
                MenuIcons.confirm(player);
                sp.closeContainer();
                return true;
            }
        }
        return false;
    }

    /** Keeps the lists live while the menu is open (new arrivals, walk-outs, tables becoming clean). */
    @Override
    public void broadcastChanges() {
        if (++refreshCounter % 20 == 0) {
            refresh();
        }
        super.broadcastChanges();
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
