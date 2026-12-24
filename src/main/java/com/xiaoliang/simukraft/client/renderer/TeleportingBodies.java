package com.xiaoliang.simukraft.client.renderer;

import com.xiaoliang.simukraft.Simukraft;
import com.xiaoliang.simukraft.client.EffectComfort;
import com.xiaoliang.simukraft.client.particle.SharedRingParticle;
import com.xiaoliang.simukraft.client.particle.TeleportLightParticle;
import com.xiaoliang.simukraft.entity.CustomEntity;
import com.xiaoliang.simukraft.init.ModEntities;
import com.xiaoliang.simukraft.network.TeleportLightPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 正在传送的 NPC 身体：到达的那一个在光里自下而上成形；离开的那一个在原地留下一份静止的副本，自下而上消散。
 * 逐像素成形要不断改写贴图，所以同时只给最近的几个；其余的只有光环和光，身体随光环整个淡入淡出，不会忽然出现。
 * 一大群人同时传送时，光环叠在一起会盖住人：最近的几个之外，光减到只剩绕身的光环，错开开始，地面上共用一个大光环。
 * 只按实体编号对应，站在落点旁边的其他 NPC 不受影响。只在客户端主线程读写。
 */
@Mod.EventBusSubscriber(modid = Simukraft.MOD_ID, value = Dist.CLIENT)
public final class TeleportingBodies {
    /** 同时最多有这么多个身体逐像素成形或消散。 */
    static final int DETAILED = 12;
    /** 同时最多有这么多道完整的光；其余的没有地面光环和光带。 */
    static final int FULL = 8;
    /** 其余的错开多少 tick 开始。 */
    static final int STAGGER = 8;
    /** 至少有这么多人没有自己的地面光环，才共用一个大的。 */
    static final int SHARED = 5;
    /** 相距不超过这么多格的人算作一群。 */
    private static final double TOGETHER = 4.5D;
    private static final double WIDEST = 14.0D;
    private static final List<Body> BODIES = new ArrayList<>();
    @Nullable
    private static ClientLevel level;

    private TeleportingBodies() {
    }

    /** 一个正在成形或消散的身体。 */
    static final class Body {
        final int npcId;
        private final boolean arriving;
        /** 离开时留在原地的副本；到达时为 null，画的就是 NPC 本身。离开时看不见 NPC 的也为 null，只有光。 */
        @Nullable
        private final CustomEntity left;
        @Nullable
        private final TeleportLightParticle light;
        /** 光所在的位置，用来比较远近。 */
        final Vec3 at;
        /** 以下几项在光开始之前定下，中途不变。 */
        boolean settled;
        /** 是否逐像素成形或消散。 */
        boolean detailed;
        /** 光是否完整。 */
        boolean full;
        /** 是否已经算进某个共用的地面光环。 */
        boolean ringed;
        /** 光从下一刻开始走，与同时创建的粒子一致；为负时还在等，到达的人还看不见，离开的人还站着。 */
        int age = -1;
        private boolean unreadable;
        @Nullable
        private DissolvingSkin skin;

        Body(int npcId, boolean arriving, @Nullable CustomEntity left, Vec3 at, @Nullable TeleportLightParticle light) {
            this.npcId = npcId;
            this.arriving = arriving;
            this.left = left;
            this.at = at;
            this.light = light;
        }

        boolean arriving() {
            return this.arriving;
        }

        /** 光升到身体的哪个高度，0 到 1。 */
        float front(float partial) {
            return TeleportLightParticle.front(arriving(), Math.max(0.0F, this.age + partial));
        }

        /** 身体露出多少，0 到 1。 */
        float shown(float partial) {
            float front = front(partial);
            return arriving() ? front : 1.0F - front;
        }

        /** 按当前进度更新贴图；不仔细画或读不到皮肤时返回 null，由身体整个淡入淡出代替。 */
        @Nullable
        DissolvingSkin skin(ResourceLocation original, float partial) {
            if (!this.detailed) {
                return null;
            }
            if (this.skin == null && !this.unreadable) {
                this.skin = DissolvingSkin.of(original);
                this.unreadable = this.skin == null;
            }
            if (this.skin != null) {
                this.skin.show(front(partial), arriving());
            }
            return this.skin;
        }

        private void close() {
            if (this.skin != null) {
                this.skin.close();
                this.skin = null;
            }
        }
    }

    /** 收到传送消息。 */
    public static void receive(TeleportLightPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        follow(mc.level);
        TeleportLightParticle light = TeleportLightParticle.spawn(mc, packet);
        if (packet.kind() == TeleportLightPacket.ARRIVE) {
            forget(packet.npcId(), true);
            BODIES.add(new Body(packet.npcId(), true, null, packet.at(), light));
        } else if (packet.kind() == TeleportLightPacket.DEPART) {
            forget(packet.npcId(), false);
            CustomEntity left = mc.level.getEntity(packet.npcId()) instanceof CustomEntity npc && !npc.isInvisible() ? copy(npc, packet.at()) : null;
            BODIES.add(new Body(packet.npcId(), false, left, packet.at(), light));
        }
    }

    /** 这个实体此刻是否正在成形或消散；没有则返回 null。 */
    @Nullable
    static Body of(CustomEntity npc) {
        for (Body body : BODIES) {
            if (body.arriving() ? body.npcId == npc.getId() : body.left == npc) {
                return body;
            }
        }
        return null;
    }

    private static void forget(int npcId, boolean arriving) {
        BODIES.removeIf(body -> {
            boolean same = body.npcId == npcId && body.arriving() == arriving;
            if (same) {
                body.close();
            }
            return same;
        });
    }

