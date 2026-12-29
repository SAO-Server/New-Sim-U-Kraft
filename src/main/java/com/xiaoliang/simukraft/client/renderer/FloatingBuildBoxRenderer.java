package com.xiaoliang.simukraft.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.xiaoliang.simukraft.Simukraft;
import com.xiaoliang.simukraft.client.model.FloatingBuildBoxModel;
import com.xiaoliang.simukraft.entity.FloatingBuildBoxEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

@SuppressWarnings("null")
public class FloatingBuildBoxRenderer extends EntityRenderer<FloatingBuildBoxEntity> {
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(Simukraft.MOD_ID, "textures/entity/floating_build_box.png");

    private final FloatingBuildBoxModel model;

    public FloatingBuildBoxRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.model = new FloatingBuildBoxModel(context.bakeLayer(com.xiaoliang.simukraft.client.ModModelLayers.FLOATING_BUILD_BOX));
    }

    @Override
    public ResourceLocation getTextureLocation(FloatingBuildBoxEntity entity) {
        return TEXTURE;
    }

    @Override
    public void render(FloatingBuildBoxEntity entity, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        float scale = 0.5F;
        float ageInTicks = entity.tickCount + partialTicks;

        poseStack.pushPose();
        poseStack.scale(scale, scale, scale);

        // Drive smooth bobbing, Y-axis rotation, core precession, and orbiting stabilizer ring in the model
        this.model.setupAnim(entity, 0.0F, 0.0F, ageInTicks, entityYaw, 0.0F);

        VertexConsumer vertexconsumer = buffer.getBuffer(this.model.renderType(this.getTextureLocation(entity)));
        this.model.renderToBuffer(poseStack, vertexconsumer, packedLight, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F, 1.0F);

        poseStack.popPose();
    }
}
