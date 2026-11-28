package com.mikiya.shabu;

import com.mikiya.shabu.client.CounterRenderer;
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

    /** Everything at once (Fabric's client initializer runs on the main thread, early enough). */
    public static void init() {
        initEarly();
        initRenderTypes();
    }

    /** Entity renderers: must run before the renderer registration event (Forge: mod constructor). */
    public static void initEarly() {
        EntityRendererRegistry.register(ModEntities.CUSTOMER_VILLAGER, CustomerRenderer::new);
        EntityRendererRegistry.register(ModEntities.SEAT, NoopRenderer::new);
        EntityRendererRegistry.register(ModEntities.CHEF_VILLAGER, com.mikiya.shabu.client.ChefRenderer::new);
        com.mikiya.shabu.client.hud.ShabuHud.init();
    }

    /** Block render layers; on Forge this runs from enqueueWork on the main thread. */
    public static void initRenderTypes() {
        // Block entity types are only registered after mod construction, so this can't run in initEarly on Forge.
        dev.architectury.registry.client.rendering.BlockEntityRendererRegistry.register(
                com.mikiya.shabu.registry.ModBlockEntities.COUNTER.get(), CounterRenderer::new);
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
