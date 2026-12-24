package com.xiaoliang.simukraft.client.particle;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.xiaoliang.simukraft.Simukraft;
import com.xiaoliang.simukraft.client.EffectComfort;
import com.xiaoliang.simukraft.network.TeleportLightPacket;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.Random;

/**
 * NPC 传送时的光，绕着身体而不是盖在身体上：一道光环从脚底升到头顶，身体在它经过的高度成形或消散；
 * 两条光带跟着光环盘旋上升，后半圈被身体挡住，前半圈很细，中间始终看得清是谁。
 * 到达以脚下一闪和推开的地面光环开始；离开以收拢的地面光环开始，以头顶一闪结束。
 * 一大群人同时传送时，离得远的只留绕身的光环，错开几个 tick 开始；见 {@link #settle}。
 * 只在客户端创建，不注册粒子类型，因此不影响联机时的注册表比对。
 */
public class TeleportLightParticle extends Particle {
    private static final ResourceLocation TEXTURE = new ResourceLocation(Simukraft.MOD_ID, "textures/effect/teleport_light.png");
    private static final int DEPART_TICKS = 16;
    private static final int ARRIVE_TICKS = 25;
    private static final int DRIFT_TICKS = 18;
    private static final int MOTES = 16;
    private static final int RIBBONS = 2;
    private static final int RIBBON_PARTS = 26;
    private static final int RING_PARTS = 32;
    static final double GROUND = 0.02D;
    /** 光环最终停在身高的这么多倍处，略高于头顶。 */
    private static final double TOP = 1.12D;
    /** 到达后 NPC 可能马上走开；只要还在这个距离内（格），绕身的光就跟着走。 */
    private static final double FOLLOW = 2.5D;

    /** 光环从脚底出发和到达头顶的时间（tick）。 */
    private static final float ARRIVE_FROM = 1.5F, ARRIVE_TO = 10.0F;
    private static final float DEPART_FROM = 0.5F, DEPART_TO = 8.5F;

    // 贴图里各部分的位置（像素，整张 256×256）。前三条横贯整张，沿长度方向可以无限接续。
    private static final float[] RIBBON = {1.0F, 63.0F};
    private static final float[] RING = {65.0F, 95.0F};
    static final float[] GROUND_RING = {97.0F, 143.0F};
    private static final float[] MOTE = {0.5F, 144.5F, 31.5F, 175.5F};
    private static final float[] STAR = {64.5F, 144.5F, 127.5F, 207.5F};
    private static final float[] BACK_LIGHT = {160.5F, 144.5F, 223.5F, 207.5F};

    /** 只有零星光点，没有光环和光带。 */
    private final boolean loose;
    private final boolean arriving;
    private final int npcId;
    private int motes;
    /** 是否有地面光环和盘旋的光带；人群里离得远的没有。 */
    private boolean full = true;
    /** 还要等多少 tick 才开始，这期间什么也不画。 */
    private int wait;
    private final float height;
    /** 光环离身体中心的距离（格），刚好绕开手臂。 */
    private final float girth;
    private final long seed;
    private final float turn;
    /** 闪光强度；玩家在无障碍选项或整合包设置里关闭闪光时明显减弱。 */
    private final float flash;

    protected TeleportLightParticle(ClientLevel level, TeleportLightPacket packet, int motes, boolean calm) {
        super(level, packet.at().x, packet.at().y, packet.at().z);
        int kind = packet.kind();
        this.loose = kind == TeleportLightPacket.GATHER || kind == TeleportLightPacket.LINGER;
        this.arriving = kind == TeleportLightPacket.ARRIVE || kind == TeleportLightPacket.LINGER;
        this.npcId = packet.npcId();
        this.motes = motes;
        this.height = Mth.clamp(packet.height(), 0.5F, 4.0F);
        this.girth = 0.20F + 0.25F * this.height;
        this.lifetime = this.loose ? DRIFT_TICKS : this.arriving ? ARRIVE_TICKS : DEPART_TICKS;
        this.hasPhysics = false;
        this.gravity = 0.0F;
        this.seed = this.random.nextLong();
        this.turn = this.random.nextFloat() * Mth.TWO_PI;
        this.flash = calm ? 0.3F : 1.0F;
    }

