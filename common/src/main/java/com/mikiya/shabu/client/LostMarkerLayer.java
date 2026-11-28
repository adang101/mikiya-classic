package com.mikiya.shabu.client;

import com.mikiya.shabu.entity.CustomerVillager;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** Renders a tiny (1/16 block) bright cube on the back of the robe near the belt while the customer is lost. */
public class LostMarkerLayer extends RenderLayer<CustomerVillager, VillagerModel<CustomerVillager>> {
    private static final ResourceLocation WHITE = new ResourceLocation("textures/misc/white.png");

    public LostMarkerLayer(RenderLayerParent<CustomerVillager, VillagerModel<CustomerVillager>> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, CustomerVillager entity,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                       float netHeadYaw, float headPitch) {
        if (!entity.isLost() || entity.isInvisible()) {
            return;
        }
        poseStack.pushPose();
        // model-space pixels: follow the body part, then convert pixels to blocks
        getParentModel().root().getChild("body").translateAndRotate(poseStack);
        VertexConsumer vc = buffer.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        // back of the robe is +Z (model space), the belt sits about 9 px below the shoulders
        float s = 1.0F / 16.0F;
        cube(poseStack, vc, -0.5F * s, 9.0F * s, 3.6F * s, 0.5F * s, 10.0F * s, 4.6F * s);
        poseStack.popPose();
    }

    private static void cube(PoseStack ps, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1) {
        PoseStack.Pose pose = ps.last();
        Matrix4f m = pose.pose();
        Matrix3f n = pose.normal();
        int light = LightTexture.FULL_BRIGHT;
        // bright cyan
        int r = 0;
        int g = 255;
        int b = 255;
        face(vc, m, n, light, r, g, b, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1);
        face(vc, m, n, light, r, g, b, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0, 0, -1);
        face(vc, m, n, light, r, g, b, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0);
        face(vc, m, n, light, r, g, b, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1, 0, 0);
        face(vc, m, n, light, r, g, b, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, 0, 1, 0);
        face(vc, m, n, light, r, g, b, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, 0, -1, 0);
    }

    private static void face(VertexConsumer vc, Matrix4f m, Matrix3f n, int light, int r, int g, int b,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz,
                             float nx, float ny, float nz) {
        vertex(vc, m, n, light, r, g, b, ax, ay, az, 0, 1, nx, ny, nz);
        vertex(vc, m, n, light, r, g, b, bx, by, bz, 1, 1, nx, ny, nz);
        vertex(vc, m, n, light, r, g, b, cx, cy, cz, 1, 0, nx, ny, nz);
        vertex(vc, m, n, light, r, g, b, dx, dy, dz, 0, 0, nx, ny, nz);
    }

    private static void vertex(VertexConsumer vc, Matrix4f m, Matrix3f n, int light, int r, int g, int b,
                               float x, float y, float z, float u, float v, float nx, float ny, float nz) {
        vc.vertex(m, x, y, z).color(r, g, b, 255).uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light).normal(n, nx, ny, nz).endVertex();
    }
}
