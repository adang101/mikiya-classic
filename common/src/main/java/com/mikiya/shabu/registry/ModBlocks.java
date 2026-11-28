package com.mikiya.shabu.registry;

import com.mikiya.shabu.MikiyaShabu;
import com.mikiya.shabu.block.BarBlock;
import com.mikiya.shabu.block.CounterBlock;
import com.mikiya.shabu.block.DishReturnBlock;
import com.mikiya.shabu.block.HostStandBlock;
import com.mikiya.shabu.block.PosTerminalBlock;
import com.mikiya.shabu.block.TrayRackBlock;
import com.mikiya.shabu.block.DirtyDishesBlock;
import com.mikiya.shabu.block.FoodStationBlock;
import com.mikiya.shabu.block.IronHotPotBlock;
import com.mikiya.shabu.block.MarkerBlock;
import com.mikiya.shabu.block.MessObstacleBlock;
import com.mikiya.shabu.block.RedSeatBlock;
import com.mikiya.shabu.block.ShabuTableBlock;
import com.mikiya.shabu.block.SpillBlock;
import com.mikiya.shabu.block.TimeClockBlock;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

public final class ModBlocks {
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(MikiyaShabu.MOD_ID, Registries.BLOCK);

    private static final List<RegistrySupplier<Block>> STATIONS = new ArrayList<>();
    private static final List<RegistrySupplier<Block>> ALL = new ArrayList<>();

    // ---- Building / decor (unbreakable) ----
    public static final RegistrySupplier<Block> SHABU_WALL = register("shabu_wall",
            () -> new Block(decor(MapColor.COLOR_BLACK, SoundType.DEEPSLATE_TILES)));
    public static final RegistrySupplier<Block> CHERRY_ACCENT = register("cherry_accent",
            () -> new Block(decor(MapColor.COLOR_PINK, SoundType.CHERRY_WOOD)));
    public static final RegistrySupplier<Block> GOLD_TRIM = register("gold_trim",
            () -> new Block(decor(MapColor.GOLD, SoundType.METAL)));
    public static final RegistrySupplier<Block> WHITE_TILE = register("white_tile",
            () -> new Block(decor(MapColor.SNOW, SoundType.STONE)));
    public static final RegistrySupplier<Block> RED_SEAT = register("red_seat",
            () -> new RedSeatBlock(decor(MapColor.COLOR_RED, SoundType.WOOL).noOcclusion()));
    public static final RegistrySupplier<Block> IRON_HOT_POT = register("iron_hot_pot",
            () -> new IronHotPotBlock(decor(MapColor.METAL, SoundType.METAL).noOcclusion()));

    // ---- Gameplay ----
    public static final RegistrySupplier<Block> SHABU_TABLE = register("shabu_table",
            () -> new ShabuTableBlock(decor(MapColor.WOOD, SoundType.WOOD)));

    public static final RegistrySupplier<Block> FOOD_STATION_SOUP = station("soup", ModItems.SOUP_REFILL);
    public static final RegistrySupplier<Block> FOOD_STATION_UTENSILS = station("utensils", ModItems.UTENSILS);
    public static final RegistrySupplier<Block> FOOD_STATION_VEGGIE_CRATE = station("veggie_crate", ModItems.VEGGIE_CRATE);
    public static final RegistrySupplier<Block> FOOD_STATION_DRINK_CRATE = station("drink_crate", ModItems.DRINK_CRATE);

