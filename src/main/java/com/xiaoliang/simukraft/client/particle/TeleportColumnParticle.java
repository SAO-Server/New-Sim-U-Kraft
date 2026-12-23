package com.xiaoliang.simukraft.client.particle;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.xiaoliang.simukraft.Simukraft;
import com.xiaoliang.simukraft.init.ModParticles;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * NPC 传送时的光：身后一层亮柱、身前一层薄雾般的光丝、脚下一圈光环，以及被吸走或抛开的光点。
 * 离开时光向内收拢、往上抽走；到达时从一条细线落下、展开，NPC 在光里成形，然后光不均匀地碎散。
 */
public class TeleportColumnParticle extends Particle {
    /** 粒子包里第一个速度分量表示画什么；第三个分量是后两种的光点数。 */
    public static final int DEPART = 0, ARRIVE = 1, GATHER = 2, LINGER = 3;
    private static final int DEPART_TICKS = 14;
    private static final int ARRIVE_TICKS = 24;
    private static final int DRIFT_TICKS = 18;
    private static final int COLUMN_FRAMES = 12;
    private static final int RING = COLUMN_FRAMES;
    private static final int MOTE = COLUMN_FRAMES + 1;
    /** 前后两层光离 NPC 中心的距离（格）。 */
    private static final double BEHIND = -0.45D;
    private static final double IN_FRONT = 0.42D;
    private static final int MOTES = 18;
    /** NPC 在到达光柱里成形的起止时间（tick）。 */
    private static final float REVEAL_FROM = 2.0F;
    private static final float REVEAL_TO = 7.0F;
    /** 还在播放的到达光柱；渲染 NPC 时据此决定身体露出多少。只在客户端主线程读写。 */
    private static final List<TeleportColumnParticle> ARRIVING = new ArrayList<>();

    private final SpriteSet sprites;
    /** 出发前和到达后的零星光点，没有光柱和光环。 */
    private final boolean loose;
    private final boolean arriving;
    private final int motes;
    private final float height;
    private final long seed;

