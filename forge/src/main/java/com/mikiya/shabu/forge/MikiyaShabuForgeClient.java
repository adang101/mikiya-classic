package com.mikiya.shabu.forge;

import com.mikiya.shabu.MikiyaShabuClient;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/** Client-only part of the Forge/NeoForge entrypoint; only ever loaded on the physical client. */
final class MikiyaShabuForgeClient {
    private MikiyaShabuForgeClient() {
    }

    static void init(IEventBus modBus) {
        // Entity renderer registration must happen before the renderer registry event fires (mod constructor).
        MikiyaShabuClient.initEarly();
        // Render layers touch ItemBlockRenderTypes, which is not thread safe: do that on the main thread.
        modBus.addListener((FMLClientSetupEvent e) -> e.enqueueWork(MikiyaShabuClient::initRenderTypes));
    }
}
