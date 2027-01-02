package com.xiaoliang.simukraft.client.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.xiaoliang.simukraft.entity.FloatingBuildBoxEntity;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

import javax.annotation.Nonnull;

/**
 * Multi-part holographic construction frame model for {@link FloatingBuildBoxEntity}.
 *
 * <p>Parts (64x64 atlas):
 * <ul>
 *   <li>{@code root}: drives smooth vertical bobbing and slow Y-axis rotation.</li>
 *   <li>{@code core}: recessed 10x10x10 glowing blueprint core cube with subtle counter-precession.</li>
 *   <li>{@code frame}: 8 non-overlapping 3-axis sculpted corner brackets framing a 16x16x16 envelope
 *       plus top/bottom holographic emitter crowns.</li>
 *   <li>{@code stabilizer_ring}: counter-orbiting equatorial ring with 4 corner energy nodes
 *       and 4 cardinal stabilizer fins.</li>
 * </ul>
 */
@SuppressWarnings("null")
public class FloatingBuildBoxModel extends EntityModel<FloatingBuildBoxEntity> {
    public static final int TEXTURE_WIDTH = 64;
    public static final int TEXTURE_HEIGHT = 64;
    public static final String ROOT_PART = "root";
    public static final String CORE_PART = "core";
    public static final String FRAME_PART = "frame";
    public static final String STABILIZER_RING_PART = "stabilizer_ring";

    private final ModelPart root;
    private final ModelPart core;
    private final ModelPart frame;
    private final ModelPart stabilizerRing;

