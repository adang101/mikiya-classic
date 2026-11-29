package com.mikiya.shabu;

import com.mikiya.shabu.command.ShabuCommand;
import com.mikiya.shabu.entity.CustomerVillager;
import com.mikiya.shabu.registry.ModBlockEntities;
import com.mikiya.shabu.registry.ModBlocks;
import com.mikiya.shabu.registry.ModCreativeTab;
import com.mikiya.shabu.registry.ModEntities;
import com.mikiya.shabu.registry.ModItems;
import dev.architectury.event.events.common.CommandRegistrationEvent;
import dev.architectury.registry.level.entity.EntityAttributeRegistry;

/** Common (loader independent) entry point. Platform modules only call {@link #init()}. */
public final class MikiyaShabu {
    public static final String MOD_ID = "mikiya";

    private MikiyaShabu() {
    }

    public static void init() {

        ModBlocks.BLOCKS.register();
        ModItems.ITEMS.register();
        ModBlockEntities.BLOCK_ENTITIES.register();
        ModEntities.ENTITIES.register();
        ModCreativeTab.TABS.register();
        com.mikiya.shabu.registry.ModSounds.SOUNDS.register();

        EntityAttributeRegistry.register(ModEntities.CUSTOMER_VILLAGER, CustomerVillager::createAttributes);
        EntityAttributeRegistry.register(ModEntities.CHEF_VILLAGER, com.mikiya.shabu.entity.ChefVillager::createAttributes);
        com.mikiya.shabu.net.ShabuNetwork.init();

        com.mikiya.shabu.entity.CustomerEvents.init();
        com.mikiya.shabu.game.GameEvents.init();
        CommandRegistrationEvent.EVENT.register(ShabuCommand::register);
    }
}
