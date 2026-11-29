package com.mikiya.shabu.game;

import com.mikiya.shabu.registry.ModItems;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import org.jetbrains.annotations.Nullable;

/**
 * Which food items each menu tier can request, and the "food id" catalogue. Kitchen-made food is cooked by the NPC
 * kitchen and reaches the players as a {@code plated_dish} tagged with the food id; self-serve items (soup refill,
 * utensils) are taken from the side station and delivered as the bare item.
 */
public final class FoodMenu {
    private FoodMenu() {
    }

    public static List<Item> itemsFor(MenuTier tier) {
        List<Item> items = new ArrayList<>();
        items.add(ModItems.RAW_PORK_PLATE.get());
        items.add(ModItems.RAW_CHICKEN_PLATE.get());
        items.add(ModItems.FRIED_BUNS.get());
        items.add(ModItems.SOUP_REFILL.get());
        items.add(ModItems.UTENSILS.get());
        if (tier != MenuTier.SILVER) {
            items.add(ModItems.RAW_BEEF_PLATE.get());
            items.add(ModItems.SEAFOOD_PLATE.get());
        }
        if (tier == MenuTier.DIAMOND) {
            items.add(ModItems.SUSHI_PLATE.get());
        }
        return items;
    }

    /** True for every item of the food catalogue (including the birthday cake). */
    public static boolean isFood(Item item) {
        return itemsFor(MenuTier.DIAMOND).contains(item) || item == ModItems.BIRTHDAY_CAKE.get();
    }

    /** Items taken from the side station that are delivered as the bare item. */
    public static boolean isSelfServe(Item item) {
        return item == ModItems.SOUP_REFILL.get() || item == ModItems.UTENSILS.get();
    }

    /** Items the NPC kitchen cooks (delivered inside a plated dish). */
    public static boolean isKitchenMade(Item item) {
        return isFood(item) && !isSelfServe(item);
    }

    /** Cook time of one dish in ticks (0 for self-serve items). */
    public static int cookTicks(Item item) {
        if (item == ModItems.RAW_PORK_PLATE.get()) {
            return GameTuning.COOK_TICKS_PORK;
        } else if (item == ModItems.RAW_CHICKEN_PLATE.get()) {
            return GameTuning.COOK_TICKS_CHICKEN;
        } else if (item == ModItems.FRIED_BUNS.get()) {
            return GameTuning.COOK_TICKS_BUNS;
        } else if (item == ModItems.RAW_BEEF_PLATE.get()) {
            return GameTuning.COOK_TICKS_BEEF;
        } else if (item == ModItems.SEAFOOD_PLATE.get()) {
            return GameTuning.COOK_TICKS_SEAFOOD;
        } else if (item == ModItems.SUSHI_PLATE.get()) {
            return GameTuning.COOK_TICKS_SUSHI;
        } else if (item == ModItems.BIRTHDAY_CAKE.get()) {
            return GameTuning.COOK_TICKS_CAKE;
        }
        return 0;
    }

    /** Registry id of a food item, e.g. {@code mikiya:raw_beef_plate}. */
    public static String idOf(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    /** Inverse of {@link #idOf}; null when the id is unknown or not in the catalogue. */
    @Nullable
    public static Item byId(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null || !BuiltInRegistries.ITEM.containsKey(rl)) {
            return null;
        }
        Item item = BuiltInRegistries.ITEM.get(rl);
        return isFood(item) ? item : null;
    }

    public static String shortName(Item item) {
        if (item == ModItems.RAW_PORK_PLATE.get()) {
            return "Pork";
        } else if (item == ModItems.RAW_CHICKEN_PLATE.get()) {
            return "Chicken";
        } else if (item == ModItems.FRIED_BUNS.get()) {
            return "Fried Buns";
        } else if (item == ModItems.SOUP_REFILL.get()) {
            return "Soup Refill";
        } else if (item == ModItems.UTENSILS.get()) {
            return "Utensils";
        } else if (item == ModItems.RAW_BEEF_PLATE.get()) {
            return "Beef";
        } else if (item == ModItems.SEAFOOD_PLATE.get()) {
            return "Seafood";
        } else if (item == ModItems.SUSHI_PLATE.get()) {
            return "Sushi";
        } else if (item == ModItems.BIRTHDAY_CAKE.get()) {
            return "Birthday Cake";
        }
        return item.getDescription().getString();
    }
}
