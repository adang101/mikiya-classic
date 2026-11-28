package com.mikiya.shabu.client;

import com.mikiya.shabu.entity.CustomerVillager;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;

/** Renders customers with the vanilla villager model and a vanilla skin picked per entity. */
public class CustomerRenderer extends MobRenderer<CustomerVillager, VillagerModel<CustomerVillager>> {
    private static final ResourceLocation[] TEXTURES = {
            new ResourceLocation("textures/entity/villager/villager.png"),
            new ResourceLocation("textures/entity/wandering_trader.png")
    };

    public CustomerRenderer(EntityRendererProvider.Context context) {
        super(context, new VillagerModel<>(context.bakeLayer(ModelLayers.VILLAGER)), 0.5F);
        addLayer(new LostMarkerLayer(this));
    }

    @Override
    public ResourceLocation getTextureLocation(CustomerVillager entity) {
        int idx = (entity.getUUID().hashCode() & Integer.MAX_VALUE) % TEXTURES.length;
        return TEXTURES[idx];
    }
}