    public FloatingBuildBoxModel(ModelPart modelRoot) {
        this.root = modelRoot.getChild(ROOT_PART);
        this.core = this.root.getChild(CORE_PART);
        this.frame = this.root.getChild(FRAME_PART);
        this.stabilizerRing = this.root.getChild(STABILIZER_RING_PART);
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();

        PartDefinition root = partdefinition.addOrReplaceChild(
                ROOT_PART,
                CubeListBuilder.create(),
                PartPose.ZERO
        );

        // Recessed glowing construction blueprint core (10x10x10) -> UV [0..40, 0..20)
        root.addOrReplaceChild(
                CORE_PART,
                CubeListBuilder.create()
                        .texOffs(0, 0)
                        .addBox(-5.0F, -5.0F, -5.0F, 10.0F, 10.0F, 10.0F),
                PartPose.ZERO
        );

        // 8 sculpted 3-axis corner bracket frames spanning [-8, +8] without overlap + top/bottom emitter crowns
        CubeListBuilder frameBuilder = CubeListBuilder.create();
        int[] signs = {-1, 1};
        for (int sx : signs) {
            for (int sy : signs) {
                for (int sz : signs) {
                    float xArm = sx < 0 ? -8.0F : 3.0F;
                    float xCorner = sx < 0 ? -8.0F : 6.0F;
                    float yCorner = sy < 0 ? -8.0F : 6.0F;
                    float yArm = sy < 0 ? -6.0F : 3.0F;
                    float zCorner = sz < 0 ? -8.0F : 6.0F;
                    float zArm = sz < 0 ? -6.0F : 3.0F;

                    // X-arm (5x2x2, includes corner vertex) -> UV [0..14, 22..26)
                    frameBuilder.texOffs(0, 22)
                            .addBox(xArm, yCorner, zCorner, 5.0F, 2.0F, 2.0F);
                    // Y-arm (2x3x2, flush against X-arm) -> UV [16..24, 22..27)
                    frameBuilder.texOffs(16, 22)
                            .addBox(xCorner, yArm, zCorner, 2.0F, 3.0F, 2.0F);
                    // Z-arm (2x2x3, flush against X-arm) -> UV [26..36, 22..26)
                    frameBuilder.texOffs(26, 22)
                            .addBox(xCorner, yCorner, zArm, 2.0F, 2.0F, 3.0F);
                }
            }
        }
        // Top and bottom holographic emitter crowns (6x1x6) -> UV [40..64, 0..7)
        frameBuilder.texOffs(40, 0)
                .addBox(-3.0F, -9.0F, -3.0F, 6.0F, 1.0F, 6.0F)
                .addBox(-3.0F, 8.0F, -3.0F, 6.0F, 1.0F, 6.0F);

        root.addOrReplaceChild(FRAME_PART, frameBuilder, PartPose.ZERO);

        // Orbiting equatorial stabilizer ring + 4 glowing corner nodes + 4 cardinal stabilizer fins
        CubeListBuilder ringBuilder = CubeListBuilder.create();
        // North & South ring rails (18x2x2) -> UV [0..40, 30..34)
        ringBuilder.texOffs(0, 30)
                .addBox(-9.0F, -1.0F, -11.0F, 18.0F, 2.0F, 2.0F)
                .addBox(-9.0F, -1.0F, 9.0F, 18.0F, 2.0F, 2.0F);
        // West & East ring rails (2x2x18) -> UV [0..40, 36..56)
        ringBuilder.texOffs(0, 36)
                .addBox(-11.0F, -1.0F, -9.0F, 2.0F, 2.0F, 18.0F)
                .addBox(9.0F, -1.0F, -9.0F, 2.0F, 2.0F, 18.0F);
        // 4 corner energy nodes (2x2x2) -> UV [42..50, 22..26)
        ringBuilder.texOffs(42, 22)
                .addBox(-11.0F, -1.0F, -11.0F, 2.0F, 2.0F, 2.0F)
                .addBox(9.0F, -1.0F, -11.0F, 2.0F, 2.0F, 2.0F)
                .addBox(-11.0F, -1.0F, 9.0F, 2.0F, 2.0F, 2.0F)
                .addBox(9.0F, -1.0F, 9.0F, 2.0F, 2.0F, 2.0F);
        // North & South cardinal stabilizer fins (4x4x2) -> UV [42..54, 28..34)
        ringBuilder.texOffs(42, 28)
                .addBox(-2.0F, -2.0F, -13.0F, 4.0F, 4.0F, 2.0F)
                .addBox(-2.0F, -2.0F, 11.0F, 4.0F, 4.0F, 2.0F);
        // West & East cardinal stabilizer fins (2x4x4) -> UV [42..54, 36..44)
        ringBuilder.texOffs(42, 36)
                .addBox(-13.0F, -2.0F, -2.0F, 2.0F, 4.0F, 4.0F)
                .addBox(11.0F, -2.0F, -2.0F, 2.0F, 4.0F, 4.0F);

        root.addOrReplaceChild(STABILIZER_RING_PART, ringBuilder, PartPose.ZERO);

        return LayerDefinition.create(meshdefinition, TEXTURE_WIDTH, TEXTURE_HEIGHT);
    }

    @Override
    public void setupAnim(@Nonnull FloatingBuildBoxEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
        // Smooth sinusoidal vertical bobbing & slow steady Y-axis rotation on the outer frame
        this.root.y = Mth.sin(ageInTicks * 0.1F) * 1.6F;
        this.root.yRot = ageInTicks * 0.035F;

        // Subtle counter-rotation & harmonic precession on the recessed glowing blueprint core
        this.core.yRot = -ageInTicks * 0.025F;
        this.core.xRot = Mth.sin(ageInTicks * 0.06F) * 0.12F;
        this.core.zRot = Mth.cos(ageInTicks * 0.06F) * 0.12F;

        // Counter-orbiting stabilizer ring with gentle gyroscopic tilt
        this.stabilizerRing.yRot = -ageInTicks * 0.075F;
        this.stabilizerRing.xRot = Mth.sin(ageInTicks * 0.045F) * 0.18F;
        this.stabilizerRing.zRot = Mth.cos(ageInTicks * 0.045F) * 0.18F;
    }

    @Override
    public void renderToBuffer(@Nonnull PoseStack poseStack, @Nonnull VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        this.root.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
    }

    ModelPart getRootPart() {
        return this.root;
    }

    ModelPart getCorePart() {
        return this.core;
    }

    ModelPart getFramePart() {
        return this.frame;
    }

    ModelPart getStabilizerRingPart() {
        return this.stabilizerRing;
    }
}
