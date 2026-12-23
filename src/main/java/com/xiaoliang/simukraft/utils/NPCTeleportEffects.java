package com.xiaoliang.simukraft.utils;

import com.xiaoliang.simukraft.entity.CustomEntity;
import com.xiaoliang.simukraft.init.ModParticles;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

/**
 * NPC 传送的统一表现：出发前逐渐聚拢，离开时向内收拢，到达时向外散开，随后余光很快消失。
 * 离开和到达各有一道光柱（自定义粒子）加少量碎屑，其余每次调用只发送一个粒子包。sendParticles 的 count 大于 0 时，三个偏移量表示散布范围而不是速度。
 * 离开和到达各有一声很轻的定位音效；同一处短时间内只播放一次，避免整城上下班时叠成一片。
 */
public final class NPCTeleportEffects {
    /** 到达后余光的持续时间（tick）。 */
    public static final int AFTERGLOW_TICKS = 30;
    private static final int AFTERGLOW_INTERVAL = 3;
    private static final int AFTERGLOW_MAX_COUNT = 8;
    private static final int GATHER_INTERVAL = 4;
    private static final int GATHER_MAX_COUNT = 9;
    /** 同一世界里，两次传送音效至少相隔这么多 tick，除非相距足够远。 */
    static final int SOUND_GAP_TICKS = 8;
    static final double SOUND_GAP_DISTANCE = 12.0D;

    private record Played(long tick, Vec3 at) {
    }

    private static final Map<ServerLevel, Played> LAST_DEPART = new WeakHashMap<>();
    private static final Map<ServerLevel, Played> LAST_ARRIVE = new WeakHashMap<>();

    private NPCTeleportEffects() {
    }

    /** 传送倒计时期间每 tick 调用；越接近出发粒子越多，让消失有预兆。 */
    public static void gather(CustomEntity npc, int ticksLeft, int totalTicks) {
        int count = gatherCount(ticksLeft, totalTicks);
        if (count > 0 && npc.level() instanceof ServerLevel level) {
            Vec3 at = npc.position();
            level.sendParticles(Objects.requireNonNull(ParticleTypes.PORTAL),
                    at.x, at.y + npc.getBbHeight() * 0.5D, at.z, count, 0.25D, 0.5D, 0.25D, 0.5D);
        }
    }

    /** 在 NPC 离开的位置播放，须在移动之前调用。 */
    public static void depart(CustomEntity npc) {
        if (npc.level() instanceof ServerLevel level) {
            Vec3 at = npc.position();
            // PORTAL 粒子会从偏移处飞回生成点，看起来像被吸入。
            level.sendParticles(Objects.requireNonNull(ParticleTypes.PORTAL),
                    at.x, at.y + npc.getBbHeight() * 0.5D, at.z, 16, 0.25D, 0.5D, 0.25D, 0.6D);
            column(level, npc, at, false);
            sound(LAST_DEPART, npc, level, at, 0.22F, 0.8F);
        }
    }

    /** 在 NPC 到达的位置播放，须在移动之后调用。 */
    public static void arrive(CustomEntity npc) {
        if (npc.level() instanceof ServerLevel level) {
            Vec3 at = npc.position();
            level.sendParticles(Objects.requireNonNull(ParticleTypes.REVERSE_PORTAL),
                    at.x, at.y + npc.getBbHeight() * 0.5D, at.z, 16, 0.2D, 0.45D, 0.2D, 0.06D);
            column(level, npc, at, true);
            arriveSound(npc);
        }
    }

    /** 一道光柱：count 为 0 时，三个偏移量直接作为粒子速度发送，用来告诉客户端方向和身高。 */
    private static void column(ServerLevel level, CustomEntity npc, Vec3 at, boolean arriving) {
        level.sendParticles(Objects.requireNonNull(ModParticles.TELEPORT.get()),
                at.x, at.y + 0.02D, at.z, 0, arriving ? 1.0D : 0.0D, npc.getBbHeight(), 0.0D, 1.0D);
    }

    /** 只有到达音效，供自带显现粒子的首次到岗使用。 */
    public static void arriveSound(CustomEntity npc) {
        if (npc.level() instanceof ServerLevel level) {
            sound(LAST_ARRIVE, npc, level, npc.position(), 0.28F, 1.25F);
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

    private static void sound(Map<ServerLevel, Played> last, CustomEntity npc, ServerLevel level, Vec3 at, float volume, float pitch) {
        Played before = last.get(level);
        if (before != null && !audible(level.getGameTime() - before.tick(), before.at().distanceTo(at))) {
            return;
        }
        last.put(level, new Played(level.getGameTime(), at));
        level.playSound(null, at.x, at.y + 1.0D, at.z, Objects.requireNonNull(SoundEvents.CHORUS_FRUIT_TELEPORT),
                SoundSource.NEUTRAL, volume, pitch + npc.getRandom().nextFloat() * 0.1F);
    }

    /** 距上一次播放的时间和距离是否足够；时间倒退（换存档、改时间）时视为足够。 */
    static boolean audible(long ticksSince, double distance) {
        return ticksSince < 0 || ticksSince >= SOUND_GAP_TICKS || distance >= SOUND_GAP_DISTANCE;
    }

    /** 本 tick 应发送的聚拢粒子数；0 表示不发送。 */
    static int gatherCount(int ticksLeft, int totalTicks) {
        if (ticksLeft <= 0 || totalTicks <= 0 || ticksLeft % GATHER_INTERVAL != 0) {
            return 0;
        }
        float done = 1.0F - Math.min(1.0F, (float) ticksLeft / totalTicks);
        return 1 + Math.round((GATHER_MAX_COUNT - 1) * done * done);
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
