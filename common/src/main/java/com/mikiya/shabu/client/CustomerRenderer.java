package com.mikiya.shabu.client;

import com.mikiya.shabu.entity.CustomerVillager;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;

/** Renders customers with the vanilla villager model: base skin + random type/profession overlay. */
public class CustomerRenderer extends MobRenderer<CustomerVillager, VillagerModel<CustomerVillager>> {
    private static final ResourceLocation BASE = new ResourceLocation("textures/entity/villager/villager.png");

    public CustomerRenderer(EntityRendererProvider.Context context) {
        super(context, new VillagerModel<>(context.bakeLayer(ModelLayers.VILLAGER)), 0.5F);
        addLayer(new ProfessionLayer(this));
        addLayer(new LostMarkerLayer(this));
    }

    @Override
    public ResourceLocation getTextureLocation(CustomerVillager entity) {
        return BASE;
    }
}
