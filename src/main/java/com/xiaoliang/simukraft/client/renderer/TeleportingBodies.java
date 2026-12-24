package com.xiaoliang.simukraft.client.renderer;

import com.xiaoliang.simukraft.Simukraft;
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
import java.util.List;

/**
 * 正在传送的 NPC 身体：到达的那一个在光里自下而上成形；离开的那一个在原地留下一份静止的副本，自下而上消散。
 * 只按实体编号对应，站在落点旁边的其他 NPC 不受影响。只在客户端主线程读写。
 */
@Mod.EventBusSubscriber(modid = Simukraft.MOD_ID, value = Dist.CLIENT)
public final class TeleportingBodies {
    private static final List<Body> BODIES = new ArrayList<>();
    @Nullable
    private static ClientLevel level;

    private TeleportingBodies() {
    }

    /** 一个正在成形或消散的身体。 */
    static final class Body {
        private final int npcId;
        /** 离开时留在原地的副本；到达时为 null，画的就是 NPC 本身。 */
        @Nullable
        private final CustomEntity left;
        /** 光从下一刻开始走，与同时创建的粒子一致。 */
        private int age = -1;
        private boolean unreadable;
        @Nullable
        private DissolvingSkin skin;

        private Body(int npcId, @Nullable CustomEntity left) {
            this.npcId = npcId;
            this.left = left;
        }

        boolean arriving() {
            return this.left == null;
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

        /** 按当前进度更新贴图；读不到皮肤时返回 null。 */
        @Nullable
        DissolvingSkin skin(ResourceLocation original, float partial) {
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
        if (packet.kind() == TeleportLightPacket.ARRIVE) {
            forget(packet.npcId(), true);
            BODIES.add(new Body(packet.npcId(), null));
        } else if (packet.kind() == TeleportLightPacket.DEPART && mc.level.getEntity(packet.npcId()) instanceof CustomEntity npc && !npc.isInvisible()) {
            forget(packet.npcId(), false);
            BODIES.add(new Body(packet.npcId(), copy(npc, packet.at())));
        }
        TeleportLightParticle.spawn(mc, packet);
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
