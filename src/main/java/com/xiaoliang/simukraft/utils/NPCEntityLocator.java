package com.xiaoliang.simukraft.utils;

import com.mojang.logging.LogUtils;
import com.xiaoliang.simukraft.config.ServerConfig;
import com.xiaoliang.simukraft.entity.CustomEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 统一定位和恢复 NPC 实体。
 * 优先返回已加载实体；仅在显式开启 {@code forceLoadNpcChunks} 时短时强载目标区块恢复实体，
 * 避免关闭强制加载时在主线程同步阻塞等待区块生成导致 Watchdog 超时。
 */
@SuppressWarnings("null")
public final class NPCEntityLocator {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final long RESTORE_RETRY_INTERVAL_TICKS = 40L;
    private static final ConcurrentMap<UUID, Long> LAST_RESTORE_ATTEMPT_TICKS = new ConcurrentHashMap<>();

    private NPCEntityLocator() {
    }

    @Nullable
    public static CustomEntity findLoadedNpc(MinecraftServer server, UUID npcUuid) {
        if (server == null || npcUuid == null) {
            return null;
        }

        for (ServerLevel level : server.getAllLevels()) {
            var entity = level.getEntity(npcUuid);
            if (entity instanceof CustomEntity npc && npc.isAlive() && !npc.isRemoved()) {
                return npc;
            }
        }
        return null;
    }

    @Nullable
    public static CustomEntity findNpc(MinecraftServer server, UUID npcUuid, boolean restoreIfMissing) {
        return findNpc(server, npcUuid, null, restoreIfMissing);
    }

    @Nullable
    public static CustomEntity findNpc(MinecraftServer server, UUID npcUuid, @Nullable BlockPos fallbackPos, boolean restoreIfMissing) {
        CustomEntity loadedNpc = findLoadedNpc(server, npcUuid);
        if (loadedNpc != null || !restoreIfMissing || server == null || npcUuid == null) {
            return loadedNpc;
        }
        if (!isForceLoadNpcChunksEnabled()) {
            return null;
        }
        if (!shouldAttemptRestore(getCurrentTick(server), npcUuid)) {
            return null;
        }
        return tryRestoreNpc(serverBackend(server), npcUuid, fallbackPos);
    }

    @Nullable
    public static CustomEntity tryRestoreNpc(MinecraftServer server, UUID npcUuid) {
        return tryRestoreNpc(server, npcUuid, null);
    }

    @Nullable
    public static CustomEntity tryRestoreNpc(MinecraftServer server, UUID npcUuid, @Nullable BlockPos fallbackPos) {
        if (server == null || npcUuid == null) {
            return null;
        }
        CustomEntity loadedNpc = findLoadedNpc(server, npcUuid);
        if (loadedNpc != null) {
            return loadedNpc;
        }
        LAST_RESTORE_ATTEMPT_TICKS.put(npcUuid, getCurrentTick(server));
        if (!isForceLoadNpcChunksEnabled()) {
            return null;
        }
        return tryRestoreNpc(serverBackend(server), npcUuid, fallbackPos);
    }

    public static void clearRestoreAttemptHistory() {
        LAST_RESTORE_ATTEMPT_TICKS.clear();
    }

    @Nullable
    static <T> T findNpc(@Nullable RestoreBackend<T> backend,
                         @Nullable UUID npcUuid,
                         @Nullable BlockPos fallbackPos,
                         boolean restoreIfMissing) {
        if (backend == null || npcUuid == null) {
            return null;
        }
        T loadedNpc = backend.findLoadedNpc(npcUuid);
        if (loadedNpc != null || !restoreIfMissing) {
            return loadedNpc;
        }
        if (!isForceLoadNpcChunksEnabled()) {
            return null;
        }
        if (!shouldAttemptRestore(backend.getCurrentTick(), npcUuid)) {
            return null;
        }
        return tryRestoreNpc(backend, npcUuid, fallbackPos);
    }

