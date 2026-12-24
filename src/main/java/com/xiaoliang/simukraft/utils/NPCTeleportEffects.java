package com.xiaoliang.simukraft.utils;

import com.xiaoliang.simukraft.entity.CustomEntity;
import com.xiaoliang.simukraft.network.NetworkManager;
import com.xiaoliang.simukraft.network.TeleportLightPacket;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkDirection;

import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/**
 * NPC 传送的统一表现：出发前逐渐聚拢，离开时光绕着身体升起、把人带走，到达时人在光里自下而上成形，随后余光很快消失。
 * 画面由客户端自己画，这里每次只发一条很小的消息；对方没有这个频道（旧版本客户端）时，改发原版粒子，样子和以前一样。
 * 离开和到达各有一声很轻的定位音效；同一处短时间内只播放一次，避免整城上下班时叠成一片。
 */
public final class NPCTeleportEffects {
    /** 到达后余光的持续时间（tick）。 */
    public static final int AFTERGLOW_TICKS = 30;
    private static final int AFTERGLOW_INTERVAL = 3;
    private static final int AFTERGLOW_MAX_COUNT = 8;
    private static final int GATHER_INTERVAL = 4;
    private static final int GATHER_MAX_COUNT = 9;
    /** 多远以内的玩家会收到消息（格）。 */
    private static final double LIGHT_RANGE = 64.0D;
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
            light(level, npc, npc.position(), TeleportLightPacket.GATHER, count, player -> rain(level, player, npc.position(), GATHER_INTERVAL));
        }
    }

    /** 首次到岗：NPC 还没到，在 at 处聚拢 count 个光点，预告它会出现在哪里。 */
    public static void gatherHired(CustomEntity npc, Vec3 at, int count) {
        if (npc.level() instanceof ServerLevel level) {
            light(level, npc, at, TeleportLightPacket.GATHER, count, player -> {
                level.sendParticles(player, Objects.requireNonNull(ParticleTypes.DRAGON_BREATH), false, at.x, at.y + 0.15D, at.z, 12, 0.18D, 0.25D, 0.18D, 0.01D);
                level.sendParticles(player, Objects.requireNonNull(ParticleTypes.PORTAL), false, at.x, at.y + 0.3D, at.z, 6, 0.10D, 0.08D, 0.10D, 0.02D);
            });
        }
    }

    /** 在 NPC 离开的位置播放，须在移动之前调用。 */
    public static void depart(CustomEntity npc) {
        if (npc.level() instanceof ServerLevel level) {
            Vec3 at = npc.position();
            light(level, npc, at, TeleportLightPacket.DEPART, 0, player -> puff(level, player, at));
            sound(LAST_DEPART, npc, level, at, 0.22F, 0.8F);
        }
    }

    /** 在 NPC 到达的位置播放，须在移动之后调用。 */
    public static void arrive(CustomEntity npc) {
        if (npc.level() instanceof ServerLevel level) {
            Vec3 at = npc.position();
            light(level, npc, at, TeleportLightPacket.ARRIVE, 0, player -> puff(level, player, at));
            arriveSound(npc);
        }
    }

    /** 首次到岗的现身。 */
    public static void arriveHired(CustomEntity npc) {
        if (npc.level() instanceof ServerLevel level) {
            Vec3 at = npc.position();
            light(level, npc, at, TeleportLightPacket.ARRIVE, 0, player -> {
                level.sendParticles(player, Objects.requireNonNull(ParticleTypes.DRAGON_BREATH), false, at.x, at.y + 0.15D, at.z, 30, 0.45D, 0.55D, 0.45D, 0.05D);
                level.sendParticles(player, Objects.requireNonNull(ParticleTypes.PORTAL), false, at.x, at.y + 0.3D, at.z, 18, 0.30D, 0.30D, 0.30D, 0.08D);
            });
            arriveSound(npc);
        }
    }

    /** 给附近每名玩家发一条消息；连接里没有这个频道的玩家改用 vanilla 发原版粒子。 */
    private static void light(ServerLevel level, CustomEntity npc, Vec3 at, int kind, int motes, Consumer<ServerPlayer> vanilla) {
        TeleportLightPacket packet = new TeleportLightPacket(npc.getId(), kind, at, npc.getBbHeight(), motes);
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(at) > LIGHT_RANGE * LIGHT_RANGE) {
                continue;
            }
            Connection connection = player.connection.connection;
            if (NetworkManager.hasEffects(connection)) {
                NetworkManager.EFFECTS.sendTo(packet, connection, NetworkDirection.PLAY_TO_CLIENT);
            } else {
                vanilla.accept(player);
            }
        }
    }

    /** 原版粒子：离开和到达的一团，紫色光点加少许烟。 */
    private static void puff(ServerLevel level, ServerPlayer player, Vec3 at) {
        level.sendParticles(player, Objects.requireNonNull(ParticleTypes.PORTAL), false, at.x, at.y + 1.0D, at.z, 20, 0.5D, 0.5D, 0.5D, 0.1D);
        level.sendParticles(player, Objects.requireNonNull(ParticleTypes.LARGE_SMOKE), false, at.x, at.y + 0.5D, at.z, 4, 0.15D, 0.3D, 0.15D, 0.02D);
    }

    /** 原版粒子：全身落下的紫色光点，密度为每 tick 15 个，ticks 个 tick 的量合成一个包。 */
    private static void rain(ServerLevel level, ServerPlayer player, Vec3 at, int ticks) {
        level.sendParticles(player, Objects.requireNonNull(ParticleTypes.PORTAL), false, at.x, at.y + 1.25D, at.z, 15 * ticks, 0.23D, 0.7D, 0.23D, 0.1D);
    }

    private static void arriveSound(CustomEntity npc) {
        if (npc.level() instanceof ServerLevel level) {
            sound(LAST_ARRIVE, npc, level, npc.position(), 0.28F, 1.25F);
        }
    }

    /** 每 tick 调用；自行降低发送频率，并随剩余时间减少粒子。 */
    public static void afterglow(CustomEntity npc, int ticksLeft) {
        int count = afterglowCount(ticksLeft);
        if (count > 0 && npc.level() instanceof ServerLevel level) {
            light(level, npc, npc.position(), TeleportLightPacket.LINGER, count, player -> rain(level, player, npc.position(), AFTERGLOW_INTERVAL));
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
