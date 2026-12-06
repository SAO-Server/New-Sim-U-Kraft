package com.xiaoliang.simukraft.utils;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.xiaoliang.simukraft.config.ServerConfig;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NPCEntityLocatorTest {
    private static final UUID SHIMINGREN_UUID = UUID.fromString("d8c44ec4-1dc8-4832-b280-422db9386822");
    private static final BlockPos SHIMINGREN_POS = new BlockPos(-96, 64, 1840); // chunk (-6, 115)

    @BeforeEach
    void setUp() {
        NPCEntityLocator.clearRestoreAttemptHistory();
        configureForceLoadNpcChunks(false);
    }

    @AfterEach
    void tearDown() {
        NPCEntityLocator.clearRestoreAttemptHistory();
        ServerConfig.SPEC.setConfig(null);
        ServerConfig.clearCache();
    }

    @Test
    void shouldForceLoadNpcChunksFallsBackToFalseWhenConfigNotLoaded() {
        ServerConfig.SPEC.setConfig(null);
        ServerConfig.clearCache();

        assertFalse(ServerConfig.shouldForceLoadNpcChunks());
        assertFalse(NPCEntityLocator.isForceLoadNpcChunksEnabled());
    }

    @Test
    void findNpcAndTryRestoreNpcNeverForceOrBlockLoadChunksWhenDisabled() {
        RecordingChunkAccess chunkAccess = new RecordingChunkAccess();
        chunkAccess.hasChunk = false;
        chunkAccess.readyNonBlocking = false;
        Object entity = new Object();
        chunkAccess.entityToReturn = entity;

        RecordingRestoreBackend backend = new RecordingRestoreBackend(chunkAccess);

        assertNull(NPCEntityLocator.findNpc(backend, SHIMINGREN_UUID, SHIMINGREN_POS, true));
        assertNull(NPCEntityLocator.tryRestoreNpc(backend, SHIMINGREN_UUID, SHIMINGREN_POS));

        assertEquals(0, chunkAccess.setChunkForcedCalls);
        assertEquals(0, chunkAccess.loadChunkBlockingCalls);
        assertEquals(0, backend.locationResolutionCalls);
    }

    @Test
    void tryLoadNpcFromChunkSkipsUnloadedChunkWhenForceLoadDisabled() {
        RecordingChunkAccess chunkAccess = new RecordingChunkAccess();
        chunkAccess.hasChunk = false;
        chunkAccess.readyNonBlocking = false;
        chunkAccess.entityToReturn = new Object();

        Object result = NPCEntityLocator.tryLoadNpcFromChunk(
                chunkAccess,
                SHIMINGREN_POS,
                SHIMINGREN_UUID,
                "最后位置",
                false
        );

        assertNull(result);
        assertEquals(1, chunkAccess.hasChunkCalls);
        assertEquals(0, chunkAccess.readyNonBlockingCalls);
        assertEquals(0, chunkAccess.setChunkForcedCalls);
        assertEquals(0, chunkAccess.loadChunkBlockingCalls);
        assertEquals(0, chunkAccess.getAliveNpcCalls);
    }

    @Test
    void tryLoadNpcFromChunkSkipsPartiallyGeneratedChunkWithoutBlockingGetChunk() {
        RecordingChunkAccess chunkAccess = new RecordingChunkAccess();
        chunkAccess.hasChunk = true;
        chunkAccess.readyNonBlocking = false;
        chunkAccess.entityToReturn = new Object();

        Object result = NPCEntityLocator.tryLoadNpcFromChunk(
                chunkAccess,
                SHIMINGREN_POS,
                SHIMINGREN_UUID,
                "最后位置",
                false
        );

        assertNull(result);
        assertEquals(1, chunkAccess.hasChunkCalls);
        assertEquals(1, chunkAccess.readyNonBlockingCalls);
        assertEquals(0, chunkAccess.setChunkForcedCalls);
        assertEquals(0, chunkAccess.loadChunkBlockingCalls);
        assertEquals(0, chunkAccess.getAliveNpcCalls);
    }

    @Test
    void tryLoadNpcFromChunkReadsLoadedChunkEntityWithoutForcingOrBlocking() {
        RecordingChunkAccess chunkAccess = new RecordingChunkAccess();
        chunkAccess.hasChunk = true;
        chunkAccess.readyNonBlocking = true;
        Object expectedNpc = new Object();
        chunkAccess.entityToReturn = expectedNpc;

        Object result = NPCEntityLocator.tryLoadNpcFromChunk(
                chunkAccess,
                SHIMINGREN_POS,
                SHIMINGREN_UUID,
                "最后位置",
                false
        );

        assertSame(expectedNpc, result);
        assertEquals(1, chunkAccess.hasChunkCalls);
        assertEquals(1, chunkAccess.readyNonBlockingCalls);
        assertEquals(0, chunkAccess.setChunkForcedCalls);
        assertEquals(0, chunkAccess.loadChunkBlockingCalls);
        assertEquals(1, chunkAccess.getAliveNpcCalls);
    }

    @Test
    void tryRestoreNpcForceLoadsAndReleasesTemporaryForceWhenEnabled() {
        configureForceLoadNpcChunks(true);
        RecordingChunkAccess chunkAccess = new RecordingChunkAccess();
        chunkAccess.hasChunk = false;
        chunkAccess.readyNonBlocking = false;
        chunkAccess.forced = false;
        Object expectedNpc = new Object();
        chunkAccess.entityToReturn = expectedNpc;

        RecordingRestoreBackend backend = new RecordingRestoreBackend(chunkAccess);

        Object result = NPCEntityLocator.tryRestoreNpc(backend, SHIMINGREN_UUID, SHIMINGREN_POS);

        assertSame(expectedNpc, result);
        assertEquals(2, chunkAccess.setChunkForcedCalls);
        assertFalse(chunkAccess.lastForcedArg);
        assertFalse(chunkAccess.forced);
        assertEquals(1, chunkAccess.loadChunkBlockingCalls);
        assertEquals(1, chunkAccess.getAliveNpcCalls);
    }

    @Test
    void tryLoadNpcFromChunkReleasesTemporaryForceInFinallyEvenOnException() {
        RecordingChunkAccess chunkAccess = new RecordingChunkAccess();
        chunkAccess.hasChunk = false;
        chunkAccess.readyNonBlocking = false;
        chunkAccess.throwOnLoadBlocking = true;

        Object result = NPCEntityLocator.tryLoadNpcFromChunk(
                chunkAccess,
                SHIMINGREN_POS,
                SHIMINGREN_UUID,
                "最后位置",
                true
        );

        assertNull(result);
        assertEquals(2, chunkAccess.setChunkForcedCalls);
        assertFalse(chunkAccess.forced);
    }

    @Test
    void tryLoadNpcFromChunkDoesNotUnforcePreexistingForcedChunk() {
        RecordingChunkAccess chunkAccess = new RecordingChunkAccess();
        chunkAccess.hasChunk = false;
        chunkAccess.readyNonBlocking = false;
        chunkAccess.forced = true;
        Object expectedNpc = new Object();
        chunkAccess.entityToReturn = expectedNpc;

        Object result = NPCEntityLocator.tryLoadNpcFromChunk(
                chunkAccess,
                SHIMINGREN_POS,
                SHIMINGREN_UUID,
                "最后位置",
                true
        );

        assertSame(expectedNpc, result);
        assertEquals(0, chunkAccess.setChunkForcedCalls);
        assertTrue(chunkAccess.forced);
        assertEquals(1, chunkAccess.loadChunkBlockingCalls);
    }

    @Test
    void findNpcHonorsRetryCooldownWhenForceLoadEnabled() {
        configureForceLoadNpcChunks(true);
        RecordingChunkAccess chunkAccess = new RecordingChunkAccess();
        chunkAccess.hasChunk = true;
        chunkAccess.readyNonBlocking = true;
        chunkAccess.entityToReturn = null;

        RecordingRestoreBackend backend = new RecordingRestoreBackend(chunkAccess);
        backend.currentTick = 100L;

        assertNull(NPCEntityLocator.findNpc(backend, SHIMINGREN_UUID, SHIMINGREN_POS, true));
        assertEquals(3, backend.locationResolutionCalls);

        backend.currentTick = 120L;
        assertNull(NPCEntityLocator.findNpc(backend, SHIMINGREN_UUID, SHIMINGREN_POS, true));
        assertEquals(3, backend.locationResolutionCalls);

        backend.currentTick = 140L;
        assertNull(NPCEntityLocator.findNpc(backend, SHIMINGREN_UUID, SHIMINGREN_POS, true));
        assertEquals(6, backend.locationResolutionCalls);

        // 维度时间回退/世界切换时不应卡死在冷却期内
        backend.currentTick = 10L;
        assertNull(NPCEntityLocator.findNpc(backend, SHIMINGREN_UUID, SHIMINGREN_POS, true));
        assertEquals(9, backend.locationResolutionCalls);

        assertNull(NPCEntityLocator.findLoadedNpc(null, SHIMINGREN_UUID));
        assertNull(NPCEntityLocator.tryRestoreNpc(null, SHIMINGREN_UUID));
    }

    private static void configureForceLoadNpcChunks(boolean enabled) {
        CommentedConfig config = CommentedConfig.inMemory();
        ServerConfig.SPEC.correct(config);
        config.set("general.forceLoadNpcChunks", enabled);
        ServerConfig.SPEC.setConfig(config);
        ServerConfig.clearCache();
    }

    private static final class RecordingChunkAccess implements NPCEntityLocator.ChunkAccess<Object> {
        boolean hasChunk;
        boolean readyNonBlocking;
        boolean forced;
        boolean throwOnLoadBlocking;
        Object entityToReturn;

        int hasChunkCalls;
        int readyNonBlockingCalls;
        int setChunkForcedCalls;
        int loadChunkBlockingCalls;
        int getAliveNpcCalls;
        boolean lastForcedArg;

        @Override
        public boolean hasChunk(int chunkX, int chunkZ) {
            hasChunkCalls++;
            return hasChunk;
        }

        @Override
        public boolean isChunkReadyNonBlocking(int chunkX, int chunkZ) {
            readyNonBlockingCalls++;
            return readyNonBlocking;
        }

        @Override
        public boolean isChunkForced(int chunkX, int chunkZ) {
            return forced;
        }

        @Override
        public void setChunkForced(int chunkX, int chunkZ, boolean forced) {
            setChunkForcedCalls++;
            this.forced = forced;
            this.lastForcedArg = forced;
        }

        @Override
        public void loadChunkBlocking(int chunkX, int chunkZ) {
            loadChunkBlockingCalls++;
            if (throwOnLoadBlocking) {
                throw new IllegalStateException("simulated chunk load error");
            }
            hasChunk = true;
            readyNonBlocking = true;
        }

        @Override
        public Object getAliveNpc(UUID npcUuid) {
            getAliveNpcCalls++;
            return entityToReturn;
        }
    }

    private static final class RecordingRestoreBackend implements NPCEntityLocator.RestoreBackend<Object> {
        private final RecordingChunkAccess chunkAccess;
        long currentTick = 100L;
        Object loadedNpc;
        int locationResolutionCalls;

        RecordingRestoreBackend(RecordingChunkAccess chunkAccess) {
            this.chunkAccess = chunkAccess;
        }

        @Override
        public long getCurrentTick() {
            return currentTick;
        }

        @Override
        public Object findLoadedNpc(UUID npcUuid) {
            return loadedNpc;
        }

        @Override
        public NPCEntityLocator.ChunkTarget<Object> resolveLastKnownLocation(UUID npcUuid) {
            locationResolutionCalls++;
            return new NPCEntityLocator.ChunkTarget<>(chunkAccess, SHIMINGREN_POS, "最后位置");
        }

        @Override
        public NPCEntityLocator.ChunkTarget<Object> resolveResidenceLocation(UUID npcUuid) {
            locationResolutionCalls++;
            return new NPCEntityLocator.ChunkTarget<>(chunkAccess, SHIMINGREN_POS, "住宅位置");
        }

        @Override
        public NPCEntityLocator.ChunkTarget<Object> resolveFallbackLocation(BlockPos fallbackPos) {
            locationResolutionCalls++;
            return new NPCEntityLocator.ChunkTarget<>(chunkAccess, fallbackPos, "工作位置");
        }
    }
}
