package com.mikiya.shabu.forge;

import com.mikiya.shabu.MikiyaShabu;
import dev.architectury.platform.forge.EventBuses;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

@Mod(MikiyaShabu.MOD_ID)
public class MikiyaShabuForge {
    public MikiyaShabuForge() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        EventBuses.registerModEventBus(MikiyaShabu.MOD_ID, modBus);
        MikiyaShabu.init();
        if (FMLEnvironment.dist == Dist.CLIENT) {
            MikiyaShabuForgeClient.init(modBus);
        }
    }
}