    @Nullable
    static <T> T tryRestoreNpc(@Nullable RestoreBackend<T> backend,
                               @Nullable UUID npcUuid,
                               @Nullable BlockPos fallbackPos) {
        if (backend == null || npcUuid == null) {
            return null;
        }

        T loadedNpc = backend.findLoadedNpc(npcUuid);
        if (loadedNpc != null) {
            return loadedNpc;
        }

        LAST_RESTORE_ATTEMPT_TICKS.put(npcUuid, backend.getCurrentTick());
        if (!isForceLoadNpcChunksEnabled()) {
            return null;
        }

        T restored = tryLoadTarget(backend.resolveLastKnownLocation(npcUuid), npcUuid, true);
        if (restored != null) {
            return restored;
        }

        restored = tryLoadTarget(backend.resolveResidenceLocation(npcUuid), npcUuid, true);
        if (restored != null) {
            return restored;
        }

        if (fallbackPos != null) {
            restored = tryLoadTarget(backend.resolveFallbackLocation(fallbackPos), npcUuid, true);
            if (restored != null) {
                return restored;
            }
        }

        return null;
    }

    @Nullable
    static <T> T tryLoadNpcFromChunk(@Nullable ChunkAccess<T> chunkAccess,
                                     @Nullable BlockPos blockPos,
                                     @Nullable UUID npcUuid,
                                     String reason,
                                     boolean allowForceChunkLoad) {
        if (chunkAccess == null || blockPos == null || npcUuid == null) {
            return null;
        }

        ChunkPos chunkPos = new ChunkPos(blockPos);
        boolean forcedChunk = false;
        try {
            if (!allowForceChunkLoad) {
                // 未开启 forceLoadNpcChunks 时严禁强载或阻塞读取，仅从已完整加载的区块查找实体。
                if (!chunkAccess.hasChunk(chunkPos.x, chunkPos.z)
                        || !chunkAccess.isChunkReadyNonBlocking(chunkPos.x, chunkPos.z)) {
                    return null;
                }
                T npc = chunkAccess.getAliveNpc(npcUuid);
                if (npc != null && LOGGER.isDebugEnabled()) {
                    LOGGER.debug("[NPCEntityLocator] 已从已加载区块按{}定位NPC实体 uuid={}, pos={}", reason, npcUuid, blockPos);
                }
                return npc;
            }

            if (!chunkAccess.hasChunk(chunkPos.x, chunkPos.z) && !chunkAccess.isChunkForced(chunkPos.x, chunkPos.z)) {
                chunkAccess.setChunkForced(chunkPos.x, chunkPos.z, true);
                forcedChunk = true;
            }
            if (!chunkAccess.isChunkReadyNonBlocking(chunkPos.x, chunkPos.z)) {
                chunkAccess.loadChunkBlocking(chunkPos.x, chunkPos.z);
            }

            T npc = chunkAccess.getAliveNpc(npcUuid);
            if (npc != null) {
                if (LOGGER.isDebugEnabled()) {
                    LOGGER.debug("[NPCEntityLocator] 已按{}恢复NPC实体 uuid={}, pos={}", reason, npcUuid, blockPos);
                }
                return npc;
            }
        } catch (Exception e) {
            LOGGER.error("[NPCEntityLocator] 按{}恢复NPC实体失败 uuid={}, pos={}", reason, npcUuid, blockPos, e);
        } finally {
            if (forcedChunk) {
                chunkAccess.setChunkForced(chunkPos.x, chunkPos.z, false);
            }
        }
        return null;
    }

    @Nullable
    private static <T> T tryLoadTarget(@Nullable ChunkTarget<T> target, UUID npcUuid, boolean allowForceChunkLoad) {
        if (target == null) {
            return null;
        }
        return tryLoadNpcFromChunk(target.chunkAccess(), target.blockPos(), npcUuid, target.reason(), allowForceChunkLoad);
    }

    static boolean isForceLoadNpcChunksEnabled() {
        return ServerConfig.shouldForceLoadNpcChunks();
    }

    private static boolean shouldAttemptRestore(long currentTick, UUID npcUuid) {
        Long lastTick = LAST_RESTORE_ATTEMPT_TICKS.get(npcUuid);
        return lastTick == null
                || currentTick < 0L
                || currentTick < lastTick
                || currentTick - lastTick >= RESTORE_RETRY_INTERVAL_TICKS;
    }

    private static long getCurrentTick(MinecraftServer server) {
        if (server == null) {
            return -1L;
        }
        ServerLevel overworld = server.overworld();
        return overworld != null ? overworld.getGameTime() : -1L;
    }

