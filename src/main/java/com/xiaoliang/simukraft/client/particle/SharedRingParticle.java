package com.xiaoliang.simukraft.client.particle;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** 一群人一起到达时共用的地面光环：从人群中间推开，越过最外面的人后散去。贴着地面起伏，不会悬空或埋进土里。 */
public class SharedRingParticle extends Particle {
    /** 画多久（tick）；人群里最晚的人在这期间都已经开始出现。 */
    public static final int TICKS = 20;
    private static final int PARTS = 72;
    /** 地面与人群脚下相差超过这么多格，就不再跟着起伏。 */
    private static final double STEP = 1.25D;

    private final double radius;
    private final float turn;

    protected SharedRingParticle(ClientLevel level, Vec3 at, double radius) {
        super(level, at.x, at.y, at.z);
        this.radius = radius;
        this.turn = this.random.nextFloat() * Mth.TWO_PI;
        this.lifetime = TICKS;
        this.hasPhysics = false;
        this.gravity = 0.0F;
    }

    public static void spawn(Minecraft mc, Vec3 at, double radius) {
        if (mc.level != null) {
            mc.particleEngine.add(new SharedRingParticle(mc.level, at, radius));
        }
    }

    @Override
    public void tick() {
        if (this.age++ >= this.lifetime) {
            remove();
        }
    }

    @Override
    public boolean shouldCull() {
        return false;
    }

    @Override
    public void render(VertexConsumer out, Camera camera, float partial) {
        Vec3 eye = camera.getPosition();
        float ticks = Math.min(this.age + partial, this.lifetime);
        float t = ticks / TICKS;
        // 大光环会推到镜头跟前，所以比单人的细，也淡一些，不抢在人前面。
        float alpha = 0.8F * Math.min(1.0F, ticks / 1.5F) * (float) Math.pow(1.0F - t, 0.9D);
        if (alpha <= 0.01F || this.y > eye.y) {
            return;
        }
        double outer = this.radius * (0.25D + 0.75D * TeleportLightParticle.out(t * 1.1F));
        double inner = outer - Math.min(0.85D, outer * 0.3D) * (1.0D - 0.4D * t);
        double spin = this.turn + 0.15D * t;
        // 贴图沿圆周重复，刻度的疏密与单人的光环相近。
        float repeat = Math.max(2, Math.round((float) this.radius / 1.2F));
        for (int i = 0; i < PARTS; i++) {
            double a = spin + i * Math.PI * 2.0D / PARTS;
            double b = spin + (i + 1) * Math.PI * 2.0D / PARTS;
            float u0 = repeat * i / PARTS, u1 = repeat * (i + 1) / PARTS;
            point(out, eye, a, inner, u0, TeleportLightParticle.GROUND_RING[0], alpha);
            point(out, eye, a, outer, u0, TeleportLightParticle.GROUND_RING[1], alpha);
            point(out, eye, b, outer, u1, TeleportLightParticle.GROUND_RING[1], alpha);
            point(out, eye, b, inner, u1, TeleportLightParticle.GROUND_RING[0], alpha);
        }
    }

    private void point(VertexConsumer out, Vec3 eye, double angle, double reach, float u, float v, float alpha) {
        double x = this.x + Math.cos(angle) * reach;
        double z = this.z + Math.sin(angle) * reach;
        double top = this.level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
        double y = Math.abs(top - this.y) <= STEP ? top : this.y;
        TeleportLightParticle.corner(out, x - eye.x, y + TeleportLightParticle.GROUND - eye.y, z - eye.z, u, v / 256.0F, alpha);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return TeleportLightParticle.LIGHT;
    }
}
