package com.mikiya.shabu.item;

import com.mikiya.shabu.game.FoodMenu;
import com.mikiya.shabu.game.MenuTier;
import com.mikiya.shabu.game.SoupBase;
import com.mikiya.shabu.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Builders and readers for the NBT-tagged gameplay items (order slip, plated dish, dirty plate stack). */
public final class ServiceItems {
    public static final String TABLE = "table";
    public static final String FOOD = "item";
    public static final String PLATES = "plates";
    public static final String TIER = "tier";
    public static final String SOUP = "soup";

    private ServiceItems() {
    }

    private static ItemStack named(Item item, Component name) {
        ItemStack stack = new ItemStack(item);
        stack.setHoverName(name.copy().withStyle(s -> s.withItalic(false)));
        return stack;
    }

    /** A cooked dish for a table, e.g. "Table 7 · Beef". */
    public static ItemStack platedDish(int table, Item food) {
        ItemStack stack = named(ModItems.PLATED_DISH.get(),
                Component.literal("Table " + table + " · " + FoodMenu.shortName(food)).withStyle(ChatFormatting.AQUA));
        CompoundTag tag = stack.getOrCreateTag();
        tag.putInt(TABLE, table);
        tag.putString(FOOD, FoodMenu.idOf(food));
        return stack;
    }

    /** Printed when an order is taken: "Table 7 · Gold · Tom Yum". */
    public static ItemStack orderSlip(int table, MenuTier tier, SoupBase soup) {
        ItemStack stack = named(ModItems.ORDER_SLIP.get(),
                Component.literal("Table " + table + " · " + tier.displayName() + " · " + soup.displayName())
                        .withStyle(ChatFormatting.YELLOW));
        CompoundTag tag = stack.getOrCreateTag();
        tag.putInt(TABLE, table);
        tag.putString(TIER, tier.name());
        tag.putString(SOUP, soup.name());
        return stack;
    }

    /** A stack of dirty plates bussed from a table; {@code plates} plates return to the clean pool once washed. */
    public static ItemStack dirtyStack(int table, int plates) {
        ItemStack stack = named(ModItems.DIRTY_PLATE_STACK.get(),
                Component.literal("Dirty plates · Table " + table + " (" + plates + ")")
                        .withStyle(ChatFormatting.GRAY));
        CompoundTag tag = stack.getOrCreateTag();
        tag.putInt(TABLE, table);
        tag.putInt(PLATES, plates);
        return stack;
    }

    public static boolean isPlatedDish(ItemStack stack) {
        return stack.is(ModItems.PLATED_DISH.get());
    }

    public static boolean isDirtyStack(ItemStack stack) {
        return stack.is(ModItems.DIRTY_PLATE_STACK.get());
    }

    public static boolean isOrderSlip(ItemStack stack) {
        return stack.is(ModItems.ORDER_SLIP.get());
    }

    /** Plated dishes and dirty plate stacks: what the carry limit counts. */
    public static boolean isServiceItem(ItemStack stack) {
        return !stack.isEmpty() && (isPlatedDish(stack) || isDirtyStack(stack));
    }

    public static int table(ItemStack stack) {
        return stack.hasTag() ? stack.getTag().getInt(TABLE) : 0;
    }

    public static int plates(ItemStack stack) {
        return stack.hasTag() && stack.getTag().contains(PLATES) ? Math.max(1, stack.getTag().getInt(PLATES)) : 1;
    }

    /** The food id of a plated dish (null if missing or unknown). */
    @Nullable
    public static Item food(ItemStack stack) {
        if (!stack.hasTag() || !stack.getTag().contains(FOOD)) {
            return null;
        }
        return FoodMenu.byId(stack.getTag().getString(FOOD));
    }
}
