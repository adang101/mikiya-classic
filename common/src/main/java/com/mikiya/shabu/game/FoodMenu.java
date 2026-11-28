package com.mikiya.shabu.game;

import com.mikiya.shabu.registry.ModItems;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.Item;

/** Which food items each menu tier can request. */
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

    public static boolean isFood(Item item) {
        return itemsFor(MenuTier.DIAMOND).contains(item);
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
        }
        return item.getDescription().getString();
    }
}