    /** 按玩家的粒子数量和特效质量决定光点多少；光环交代传送本身，始终显示。没有可画的就返回 null。 */
    @Nullable
    public static TeleportLightParticle spawn(Minecraft mc, TeleportLightPacket packet) {
        boolean loose = packet.kind() == TeleportLightPacket.GATHER || packet.kind() == TeleportLightPacket.LINGER;
        int motes = motes(loose ? Mth.clamp(packet.motes(), 1, MOTES) : MOTES, mc.options.particles().get(), EffectComfort.quality(mc));
        if (mc.level == null || loose && motes <= 0) {
            return null;
        }
        TeleportLightParticle light = new TeleportLightParticle(mc.level, packet, motes, EffectComfort.calm(mc));
        mc.particleEngine.add(light);
        return light;
    }

    /**
     * 开始之前定下这道光有多完整、等多少 tick。同一个人的光和身体等同样久，两者仍然对齐。
     * 必须在第一次画出来之前调用，否则会看到光环忽然消失。
     */
    public void settle(boolean full, int wait) {
        this.full = full;
        this.wait = wait;
        if (!full) {
            this.motes = (this.motes + 2) / 3;
        }
    }

    /** 粒子设为“减少”或特效质量为 1 时减半，设为“最少”或质量为 0 时不要光点。 */
    static int motes(int full, ParticleStatus amount, int quality) {
        if (amount == ParticleStatus.MINIMAL || quality <= 0) {
            return 0;
        }
        return amount == ParticleStatus.ALL && quality > 1 ? full : (full + 1) / 2;
    }

    /** 光环升到身体的哪个高度，0 到 1；身体的成形与消散用同一个数，两者始终对齐。 */
    public static float front(boolean arriving, float ticks) {
        float t = arriving ? Mth.clamp((ticks - ARRIVE_FROM) / (ARRIVE_TO - ARRIVE_FROM), 0.0F, 1.0F)
                : Mth.clamp((ticks - DEPART_FROM) / (DEPART_TO - DEPART_FROM), 0.0F, 1.0F);
        // 到达先快后慢，像落定；离开先慢后快，像被抽走。
        return arriving ? 1.0F - (float) Math.pow(1.0F - t, 1.6D) : (float) Math.pow(t, 1.5D);
    }

    @Override
    public void tick() {
        if (this.wait > 0) {
            this.wait--;
        } else if (this.age++ >= this.lifetime) {
            remove();
        }
    }

    /** 光比默认的碰撞箱大得多，按碰撞箱裁剪会让它在画面边缘突然消失。 */
    @Override
    public boolean shouldCull() {
        return false;
    }

    static float out(float t) {
        float left = 1.0F - Mth.clamp(t, 0.0F, 1.0F);
        return 1.0F - left * left * left;
    }

    /** 从 0 升到 1 再落回 0：在 peak 处最亮，到 end 结束。 */
    static float beat(float ticks, float peak, float end) {
        if (ticks <= 0.0F || ticks >= end) {
            return 0.0F;
        }
        float t = ticks < peak ? ticks / peak : (end - ticks) / (end - peak);
        return t * t * (3.0F - 2.0F * t);
    }

