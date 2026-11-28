package com.mikiya.shabu.client;

import com.mikiya.shabu.block.entity.CounterBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Shows the item resting on a pass counter / service counter, lying flat on the top face. */
public class CounterRenderer implements BlockEntityRenderer<CounterBlockEntity> {
    public CounterRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(CounterBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        ItemStack stack = be.item();
        if (stack.isEmpty() || be.getLevel() == null) {
            return;
        }
        pose.pushPose();
        pose.translate(0.5, 1.04, 0.5);
        pose.mulPose(Axis.XP.rotationDegrees(90.0F));
        pose.scale(0.9F, 0.9F, 0.9F);
        int lit = LightTexture.pack(
                be.getLevel().getBrightness(net.minecraft.world.level.LightLayer.BLOCK, be.getBlockPos().above()),
                be.getLevel().getBrightness(net.minecraft.world.level.LightLayer.SKY, be.getBlockPos().above()));
        Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.GROUND, lit,
                OverlayTexture.NO_OVERLAY, pose, buffers, be.getLevel(), (int) be.getBlockPos().asLong());
        pose.popPose();
    }
}
