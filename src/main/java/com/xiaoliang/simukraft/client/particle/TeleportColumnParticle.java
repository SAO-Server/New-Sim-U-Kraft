package com.xiaoliang.simukraft.client.particle;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.xiaoliang.simukraft.Simukraft;
import com.xiaoliang.simukraft.init.ModParticles;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * NPC 传送时立在脚下的一道光柱，只绕竖直轴转向镜头。
 * 离开时迅速收窄并向上抽走；到达时从一条细线落下、展开，然后不均匀地碎散。
 */
public class TeleportColumnParticle extends TextureSheetParticle {
    private static final int DEPART_TICKS = 12;
    private static final int ARRIVE_TICKS = 18;
    /** 向镜头靠近的距离（格），让光柱罩在 NPC 身前，而不是被身体挡住。 */
    private static final double TOWARDS_CAMERA = 0.4D;
    private final SpriteSet sprites;
    private final boolean arriving;
    private final float height;

    protected TeleportColumnParticle(ClientLevel level, double x, double y, double z, boolean arriving, float height, SpriteSet sprites) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.arriving = arriving;
        this.height = height;
        this.lifetime = arriving ? ARRIVE_TICKS : DEPART_TICKS;
        this.hasPhysics = false;
        this.gravity = 0.0F;
        setSpriteFromAge(sprites);
    }

    @Override
    public void tick() {
        if (this.age++ >= this.lifetime) {
            remove();
            return;
        }
        setSpriteFromAge(this.sprites);
    }

    /** 半宽（格）；progress 为 0 到 1。 */
    static float halfWidth(boolean arriving, float progress) {
        float opened = 1.0F - (float) Math.pow(1.0F - Math.min(1.0F, progress / 0.3F), 3.0D);
        return arriving ? 0.08F + 0.58F * opened : 0.66F * (float) Math.pow(1.0F - progress, 1.6D) + 0.03F;
    }

    /** 光柱高度相对 NPC 身高的倍数。 */
    static float stretch(boolean arriving, float progress) {
        return arriving ? 1.25F + 1.35F * (float) Math.pow(1.0F - progress, 4.0D) : 1.25F + 1.5F * progress * progress;
    }

    @Override
    public void render(VertexConsumer out, Camera camera, float partial) {
        var eye = camera.getPosition();
        double x = this.x - eye.x;
        double y = this.y - eye.y;
        double z = this.z - eye.z;
        double distance = Math.sqrt(x * x + z * z);
        if (distance <= TOWARDS_CAMERA) {
            return;
        }
        double nearer = 1.0D - TOWARDS_CAMERA / distance;
        float progress = Mth.clamp((this.age + partial) / this.lifetime, 0.0F, 1.0F);
        double wide = halfWidth(this.arriving, progress);
        double tall = this.height * stretch(this.arriving, progress);
        // 粒子只画正面：这个方向保证正面总是朝着镜头。
        double sideX = z / distance * wide;
        double sideZ = -x / distance * wide;
        float alpha = Math.min(1.0F, (1.0F - progress) * 3.0F);
        corner(out, x * nearer - sideX, y, z * nearer - sideZ, getU0(), getV1(), alpha);
        corner(out, x * nearer - sideX, y + tall, z * nearer - sideZ, getU0(), getV0(), alpha);
        corner(out, x * nearer + sideX, y + tall, z * nearer + sideZ, getU1(), getV0(), alpha);
        corner(out, x * nearer + sideX, y, z * nearer + sideZ, getU1(), getV1(), alpha);
    }

    private void corner(VertexConsumer out, double x, double y, double z, float u, float v, float alpha) {
        out.vertex(x, y, z).uv(u, v).color(1.0F, 1.0F, 1.0F, alpha).uv2(LightTexture.FULL_BRIGHT).endVertex();
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Mod.EventBusSubscriber(modid = Simukraft.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class Registration {
        @SubscribeEvent
        public static void register(RegisterParticleProvidersEvent event) {
            event.registerSpriteSet(ModParticles.TELEPORT.get(), sprites -> (type, level, x, y, z, arriving, height, unused) ->
                    new TeleportColumnParticle(level, x, y, z, arriving > 0.0D, (float) Math.max(0.5D, height), sprites));
        }
    }
}