    @Override
    public void render(VertexConsumer out, Camera camera, float partial) {
        if (this.wait > 0) {
            return;
        }
        var eye = camera.getPosition();
        double x = this.x - eye.x;
        double y = this.y - eye.y;
        double z = this.z - eye.z;
        double distance = Math.sqrt(x * x + z * z);
        // 镜头钻进光里时整体淡出，免得糊满画面。
        double above = Math.max(0.0D, Math.max(y, -y - this.height));
        float near = Mth.clamp((float) Math.sqrt(distance * distance + above * above) - 0.6F, 0.0F, 1.0F);
        if (near <= 0.0F) {
            return;
        }
        float ticks = Math.min(this.age + partial, this.lifetime);
        Vec3 moved = this.arriving && !this.loose ? moved(partial) : Vec3.ZERO;
        double bodyX = x + moved.x, bodyY = y + moved.y, bodyZ = z + moved.z;
        double bodyDistance = Math.sqrt(bodyX * bodyX + bodyZ * bodyZ);
        if (!this.loose) {
            if (this.full) {
                groundRing(out, x, y, z, ticks, near);
            }
            backLight(out, bodyX, bodyY, bodyZ, bodyDistance, ticks, near);
            wrap(out, bodyX, bodyY, bodyZ, bodyDistance, ticks, near, true);
        }
        motes(out, x, y, z, distance, ticks, near, true);
        if (!this.loose) {
            star(out, camera, bodyX, bodyY, bodyZ, ticks, near);
            wrap(out, bodyX, bodyY, bodyZ, bodyDistance, ticks, near, false);
        }
        motes(out, x, y, z, distance, ticks, near, false);
    }

    /** NPC 到达后离落点多远；还没收到新位置，或已经走远，都当作没有移动。 */
    private Vec3 moved(float partial) {
        Entity npc = this.level.getEntity(this.npcId);
        if (npc == null) {
            return Vec3.ZERO;
        }
        Vec3 by = npc.getPosition(partial).subtract(this.x, this.y, this.z);
        return by.lengthSqr() < FOLLOW * FOLLOW ? by : Vec3.ZERO;
    }

    /** 光环与光带。先画身后的一半，再画身前的一半，叠加顺序才对。 */
    private void wrap(VertexConsumer out, double x, double y, double z, double distance, float ticks, float near, boolean behind) {
        float front = front(this.arriving, ticks);
        float after = Math.max(0.0F, ticks - (this.arriving ? ARRIVE_TO : DEPART_TO));
        // 光环到顶后：到达时在头顶推开散去，离开时收成一点。
        float ringAlpha = Math.min(1.0F, ticks / 1.2F) * (1.0F - Mth.clamp(after / (this.arriving ? 3.5F : 1.5F), 0.0F, 1.0F));
        if (ringAlpha > 0.01F) {
            double radius = this.arriving ? this.girth * (1.0D + 0.5D * out(after / 3.5F) + 0.5D * (1.0F - out(ticks / 2.5F)))
                    : this.girth * (1.0D - 0.35D * front * front - 0.55D * out(after / 1.5F));
            ring(out, x, y + GROUND + this.height * TOP * front, z, distance, radius, this.height * 0.115D, ringAlpha * near, ticks, behind);
        }
        for (int i = 0; this.full && i < RIBBONS; i++) {
            ribbon(out, x, y, z, distance, i, ticks, front, after, near, behind);
        }
    }

    private void ring(VertexConsumer out, double x, double y, double z, double distance, double radius, double tall, float alpha, float ticks, boolean behind) {
        for (int i = 0; i < RING_PARTS; i++) {
            double a = i * Math.PI * 2.0D / RING_PARTS;
            double b = (i + 1) * Math.PI * 2.0D / RING_PARTS;
            if (behind(x, z, distance, (a + b) * 0.5D) != behind) {
                continue;
            }
            float u0 = (float) i / RING_PARTS + ticks * 0.012F;
            float u1 = (float) (i + 1) / RING_PARTS + ticks * 0.012F;
            double ax = x + Math.cos(a) * radius, az = z + Math.sin(a) * radius;
            double bx = x + Math.cos(b) * radius, bz = z + Math.sin(b) * radius;
            // 亮线正好落在身体成形的高度上，下方是一圈刻度。
            corner(out, ax, y + tall * 0.34D, az, u0, RING[0] / 256.0F, alpha);
            corner(out, ax, y - tall * 0.66D, az, u0, RING[1] / 256.0F, alpha);
            corner(out, bx, y - tall * 0.66D, bz, u1, RING[1] / 256.0F, alpha);
            corner(out, bx, y + tall * 0.34D, bz, u1, RING[0] / 256.0F, alpha);
        }
    }

