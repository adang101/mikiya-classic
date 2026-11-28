package com.mikiya.shabu.client;

import com.mikiya.shabu.entity.CustomerVillager;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.RenderLayerParent;

/** Will render the tiny "lost" marker on the villager's robe; currently renders nothing. */
public class LostMarkerLayer extends RenderLayer<CustomerVillager, VillagerModel<CustomerVillager>> {
    public LostMarkerLayer(RenderLayerParent<CustomerVillager, VillagerModel<CustomerVillager>> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, CustomerVillager entity,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                       float netHeadYaw, float headPitch) {
        // intentionally empty
    }
}