    private static RestoreBackend<CustomEntity> serverBackend(MinecraftServer server) {
        return new RestoreBackend<>() {
            @Override
            public long getCurrentTick() {
                return NPCEntityLocator.getCurrentTick(server);
            }

            @Override
            @Nullable
            public CustomEntity findLoadedNpc(UUID npcUuid) {
                return NPCEntityLocator.findLoadedNpc(server, npcUuid);
            }

            @Override
            @Nullable
            public ChunkTarget<CustomEntity> resolveLastKnownLocation(UUID npcUuid) {
                NPCDataManager.NPCLastKnownLocation lastKnownLocation = NPCDataManager.getNPCLastKnownLocation(server, npcUuid);
                if (lastKnownLocation == null) {
                    return null;
                }
                ResourceLocation dimensionId = ResourceLocation.tryParse(lastKnownLocation.dimensionId());
                if (dimensionId == null) {
                    return null;
                }
                ServerLevel sourceLevel = server.getLevel(ResourceKey.create(Objects.requireNonNull(Registries.DIMENSION), dimensionId));
                return sourceLevel != null
                        ? new ChunkTarget<>(serverLevelChunkAccess(sourceLevel), lastKnownLocation.blockPos(), "最后位置")
                        : null;
            }

            @Override
            @Nullable
            public ChunkTarget<CustomEntity> resolveResidenceLocation(UUID npcUuid) {
                BlockPos residencePos = ResidentManager.getNPCResidenceControlBoxPos(server, npcUuid);
                ServerLevel overworld = server.overworld();
                return residencePos != null && overworld != null
                        ? new ChunkTarget<>(serverLevelChunkAccess(overworld), residencePos, "住宅位置")
                        : null;
            }

            @Override
            @Nullable
            public ChunkTarget<CustomEntity> resolveFallbackLocation(BlockPos fallbackPos) {
                ServerLevel overworld = server.overworld();
                return fallbackPos != null && overworld != null
                        ? new ChunkTarget<>(serverLevelChunkAccess(overworld), fallbackPos, "工作位置")
                        : null;
            }
        };
    }

    private static ChunkAccess<CustomEntity> serverLevelChunkAccess(ServerLevel level) {
        return new ChunkAccess<>() {
            @Override
            public boolean hasChunk(int chunkX, int chunkZ) {
                return level.hasChunk(chunkX, chunkZ);
            }

            @Override
            public boolean isChunkReadyNonBlocking(int chunkX, int chunkZ) {
                return level.getChunkSource() != null && level.getChunkSource().getChunkNow(chunkX, chunkZ) != null;
            }

            @Override
            public boolean isChunkForced(int chunkX, int chunkZ) {
                return level.getForcedChunks().contains(ChunkPos.asLong(chunkX, chunkZ));
            }

            @Override
            public void setChunkForced(int chunkX, int chunkZ, boolean forced) {
                level.setChunkForced(chunkX, chunkZ, forced);
            }

            @Override
            public void loadChunkBlocking(int chunkX, int chunkZ) {
                level.getChunk(chunkX, chunkZ);
            }

            @Override
            @Nullable
            public CustomEntity getAliveNpc(UUID npcUuid) {
                var entity = level.getEntity(npcUuid);
                if (entity instanceof CustomEntity npc && npc.isAlive() && !npc.isRemoved()) {
                    return npc;
                }
                return null;
            }
        };
    }

    interface ChunkAccess<T> {
        boolean hasChunk(int chunkX, int chunkZ);

        boolean isChunkReadyNonBlocking(int chunkX, int chunkZ);

        boolean isChunkForced(int chunkX, int chunkZ);

        void setChunkForced(int chunkX, int chunkZ, boolean forced);

        void loadChunkBlocking(int chunkX, int chunkZ);

        @Nullable
        T getAliveNpc(UUID npcUuid);
    }

    interface RestoreBackend<T> {
        long getCurrentTick();

        @Nullable
        T findLoadedNpc(UUID npcUuid);

        @Nullable
        ChunkTarget<T> resolveLastKnownLocation(UUID npcUuid);

        @Nullable
        ChunkTarget<T> resolveResidenceLocation(UUID npcUuid);

        @Nullable
        ChunkTarget<T> resolveFallbackLocation(BlockPos fallbackPos);
    }

    record ChunkTarget<T>(ChunkAccess<T> chunkAccess, BlockPos blockPos, String reason) {
    }
}
