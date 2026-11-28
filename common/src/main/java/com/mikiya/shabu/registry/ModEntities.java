package com.mikiya.shabu.registry;

import com.mikiya.shabu.MikiyaShabu;
import com.mikiya.shabu.entity.CustomerVillager;
import com.mikiya.shabu.entity.SeatEntity;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(MikiyaShabu.MOD_ID, Registries.ENTITY_TYPE);

    public static final RegistrySupplier<EntityType<CustomerVillager>> CUSTOMER_VILLAGER = ENTITIES.register("customer_villager",
            () -> EntityType.Builder.of(CustomerVillager::new, MobCategory.MISC)
                    .sized(0.6F, 1.95F)
                    .clientTrackingRange(10)
                    .build("customer_villager"));

    public static final RegistrySupplier<EntityType<com.mikiya.shabu.entity.ChefVillager>> CHEF_VILLAGER = ENTITIES.register("chef_villager",
            () -> EntityType.Builder.of(com.mikiya.shabu.entity.ChefVillager::new, MobCategory.MISC)
                    .sized(0.6F, 1.95F)
                    .clientTrackingRange(10)
                    .build("chef_villager"));

    public static final RegistrySupplier<EntityType<SeatEntity>> SEAT = ENTITIES.register("seat",
            () -> EntityType.Builder.<SeatEntity>of(SeatEntity::new, MobCategory.MISC)
                    .sized(0.01F, 0.01F)
                    .noSummon()
                    .fireImmune()
                    .clientTrackingRange(10)
                    .build("seat"));

    private ModEntities() {
    }
}
