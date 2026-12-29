package com.xiaoliang.simukraft.utils;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class NPCDataManagerCacheTest {

    @AfterEach
    void tearDown() {
        NPCDataManager.resetCacheForTest(System.currentTimeMillis());
    }

    @Test
    void cleanExpiredCacheEvictsStaleNpcNamesWhileKeepingFreshEntries() {
        long t0 = 1_000_000L;
        NPCDataManager.resetCacheForTest(t0);

        UUID staleNpc = UUID.randomUUID();
        UUID freshNpc = UUID.randomUUID();

        NPCDataManager.updateNPCNameCache(staleNpc, "OldName", t0);

        // Periodic cleanups every 60s must not starve TTL eviction of older entries
        for (int minute = 1; minute <= 4; minute++) {
            NPCDataManager.cleanExpiredCache(t0 + minute * 60_000L);
            assertEquals("OldName", NPCDataManager.getCachedNPCName(staleNpc));
        }

        // Insert a fresh entry at minute 4
        NPCDataManager.updateNPCNameCache(freshNpc, "FreshName", t0 + 240_000L);

        // At 300_001ms (> 300_000ms TTL) and >= 60_000ms after minute 4 cleanup:
        NPCDataManager.cleanExpiredCache(t0 + 300_001L);

        assertNull(NPCDataManager.getCachedNPCName(staleNpc), "Expired NPC name entry should be evicted after TTL");
        assertEquals("FreshName", NPCDataManager.getCachedNPCName(freshNpc), "Fresh NPC name entry should remain cached");
    }
}
