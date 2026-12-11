package com.goetyapotheosis.client.render;

import com.goetyapotheosis.entity.AscensionHaloEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 浮空仪式物品：满亮度渲染 + 缓慢自转。
 * 物品由实体同步的 ItemStack 决定（晋升之环/维度意志/蛰针/碎片等）。
 */
@OnlyIn(Dist.CLIENT)
public class AscensionHaloRenderer extends EntityRenderer<AscensionHaloEntity> {

    public AscensionHaloRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0F;
    }

    @Override
    public void render(AscensionHaloEntity entity, float entityYaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        ItemStack stack = entity.getDisplayItem();
        if (stack.isEmpty()) {
            return;
        }
        int fullLight = 0xF000F0;
        float spin = (entity.tickCount + partialTicks) * 2.5F;

        poseStack.pushPose();
        poseStack.translate(0.0, 0.4, 0.0);
        // 可配置模型缩放（默认 1.5）× 相位缩放（汇聚/冲击时缩小）
        float scale = com.goetyapotheosis.config.ApotheosisConfig.FLOAT_MODEL_SCALE.get().floatValue() * entity.getRenderScale();
        poseStack.scale(scale, scale, scale);
        poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(spin));
        poseStack.mulPose(com.mojang.math.Axis.XP.rotationDegrees(25.0F));

        Minecraft.getInstance().getItemRenderer().renderStatic(
                stack,
                ItemDisplayContext.GROUND,
                fullLight,
                net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,
                poseStack,
                buffer,
                entity.level(),
                0
        );

        poseStack.scale(1.15F, 1.15F, 1.15F);
        Minecraft.getInstance().getItemRenderer().renderStatic(
                stack,
                ItemDisplayContext.GROUND,
                fullLight,
                net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,
                poseStack,
                buffer,
                entity.level(),
                0
        );

        poseStack.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(AscensionHaloEntity entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
