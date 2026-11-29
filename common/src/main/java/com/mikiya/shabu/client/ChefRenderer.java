package com.mikiya.shabu.client;

import com.mikiya.shabu.MikiyaShabu;
import com.mikiya.shabu.entity.ChefVillager;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;

/** Vanilla villager model with a white chef coat and hat band overlay. */
public class ChefRenderer extends MobRenderer<ChefVillager, VillagerModel<ChefVillager>> {
    private static final ResourceLocation BASE = new ResourceLocation("textures/entity/villager/villager.png");
    private static final ResourceLocation OVERLAY = new ResourceLocation(MikiyaShabu.MOD_ID, "textures/entity/chef_overlay.png");

    public ChefRenderer(EntityRendererProvider.Context context) {
        super(context, new VillagerModel<>(context.bakeLayer(ModelLayers.VILLAGER)), 0.5F);
        addLayer(new RenderLayer<>(this) {
            @Override
            public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, ChefVillager entity,
                               float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                               float netHeadYaw, float headPitch) {
                if (!entity.isInvisible() && !entity.isInspector()) {
                    renderColoredCutoutModel(getParentModel(), OVERLAY, poseStack, buffer, packedLight, entity, 1F, 1F, 1F);
                }
            }
        });
    }

    @Override
    public ResourceLocation getTextureLocation(ChefVillager entity) {
        return BASE;
    }
}
