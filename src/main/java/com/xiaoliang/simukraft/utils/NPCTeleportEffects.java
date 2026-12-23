package com.xiaoliang.simukraft.utils;

import com.xiaoliang.simukraft.entity.CustomEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.Objects;

/**
 * NPC 传送的统一粒子表现：离开时向内收拢，到达时向外散开，之后余光逐渐变淡。
 * 每次调用只发送一个粒子包。sendParticles 的 count 大于 0 时，三个偏移量表示散布范围而不是速度。
 */
public final class NPCTeleportEffects {
    /** 余光持续时间（tick），与原有传送粒子时长一致。 */
    public static final int AFTERGLOW_TICKS = 120;
    private static final int AFTERGLOW_INTERVAL = 4;
    private static final int AFTERGLOW_MAX_COUNT = 10;

    private NPCTeleportEffects() {
    }

    /** 在 NPC 离开的位置播放。 */
    public static void depart(CustomEntity npc) {
        if (npc.level() instanceof ServerLevel level) {
            Vec3 at = npc.position();
            // PORTAL 粒子会从偏移处飞回生成点，看起来像被吸入。
            level.sendParticles(Objects.requireNonNull(ParticleTypes.PORTAL),
                    at.x, at.y + npc.getBbHeight() * 0.5D, at.z, 24, 0.25D, 0.5D, 0.25D, 0.6D);
        }
    }

    /** 在 NPC 到达的位置播放。 */
    public static void arrive(CustomEntity npc) {
        if (npc.level() instanceof ServerLevel level) {
            Vec3 at = npc.position();
            level.sendParticles(Objects.requireNonNull(ParticleTypes.REVERSE_PORTAL),
                    at.x, at.y + npc.getBbHeight() * 0.5D, at.z, 24, 0.2D, 0.45D, 0.2D, 0.05D);
        }
    }

    /** 每 tick 调用；自行降低发送频率，并随剩余时间减少粒子。 */
    public static void afterglow(CustomEntity npc, int ticksLeft) {
        int count = afterglowCount(ticksLeft);
        if (count > 0 && npc.level() instanceof ServerLevel level) {
            Vec3 at = npc.position();
            level.sendParticles(Objects.requireNonNull(ParticleTypes.PORTAL),
                    at.x, at.y + npc.getBbHeight() * 0.5D, at.z, count, 0.25D, 0.55D, 0.25D, 0.3D);
        }
    }

    /** 本 tick 应发送的余光粒子数；0 表示不发送。 */
    static int afterglowCount(int ticksLeft) {
        if (ticksLeft <= 0 || ticksLeft % AFTERGLOW_INTERVAL != 0) {
            return 0;
        }
        return Math.max(1, Math.min(AFTERGLOW_MAX_COUNT,
                Math.round((float) AFTERGLOW_MAX_COUNT * ticksLeft / AFTERGLOW_TICKS)));
    }
}