    protected TeleportColumnParticle(ClientLevel level, double x, double y, double z, int kind, float height, int motes, SpriteSet sprites) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.loose = kind == GATHER || kind == LINGER;
        this.arriving = kind == ARRIVE || kind == LINGER;
        this.motes = this.loose ? Mth.clamp(motes, 1, MOTES) : MOTES;
        this.height = height;
        this.lifetime = this.loose ? DRIFT_TICKS : this.arriving ? ARRIVE_TICKS : DEPART_TICKS;
        this.hasPhysics = false;
        this.gravity = 0.0F;
        this.seed = this.random.nextLong();
        if (kind == ARRIVE) {
            ARRIVING.removeIf(column -> !column.isAlive() || column.level != level);
            ARRIVING.add(this);
        }
    }

    @Override
    public void tick() {
        if (this.age++ >= this.lifetime) {
            remove();
        }
    }

    @Override
    public void remove() {
        super.remove();
        ARRIVING.remove(this);
    }

    /** 光柱比默认的碰撞箱高得多，按碰撞箱裁剪会让它在画面边缘突然消失。 */
    @Override
    public boolean shouldCull() {
        return false;
    }

    /** 站在 (x, y, z) 的 NPC 已经成形多少：0 完全看不见，1 与平时一样。 */
    public static float formed(double x, double y, double z, float partial) {
        for (int i = ARRIVING.size() - 1; i >= 0; i--) {
            TeleportColumnParticle column = ARRIVING.get(i);
            double dx = x - column.x;
            double dz = z - column.z;
            if (column.isAlive() && dx * dx + dz * dz < 0.5D && Math.abs(y - column.y) < 1.5D) {
                return formed(column.age + partial);
            }
        }
        return 1.0F;
    }

    static float formed(float ticks) {
        float t = Mth.clamp((ticks - REVEAL_FROM) / (REVEAL_TO - REVEAL_FROM), 0.0F, 1.0F);
        return 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
    }

    /** 半宽（格）；progress 为 0 到 1。 */
    static float halfWidth(boolean arriving, float progress) {
        float opened = 1.0F - (float) Math.pow(1.0F - Math.min(1.0F, progress / 0.25F), 3.0D);
        return arriving ? 0.08F + 0.74F * opened : 0.80F * (float) Math.pow(1.0F - progress, 1.5D) + 0.03F;
    }

    /** 光柱高度相对 NPC 身高的倍数。 */
    static float stretch(boolean arriving, float progress) {
        return arriving ? 1.55F + 1.9F * (float) Math.pow(1.0F - progress, 4.0D) : 1.55F + 1.9F * progress * progress;
    }

    private static float out(float t) {
        float left = 1.0F - Mth.clamp(t, 0.0F, 1.0F);
        return 1.0F - left * left * left;
    }

    @Override
    public void render(VertexConsumer out, Camera camera, float partial) {
        var eye = camera.getPosition();
        double x = this.x - eye.x;
        double y = this.y - eye.y;
        double z = this.z - eye.z;
        float ticks = Math.min(this.age + partial, this.lifetime);
        if (this.loose) {
            motes(out, x, y, z, ticks, true);
            motes(out, x, y, z, ticks, false);
            return;
        }
        float progress = Mth.clamp(ticks / this.lifetime, 0.0F, 1.0F);
        float wide = halfWidth(this.arriving, progress);
        float tall = this.height * stretch(this.arriving, progress);
        float fade = Math.min(1.0F, (1.0F - progress) * 3.0F);

        ring(out, x, y, z, progress);
        column(out, x, y, z, BEHIND, wide, tall, progress * (COLUMN_FRAMES - 1), false, fade);
        motes(out, x, y, z, ticks, true);
        // 身前这层很薄：遮住成形的一瞬，随后让开，看得清是谁。
        float veil = this.arriving ? 0.30F + 0.70F * (float) Math.pow(1.0F - Math.min(1.0F, ticks / 9.0F), 1.5D) : 0.80F;
        column(out, x, y, z, IN_FRONT, wide * 1.12F, tall * 0.86F, 2.0F + progress * (COLUMN_FRAMES - 3), true, fade * veil);
        motes(out, x, y, z, ticks, false);
    }

    /** 一层光柱，只绕竖直轴转向镜头。相邻两帧按比例叠在一起，动作才不会一格一格地跳。 */
    private void column(VertexConsumer out, double x, double y, double z, double nearer, double wide, double tall, float frame, boolean mirrored, float alpha) {
        double distance = Math.sqrt(x * x + z * z);
        if (distance <= Math.max(0.3D, nearer + 0.05D)) {
            return;
        }
        double toward = 1.0D - nearer / distance;
        // 粒子只画正面：这个方向保证正面总是朝着镜头。
        double sideX = z / distance * wide;
        double sideZ = -x / distance * wide;
        int first = Math.min(COLUMN_FRAMES - 1, (int) frame);
        float next = frame - first;
        for (int i = 0; i < 2; i++) {
            float part = alpha * (i == 0 ? 1.0F - next : next);
            if (part <= 0.004F) {
                continue;
            }
            TextureAtlasSprite sprite = sprite(Math.min(COLUMN_FRAMES - 1, first + i));
            float left = mirrored ? u1(sprite) : u0(sprite);
            float right = mirrored ? u0(sprite) : u1(sprite);
            corner(out, x * toward - sideX, y, z * toward - sideZ, left, v1(sprite), part);
            corner(out, x * toward - sideX, y + tall, z * toward - sideZ, left, v0(sprite), part);
            corner(out, x * toward + sideX, y + tall, z * toward + sideZ, right, v0(sprite), part);
            corner(out, x * toward + sideX, y, z * toward + sideZ, right, v1(sprite), part);
        }
    }

    /** 脚下的光环：到达时推开，离开时收拢。 */
    private void ring(VertexConsumer out, double x, double y, double z, float progress) {
        float t = Math.min(1.0F, progress * (this.arriving ? 1.7F : 1.2F));
        double radius = this.arriving ? 0.35D + 1.35D * out(t) : 1.45D - 1.15D * t * t;
        float alpha = this.arriving ? (float) Math.pow(1.0F - t, 1.3D) : Math.min(1.0F, t * 5.0F) * (1.0F - t);
        if (alpha <= 0.01F || y > 0.0D) {
            return;
        }
        TextureAtlasSprite sprite = sprite(RING);
        double turn = (this.seed & 255) / 255.0D * Math.PI * 2.0D + progress * (this.arriving ? 0.4D : -1.6D);
        double a = Math.cos(turn) * radius;
        double b = Math.sin(turn) * radius;
        corner(out, x - a + b, y + 0.015D, z - b - a, u0(sprite), v0(sprite), alpha);
        corner(out, x - a - b, y + 0.015D, z - b + a, u0(sprite), v1(sprite), alpha);
        corner(out, x + a - b, y + 0.015D, z + b + a, u1(sprite), v1(sprite), alpha);
        corner(out, x + a + b, y + 0.015D, z + b - a, u1(sprite), v0(sprite), alpha);
    }

    /** 光点：离开时被卷进光柱抽上去，到达时被抛开、慢慢飘起。behind 选择画在身后还是身前的那一半。 */
    private void motes(VertexConsumer out, double x, double y, double z, float ticks, boolean behind) {
        Random random = new Random(this.seed);
        double distance = Math.max(0.01D, Math.sqrt(x * x + z * z));
        TextureAtlasSprite sprite = sprite(MOTE);
        for (int i = 0; i < this.motes; i++) {
            double angle = (i + random.nextDouble() * 0.7D) * Math.PI * 2.0D / this.motes;
            float low = random.nextFloat();
            float far = 0.55F + 0.65F * random.nextFloat();
            float wait = random.nextFloat() * (this.arriving ? 2.5F : 4.0F);
            float size = 0.022F + 0.030F * random.nextFloat();
            float t = (ticks - wait) / (this.lifetime - 4.5F);
            if (t <= 0.0F || t >= 1.0F) {
                continue;
            }
            double reach = this.arriving ? 0.25D + far * out(t * 1.3F) : (0.35D + far) * (1.0D - t * t);
            double spin = angle + (this.arriving ? 0.5D * out(t) : 2.4D * t * t);
            double rise = this.arriving ? this.height * (0.15D + 0.75D * low) + 0.55D * t : this.height * (0.1D + 0.6D * low) + this.height * 1.4D * t * t * t;
            double px = x + Math.cos(spin) * reach;
            double pz = z + Math.sin(spin) * reach;
            if ((px * x + pz * z) / distance > distance != behind) {
                continue;
            }
            // 走得快时拉成细线。
            double stretched = size * (1.4D + (this.arriving ? 5.0D * (1.0F - t) * (1.0F - t) : 9.0D * t * t));
            double sideX = z / distance * size;
            double sideZ = -x / distance * size;
            float alpha = Math.min(1.0F, t * 6.0F) * (float) Math.pow(1.0F - t, 0.8D);
            corner(out, px - sideX, y + rise - stretched, pz - sideZ, u0(sprite), v1(sprite), alpha);
            corner(out, px - sideX, y + rise + stretched, pz - sideZ, u0(sprite), v0(sprite), alpha);
            corner(out, px + sideX, y + rise + stretched, pz + sideZ, u1(sprite), v0(sprite), alpha);
            corner(out, px + sideX, y + rise - stretched, pz + sideZ, u1(sprite), v1(sprite), alpha);
        }
    }

    private TextureAtlasSprite sprite(int index) {
        return this.sprites.get(index, RING + 1);
    }

    // 贴图用线性采样：四边各收进半个像素，免得渗进图集里相邻的贴图。
    private static float u0(TextureAtlasSprite sprite) {
        return sprite.getU(8.0D / sprite.contents().width());
    }

    private static float u1(TextureAtlasSprite sprite) {
        return sprite.getU(16.0D - 8.0D / sprite.contents().width());
    }

    private static float v0(TextureAtlasSprite sprite) {
        return sprite.getV(8.0D / sprite.contents().height());
    }

    private static float v1(TextureAtlasSprite sprite) {
        return sprite.getV(16.0D - 8.0D / sprite.contents().height());
    }

    private static void corner(VertexConsumer out, double x, double y, double z, float u, float v, float alpha) {
        // 贴图已预乘透明度，淡出时四个通道一起乘。
        out.vertex(x, y, z).uv(u, v).color(alpha, alpha, alpha, alpha).endVertex();
    }

    @Override
    public ParticleRenderType getRenderType() {
        return LIGHT;
    }

    /** 预乘混合：颜色加亮，透明度遮挡，白天的雪地上也看得见。原版粒子着色器会丢掉透明度低于 0.1 的像素，柔和的边缘会变成硬边，所以换用普通贴图着色器。 */
    private static final ParticleRenderType LIGHT = new ParticleRenderType() {
        @Override
        public void begin(BufferBuilder buffer, TextureManager textures) {
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_PARTICLES);
            // 光要柔和，放大后不能看出像素格；画完立刻还原，不影响其他粒子。
            textures.getTexture(TextureAtlas.LOCATION_PARTICLES).setFilter(true, false);
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        }

        @Override
        public void end(Tesselator tesselator) {
            tesselator.end();
            Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES).setFilter(false, false);
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
        }

        @Override
        public String toString() {
            return "simukraft:teleport_light";
        }
    };

    @Mod.EventBusSubscriber(modid = Simukraft.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class Registration {
        @SubscribeEvent
        public static void register(RegisterParticleProvidersEvent event) {
            event.registerSpriteSet(ModParticles.TELEPORT.get(), sprites -> (type, level, x, y, z, kind, height, motes) ->
                    new TeleportColumnParticle(level, x, y, z, (int) Math.round(kind), (float) Math.max(0.5D, height), (int) Math.round(motes), sprites));
        }
    }
}