    /** 不加入世界的副本，只用来画：外观、姿势和手持物品与离开那一刻相同。 */
    private static CustomEntity copy(CustomEntity npc, Vec3 at) {
        CustomEntity copy = new CustomEntity(ModEntities.CUSTOM_ENTITY.get(), npc.level());
        var data = npc.getEntityData().getNonDefaultValues();
        if (data != null) {
            copy.getEntityData().assignValues(data);
        }
        for (InteractionHand hand : InteractionHand.values()) {
            copy.setItemInHand(hand, npc.getItemInHand(hand).copy());
        }
        copy.moveTo(at.x, at.y, at.z, npc.getYRot(), npc.getXRot());
        copy.setOldPosAndRot();
        copy.yBodyRot = copy.yBodyRotO = npc.yBodyRot;
        copy.yHeadRot = copy.yHeadRotO = npc.yHeadRot;
        copy.tickCount = npc.tickCount;
        return copy;
    }

    /**
     * 刚收到的身体里，离镜头近的先占空着的名额。此时什么都还没画出来，定下后不再换，所以画面上看不到切换。
     * 没有完整光的错开开始；同一个人离开和到达的两份等同样久，不会两边都站着。
     */
    static void settle(List<Body> bodies, Vec3 eye, int detailed) {
        List<Body> fresh = bodies.stream().filter(body -> !body.settled)
                .sorted(Comparator.comparingDouble(body -> body.at.distanceToSqr(eye))).toList();
        long skins = bodies.stream().filter(body -> body.detailed).count();
        long lights = bodies.stream().filter(body -> body.full).count();
        for (Body body : fresh) {
            body.settled = true;
            body.detailed = skins++ < detailed;
            body.full = lights++ < FULL;
        }
        for (Body body : fresh) {
            boolean now = fresh.stream().anyMatch(other -> other.npcId == body.npcId && other.full);
            int wait = now ? 0 : stagger(body.npcId);
            body.age = -wait;
            if (body.light != null) {
                body.light.settle(body.full, wait);
            }
        }
    }

    /** 0 到 {@link #STAGGER}；编号相邻的人也分得开。 */
    static int stagger(int npcId) {
        return (int) ((npcId * 0x9E3779B9L & 0xFFFFFFFFL) * (STAGGER + 1) >>> 32);
    }

    /** 一群人的中间，以及越过最外面那个人的半径。 */
    record Crowd(Vec3 at, double radius) {
    }

    /** 从还没有地面光环的到达者里找出站在一起的一群，算上其中有完整光的人；没有这样的一群时返回 null。 */
    @Nullable
    static Crowd crowd(List<Body> bodies) {
        for (Body first : bodies) {
            if (!first.arriving() || first.full || first.ringed) {
                continue;
            }
            List<Body> group = new ArrayList<>(List.of(first));
            for (int i = 0; i < group.size(); i++) {
                Body from = group.get(i);
                for (Body other : bodies) {
                    if (other.arriving() && !other.ringed && Math.abs(other.at.y - from.at.y) < 1.5D
                            && other.at.distanceToSqr(from.at) < TOGETHER * TOGETHER && !group.contains(other)) {
                        group.add(other);
                    }
                }
            }
            if (group.stream().filter(body -> !body.full).count() < SHARED) {
                continue;
            }
            group.forEach(body -> body.ringed = true);
            Vec3 middle = Vec3.ZERO;
            for (Body body : group) {
                middle = middle.add(body.at.scale(1.0D / group.size()));
            }
            Vec3 at = middle;
            double radius = Math.sqrt(group.stream().mapToDouble(body -> body.at.subtract(at).horizontalDistanceSqr()).max().orElse(0.0D));
            return new Crowd(new Vec3(at.x, first.at.y, at.z), Math.min(WIDEST, radius + 1.5D));
        }
        return null;
    }

    /** 换了世界就全部丢弃。 */
    private static void follow(@Nullable ClientLevel now) {
        if (level != now) {
            BODIES.forEach(Body::close);
            BODIES.clear();
            level = now;
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.phase != TickEvent.Phase.END || mc.isPaused()) {
            return;
        }
        follow(mc.level);
        BODIES.removeIf(body -> {
            boolean done = ++body.age >= 0 && body.front(0.0F) >= 1.0F;
            if (done) {
                body.close();
            }
            return done;
        });
        if (BODIES.isEmpty()) {
            DissolvingSkin.forget();
        } else {
            settle(BODIES, mc.gameRenderer.getMainCamera().getPosition(), EffectComfort.quality(mc) > 0 ? DETAILED : 0);
            for (Crowd crowd = crowd(BODIES); crowd != null; crowd = crowd(BODIES)) {
                SharedRingParticle.spawn(mc, crowd.at(), crowd.radius());
            }
        }
    }

    /** 离开时留下的副本不在世界里，跟在其他实体之后画。 */
    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || BODIES.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        var buffers = mc.renderBuffers().bufferSource();
        Vec3 eye = event.getCamera().getPosition();
        float partial = event.getPartialTick();
        boolean drew = false;
        for (Body body : BODIES) {
            Entity left = body.left;
            if (left == null || left.level() != mc.level || !event.getFrustum().isVisible(left.getBoundingBoxForCulling())) {
                continue;
            }
            dispatcher.render(left, left.getX() - eye.x, left.getY() - eye.y, left.getZ() - eye.z, left.getYRot(), partial,
                    event.getPoseStack(), buffers, dispatcher.getPackedLightCoords(left, partial));
            drew = true;
        }
        if (drew) {
            buffers.endBatch();
        }
    }
}