    /** 一条盘旋的光带：头部紧跟光环，尾巴绕着身体拖在下方，到顶后继续上升、收细。 */
    private void ribbon(VertexConsumer out, double x, double y, double z, double distance, int index, float ticks, float front, float after, float near, boolean behind) {
        float gone = Mth.clamp(after / (this.lifetime - (this.arriving ? ARRIVE_TO : DEPART_TO) - 3.0F), 0.0F, 1.0F);
        float fade = Math.min(1.0F, ticks / 1.5F) * (1.0F - gone) * near;
        if (fade <= 0.01F) {
            return;
        }
        double head = this.height * (front * TOP + (this.arriving ? 0.22D * out(gone) : 0.55D * gone)) + (index == 0 ? 0.0D : -0.12D);
        double span = this.height * 0.62D * (1.0D - 0.55D * gone);
        double turns = (this.arriving ? 0.95D : 1.15D) * (1.0D - 0.35D * gone);
        double spin = this.turn + index * Math.PI + (this.arriving ? 3.6D * out(ticks / 16.0F) : 0.045D * ticks * ticks);
        double wide = this.height * 0.105D * (1.0D - 0.6D * gone);
        double[] last = null;
        for (int i = 0; i <= RIBBON_PARTS; i++) {
            float s = (float) i / RIBBON_PARTS;
            double angle = spin - s * turns * Math.PI * 2.0D;
            double level = head - s * span;
            // 越靠近尾巴离身体越远；离开时头部向中间收拢。
            double radius = this.girth * (1.06D + 0.22D * s) * (this.arriving ? 1.0D + 0.18D * out(gone) : 1.0D - 0.6D * gone * (1.0F - s));
            // 头尾都收成尖；还没离开地面的部分不画。
            float body = Mth.clamp(s / 0.10F, 0.0F, 1.0F) * (float) Math.pow(1.0F - s, 0.7D);
            float above = Mth.clamp((float) level / 0.14F, 0.0F, 1.0F);
            double run = radius * turns * Math.PI * 2.0D;
            double length = Math.sqrt(run * run + span * span);
            // 带面的宽度方向垂直于前进方向，贴着圆柱面。
            double lift = run / length * wide * body;
            double slide = span / length * wide * body / radius;
            double[] now = {
                    x + Math.cos(angle - slide * 0.3D) * radius, y + level + lift * 0.3D, z + Math.sin(angle - slide * 0.3D) * radius,
                    x + Math.cos(angle + slide * 0.7D) * radius, y + level - lift * 0.7D, z + Math.sin(angle + slide * 0.7D) * radius,
                    fade * above * Math.min(1.0F, (1.0F - s) * 1.6F), s * 0.9F - ticks * 0.035F + index * 0.37F, angle};
            if (last != null && behind(x, z, distance, (now[8] + last[8]) * 0.5D) == behind && now[6] + last[6] > 0.01D) {
                corner(out, last[0], last[1], last[2], (float) last[7], RIBBON[0] / 256.0F, (float) last[6]);
                corner(out, last[3], last[4], last[5], (float) last[7], RIBBON[1] / 256.0F, (float) last[6]);
                corner(out, now[3], now[4], now[5], (float) now[7], RIBBON[1] / 256.0F, (float) now[6]);
                corner(out, now[0], now[1], now[2], (float) now[7], RIBBON[0] / 256.0F, (float) now[6]);
            }
            last = now;
        }
    }

    /** 圆周上 angle 处的点是否在身体背向镜头的一侧。 */
    private static boolean behind(double x, double z, double distance, double angle) {
        return distance > 1.0E-4D && Math.cos(angle) * x + Math.sin(angle) * z > 0.0D;
    }

