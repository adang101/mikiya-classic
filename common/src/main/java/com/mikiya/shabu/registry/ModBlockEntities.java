package com.mikiya.shabu.registry;

import com.mikiya.shabu.MikiyaShabu;
import com.mikiya.shabu.block.entity.BarBlockEntity;
import com.mikiya.shabu.block.entity.CounterBlockEntity;
import com.mikiya.shabu.block.entity.HotPotBlockEntity;
import com.mikiya.shabu.block.entity.StationBlockEntity;
import com.mikiya.shabu.block.entity.TableBlockEntity;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(MikiyaShabu.MOD_ID, Registries.BLOCK_ENTITY_TYPE);

    public static final RegistrySupplier<BlockEntityType<HotPotBlockEntity>> HOT_POT = BLOCK_ENTITIES.register("hot_pot",
            () -> BlockEntityType.Builder.of(HotPotBlockEntity::new, ModBlocks.IRON_HOT_POT.get()).build(null));

    public static final RegistrySupplier<BlockEntityType<TableBlockEntity>> TABLE = BLOCK_ENTITIES.register("table",
            () -> BlockEntityType.Builder.of(TableBlockEntity::new, ModBlocks.SHABU_TABLE.get()).build(null));

    public static final RegistrySupplier<BlockEntityType<StationBlockEntity>> STATION = BLOCK_ENTITIES.register("station",
            () -> BlockEntityType.Builder.of(StationBlockEntity::new,
                    ModBlocks.stations().stream().map(RegistrySupplier::get).toArray(Block[]::new)).build(null));

    public static final RegistrySupplier<BlockEntityType<BarBlockEntity>> BAR = BLOCK_ENTITIES.register("bar",
            () -> BlockEntityType.Builder.of(BarBlockEntity::new,
                    ModBlocks.VEGGIE_BAR.get(), ModBlocks.DRINK_BAR.get()).build(null));

    public static final RegistrySupplier<BlockEntityType<CounterBlockEntity>> COUNTER = BLOCK_ENTITIES.register("counter",
            () -> BlockEntityType.Builder.of(CounterBlockEntity::new,
                    ModBlocks.PASS_COUNTER.get(), ModBlocks.SERVICE_COUNTER.get()).build(null));

    private ModBlockEntities() {
    }
}