    // v2 front of house
    public static final RegistrySupplier<Block> HOST_STAND = register("host_stand",
            () -> new HostStandBlock(decor(MapColor.COLOR_RED, SoundType.WOOD)));
    public static final RegistrySupplier<Block> POS_TERMINAL = register("pos_terminal",
            () -> new PosTerminalBlock(decor(MapColor.COLOR_GRAY, SoundType.METAL)));
    public static final RegistrySupplier<Block> PASS_COUNTER = register("pass_counter",
            () -> new CounterBlock(true, decor(MapColor.GOLD, SoundType.WOOD)));
    public static final RegistrySupplier<Block> SERVICE_COUNTER = register("service_counter",
            () -> new CounterBlock(false, decor(MapColor.COLOR_LIGHT_BLUE, SoundType.WOOD)));
    public static final RegistrySupplier<Block> DISH_RETURN = register("dish_return",
            () -> new DishReturnBlock(decor(MapColor.METAL, SoundType.METAL)));
    public static final RegistrySupplier<Block> TRAY_RACK = register("tray_rack",
            () -> new TrayRackBlock(decor(MapColor.WOOD, SoundType.WOOD)));
    public static final RegistrySupplier<Block> VEGGIE_BAR = register("veggie_bar",
            () -> new BarBlock(BarBlock.Kind.VEGGIE, decor(MapColor.PLANT, SoundType.WOOD)));
    public static final RegistrySupplier<Block> DRINK_BAR = register("drink_bar",
            () -> new BarBlock(BarBlock.Kind.DRINK, decor(MapColor.COLOR_LIGHT_BLUE, SoundType.WOOD)));

    public static final RegistrySupplier<Block> RESTROOM_MARKER = register("restroom_marker",
            () -> new MarkerBlock(decor(MapColor.COLOR_LIGHT_BLUE, SoundType.STONE).noOcclusion().noCollission()));
    public static final RegistrySupplier<Block> ENTRANCE_MARKER = register("entrance_marker",
            () -> new MarkerBlock(decor(MapColor.COLOR_GREEN, SoundType.STONE).noOcclusion().noCollission()));
    public static final RegistrySupplier<Block> BREAK_ROOM_MARKER = register("break_room_marker",
            () -> new MarkerBlock(decor(MapColor.COLOR_YELLOW, SoundType.STONE).noOcclusion().noCollission()));

    public static final RegistrySupplier<Block> TIME_CLOCK = register("time_clock",
            () -> new TimeClockBlock(decor(MapColor.COLOR_GRAY, SoundType.METAL).noOcclusion()));

    // ---- Mess blocks (breakable, drop nothing) ----
    public static final RegistrySupplier<Block> SPILL = register("spill",
            () -> new SpillBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BROWN)
                    .sound(SoundType.HONEY_BLOCK)
                    .friction(0.98F)
                    .instabreak()
                    .noOcclusion()
                    .pushReaction(PushReaction.DESTROY)));
    public static final RegistrySupplier<Block> MESS_OBSTACLE = register("mess_obstacle",
            () -> new MessObstacleBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .sound(SoundType.WOOD)
                    .strength(0.65F)
                    .noOcclusion()
                    .pushReaction(PushReaction.DESTROY)));
    public static final RegistrySupplier<Block> DIRTY_DISHES = register("dirty_dishes",
            () -> new DirtyDishesBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.SNOW)
                    .sound(SoundType.GLASS)
                    .strength(0.1F)
                    .noOcclusion()
                    .pushReaction(PushReaction.DESTROY)));

    private ModBlocks() {
    }

    /** Unbreakable-during-play decor properties. */
    private static BlockBehaviour.Properties decor(MapColor color, SoundType sound) {
        return BlockBehaviour.Properties.of().mapColor(color).sound(sound).strength(-1.0F, 3600000.0F);
    }

    private static RegistrySupplier<Block> register(String name, Supplier<Block> block) {
        RegistrySupplier<Block> supplier = BLOCKS.register(name, block);
        ModItems.ITEMS.register(name, () -> new BlockItem(supplier.get(), new Item.Properties()));
        ALL.add(supplier);
        return supplier;
    }

    private static RegistrySupplier<Block> station(String type, Supplier<Item> item) {
        RegistrySupplier<Block> supplier = register("food_station_" + type,
                () -> new FoodStationBlock(item, decor(MapColor.METAL, SoundType.METAL)));
        STATIONS.add(supplier);
        return supplier;
    }

    public static List<RegistrySupplier<Block>> stations() {
        return Collections.unmodifiableList(STATIONS);
    }

    public static List<RegistrySupplier<Block>> all() {
        return Collections.unmodifiableList(ALL);
    }
}