    /** 地面光环：到达时推开，离开时收拢。 */
    private void groundRing(VertexConsumer out, double x, double y, double z, float ticks, float near) {
        float t = Mth.clamp(ticks / (this.arriving ? 9.0F : 6.5F), 0.0F, 1.0F);
        double outer = this.girth * (this.arriving ? 0.7D + 2.0D * out(t) : 2.5D - 1.7D * t * t);
        double inner = outer * (this.arriving ? 0.45D + 0.35D * t : 0.62D);
        float alpha = near * (this.arriving ? Math.min(1.0F, ticks) * (float) Math.pow(1.0F - t, 0.9D) : Math.min(1.0F, ticks / 1.5F) * Math.min(1.0F, (1.0F - t) * 2.5F));
        if (alpha <= 0.01F || y > 0.0D) {
            return;
        }
        double spin = this.turn + (this.arriving ? 0.5D * out(t) : -1.4D * t);
        for (int i = 0; i < RING_PARTS; i++) {
            double a = spin + i * Math.PI * 2.0D / RING_PARTS;
            double b = spin + (i + 1) * Math.PI * 2.0D / RING_PARTS;
            float u0 = (float) i / RING_PARTS, u1 = (float) (i + 1) / RING_PARTS;
            corner(out, x + Math.cos(a) * inner, y + GROUND, z + Math.sin(a) * inner, u0, GROUND_RING[0] / 256.0F, alpha);
            corner(out, x + Math.cos(a) * outer, y + GROUND, z + Math.sin(a) * outer, u0, GROUND_RING[1] / 256.0F, alpha);
            corner(out, x + Math.cos(b) * outer, y + GROUND, z + Math.sin(b) * outer, u1, GROUND_RING[1] / 256.0F, alpha);
            corner(out, x + Math.cos(b) * inner, y + GROUND, z + Math.sin(b) * inner, u1, GROUND_RING[0] / 256.0F, alpha);
        }
    }

    /** 身后的一层背光，被身体挡住，只衬出轮廓。 */
    private void backLight(VertexConsumer out, double x, double y, double z, double distance, float ticks, float near) {
        float strength = this.arriving ? beat(ticks, 3.0F, 17.0F) : beat(ticks, 5.0F, 12.0F);
        if (strength <= 0.01F || distance < 0.3D) {
            return;
        }
        double away = 1.0D + this.girth * 1.1D / distance;
        double wide = this.girth * 1.7D;
        quad(out, x * away, y, z * away, z / distance * wide, 0.0D, -x / distance * wide, 0.0D, this.height * 1.45D, 0.0D, 0.0D, BACK_LIGHT, strength * 0.42F * near);
    }

    /** 到达时脚下一闪、成形时头顶再轻轻一闪；离开时人刚消失的头顶一闪并向上抽成一线。 */
    private void star(VertexConsumer out, Camera camera, double x, double y, double z, float ticks, float near) {
        if (this.arriving) {
            star(out, camera, x, y + 0.10D, z, 0.95D, 0.45D, beat(ticks, 1.0F, 4.0F) * near);
            star(out, camera, x, y + this.height * TOP, z, 0.42D, 0.42D, 0.8F * beat(ticks - ARRIVE_TO + 1.0F, 1.0F, 4.0F) * near);
        } else {
            float since = ticks - DEPART_TO + 1.0F;
            float pulled = Mth.clamp(since / 5.0F, 0.0F, 1.0F);
            star(out, camera, x, y + this.height * (TOP + 0.45D * pulled * pulled), z, 0.75D * (1.0D - 0.7D * pulled), 0.6D + 1.3D * pulled, beat(since, 1.3F, 5.0F) * near);
        }
    }

    private void star(VertexConsumer out, Camera camera, double x, double y, double z, double wide, double tall, float strength) {
        float alpha = strength * this.flash;
        if (alpha <= 0.01F) {
            return;
        }
        Vector3f left = camera.getLeftVector();
        Vector3f up = camera.getUpVector();
        quad(out, x, y, z, -left.x * wide, -left.y * wide, -left.z * wide, up.x * tall, up.y * tall, up.z * tall, 1.0D, STAR, alpha);
    }

