package com.mikiya.shabu.forge;

import com.mikiya.shabu.MikiyaShabu;
import com.mikiya.shabu.MikiyaShabuClient;
import dev.architectury.platform.forge.EventBuses;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(MikiyaShabu.MOD_ID)
public class MikiyaShabuForge {
    public MikiyaShabuForge() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        EventBuses.registerModEventBus(MikiyaShabu.MOD_ID, modBus);
        MikiyaShabu.init();
        modBus.addListener(MikiyaShabuForge::clientSetup);
    }

    private static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(MikiyaShabuClient::init);
    }
}
