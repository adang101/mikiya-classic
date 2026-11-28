package com.mikiya.shabu.client;

import com.mikiya.shabu.entity.CustomerVillager;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;

/** Renders a biome "type" skin plus a profession overlay, both picked deterministically from the entity UUID. */
public class ProfessionLayer extends RenderLayer<CustomerVillager, VillagerModel<CustomerVillager>> {
    private static final String[] TYPES = {"plains", "desert", "jungle", "savanna", "snow", "swamp", "taiga"};
    private static final String[] PROFESSIONS = {"armorer", "butcher", "cartographer", "cleric", "farmer", "fisherman",
            "fletcher", "leatherworker", "librarian", "mason", "nitwit", "shepherd", "toolsmith", "weaponsmith"};
    private static final ResourceLocation[] TYPE_TEXTURES = new ResourceLocation[TYPES.length];
    private static final ResourceLocation[] PROFESSION_TEXTURES = new ResourceLocation[PROFESSIONS.length];

    static {
        for (int i = 0; i < TYPES.length; i++) {
            TYPE_TEXTURES[i] = new ResourceLocation("textures/entity/villager/type/" + TYPES[i] + ".png");
        }
        for (int i = 0; i < PROFESSIONS.length; i++) {
            PROFESSION_TEXTURES[i] = new ResourceLocation("textures/entity/villager/profession/" + PROFESSIONS[i] + ".png");
        }
    }

    public ProfessionLayer(RenderLayerParent<CustomerVillager, VillagerModel<CustomerVillager>> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, CustomerVillager entity,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                       float netHeadYaw, float headPitch) {
        if (entity.isInvisible()) {
            return;
        }
        long h = entity.getUUID().getLeastSignificantBits() ^ (entity.getUUID().getMostSignificantBits() * 31L);
        int typeIdx = (int) Math.floorMod(h, (long) TYPES.length);
        int profIdx = (int) Math.floorMod(h >>> 8, (long) PROFESSIONS.length);
        renderColoredCutoutModel(getParentModel(), TYPE_TEXTURES[typeIdx], poseStack, buffer, packedLight, entity, 1.0F, 1.0F, 1.0F);
        renderColoredCutoutModel(getParentModel(), PROFESSION_TEXTURES[profIdx], poseStack, buffer, packedLight, entity, 1.0F, 1.0F, 1.0F);
    }
}
