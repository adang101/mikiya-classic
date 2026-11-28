package com.mikiya.shabu;

import com.mikiya.shabu.client.CustomerRenderer;
import com.mikiya.shabu.registry.ModBlocks;
import com.mikiya.shabu.registry.ModEntities;
import dev.architectury.registry.client.level.entity.EntityRendererRegistry;
import dev.architectury.registry.client.rendering.RenderTypeRegistry;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.NoopRenderer;

/** Client-only initialisation (entity renderers, render layers). */
public final class MikiyaShabuClient {
    private MikiyaShabuClient() {
    }

    public static void init() {
        EntityRendererRegistry.register(ModEntities.CUSTOMER_VILLAGER, CustomerRenderer::new);
        EntityRendererRegistry.register(ModEntities.SEAT, NoopRenderer::new);

        RenderTypeRegistry.register(RenderType.translucent(), ModBlocks.SPILL.get());
        RenderTypeRegistry.register(RenderType.cutout(),
                ModBlocks.DIRTY_DISHES.get(),
                ModBlocks.RESTROOM_MARKER.get(),
                ModBlocks.ENTRANCE_MARKER.get(),
                ModBlocks.BREAK_ROOM_MARKER.get(),
                ModBlocks.MESS_OBSTACLE.get(),
                ModBlocks.IRON_HOT_POT.get());
    }
}
