package com.mikiya.shabu.registry;

import com.mikiya.shabu.MikiyaShabu;
import com.mikiya.shabu.item.MopItem;
import com.mikiya.shabu.item.RestaurantDeedItem;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;

public final class ModItems {
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(MikiyaShabu.MOD_ID, Registries.ITEM);

    // Deliverable food (stack to 4)
    public static final RegistrySupplier<Item> RAW_BEEF_PLATE = food("raw_beef_plate");
    public static final RegistrySupplier<Item> RAW_PORK_PLATE = food("raw_pork_plate");
    public static final RegistrySupplier<Item> RAW_CHICKEN_PLATE = food("raw_chicken_plate");
    public static final RegistrySupplier<Item> SEAFOOD_PLATE = food("seafood_plate");
    public static final RegistrySupplier<Item> FRIED_BUNS = food("fried_buns");
    public static final RegistrySupplier<Item> SUSHI_PLATE = food("sushi_plate");
    public static final RegistrySupplier<Item> SOUP_REFILL = food("soup_refill");
    public static final RegistrySupplier<Item> UTENSILS = food("utensils");
    public static final RegistrySupplier<Item> BIRTHDAY_CAKE = food("birthday_cake");

    // Restock crates
    public static final RegistrySupplier<Item> VEGGIE_CRATE = food("veggie_crate");
    public static final RegistrySupplier<Item> DRINK_CRATE = food("drink_crate");

    // v2 service items (never stack: the carry limit counts stacks)
    public static final RegistrySupplier<Item> ORDER_SLIP = single("order_slip");
    public static final RegistrySupplier<Item> PLATED_DISH = single("plated_dish");
    public static final RegistrySupplier<Item> DIRTY_PLATE_STACK = single("dirty_plate_stack");
    public static final RegistrySupplier<Item> SERVING_TRAY = single("serving_tray");
    // Tools
    public static final RegistrySupplier<Item> MOP = ITEMS.register("mop",
            () -> new MopItem(new Item.Properties().stacksTo(1)));
    public static final RegistrySupplier<Item> RESTAURANT_DEED = ITEMS.register("restaurant_deed",
            () -> new RestaurantDeedItem(new Item.Properties().stacksTo(1)));

    private ModItems() {
    }

    private static RegistrySupplier<Item> single(String name) {
        return ITEMS.register(name, () -> new Item(new Item.Properties().stacksTo(1)));
    }

    private static RegistrySupplier<Item> food(String name) {
        return ITEMS.register(name, () -> new Item(new Item.Properties().stacksTo(4)));
    }
}