    /** 光点：聚拢时盘旋着被吸进来，到达后从光环经过的高度抛出、慢慢飘起。 */
    private void motes(VertexConsumer out, double x, double y, double z, double distance, float ticks, float near, boolean behind) {
        Random random = new Random(this.seed);
        double flat = Math.max(0.01D, distance);
        for (int i = 0; i < this.motes; i++) {
            double angle = (i + random.nextDouble() * 0.7D) * Math.PI * 2.0D / this.motes;
            float low = random.nextFloat();
            float far = 0.35F + 0.65F * random.nextFloat();
            float late = random.nextFloat();
            float size = (0.030F + 0.034F * random.nextFloat()) * (this.loose ? 0.85F : 1.0F);
            float wait = this.loose ? late * 4.0F : (this.arriving ? ARRIVE_FROM : DEPART_FROM) + late * 7.0F;
            float t = (ticks - wait) / (this.lifetime - (this.loose ? 4.5F : 8.6F));
            if (t <= 0.0F || t >= 1.0F) {
                continue;
            }
            double reach;
            double spin;
            double rise;
            double speed;
            if (this.arriving) {
                double from = this.loose ? this.height * (0.1D + 0.8D * low) : this.height * front(true, wait);
                reach = this.girth * 0.9D + far * 0.75D * out(t * 1.1F);
                spin = angle + 0.7D * out(t);
                rise = from + (0.25D + 0.35D * low) * t;
                speed = (1.0F - t) * (1.0F - t);
            } else {
                double from = this.loose ? this.height * 0.75D * low : this.height * front(false, wait);
                reach = this.loose ? (this.girth + far * 0.9D) * (1.0D - t) + this.girth * 0.9D * t : this.girth * (1.0D + 0.4D * far) * (1.0D - 0.8D * t * t);
                spin = angle + 2.6D * t * t;
                rise = from + this.height * (this.loose ? 0.35D * t : 1.1D * t * t);
                speed = t;
            }
            if (behind(x, z, distance, spin) != behind) {
                continue;
            }
            double shrink = size * (0.45D + 0.55D * Math.min(1.0D, (1.0D - t) * 1.8D));
            quad(out, x + Math.cos(spin) * reach, y + rise, z + Math.sin(spin) * reach, z / flat * shrink, 0.0D, -x / flat * shrink,
                    0.0D, shrink * (1.0D + 1.6D * speed), 0.0D, 1.0D, MOTE, Math.min(1.0F, t * 7.0F) * Math.min(1.0F, (1.0F - t) * 2.2F) * near);
        }
    }

    /** 以 (x, y, z) 为基点的四边形；below 为 0 时基点在底边，为 1 时在正中。 */
    private static void quad(VertexConsumer out, double x, double y, double z, double sideX, double sideY, double sideZ, double upX, double upY, double upZ, double below, float[] at, float alpha) {
        float u0 = at[0] / 256.0F, v0 = at[1] / 256.0F, u1 = at[2] / 256.0F, v1 = at[3] / 256.0F;
        corner(out, x - sideX - upX * below, y - sideY - upY * below, z - sideZ - upZ * below, u0, v1, alpha);
        corner(out, x + sideX - upX * below, y + sideY - upY * below, z + sideZ - upZ * below, u1, v1, alpha);
        corner(out, x + sideX + upX, y + sideY + upY, z + sideZ + upZ, u1, v0, alpha);
        corner(out, x - sideX + upX, y - sideY + upY, z - sideZ + upZ, u0, v0, alpha);
    }

    static void corner(VertexConsumer out, double x, double y, double z, float u, float v, float alpha) {
        // 贴图已预乘透明度，淡出时四个通道一起乘。
        out.vertex(x, y, z).uv(u, v).color(alpha, alpha, alpha, alpha).endVertex();
    }

    @Override
    public ParticleRenderType getRenderType() {
        return LIGHT;
    }

    /**
     * 预乘混合：亮芯和光晕加亮，深紫色的底遮挡背景，所以夜里发光、白天在雪地和天空前也看得清。
     * 原版粒子着色器会丢掉透明度低于 0.1 的像素，柔和的边缘会变成硬边，所以换用普通贴图着色器。
     */
    static final ParticleRenderType LIGHT = new ParticleRenderType() {
        @Override
        public void begin(BufferBuilder buffer, TextureManager textures) {
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, TEXTURE);
            textures.getTexture(TEXTURE).setFilter(true, false);
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        }

        @Override
        public void end(Tesselator tesselator) {
            tesselator.end();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
        }

        @Override
        public String toString() {
            return "simukraft:teleport_light";
        }
    };
}
