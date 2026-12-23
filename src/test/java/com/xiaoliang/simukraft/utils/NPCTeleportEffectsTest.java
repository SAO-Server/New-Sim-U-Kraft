package com.xiaoliang.simukraft.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NPCTeleportEffectsTest {
    @Test
    void afterglowFadesOutAndStaysWithinItsPacketBudget() {
        int packets = 0;
        int previous = Integer.MAX_VALUE;
        for (int ticksLeft = NPCTeleportEffects.AFTERGLOW_TICKS; ticksLeft >= 0; ticksLeft--) {
            int count = NPCTeleportEffects.afterglowCount(ticksLeft);
            if (count == 0) {
                continue;
            }
            packets++;
            assertTrue(count <= previous, "Particles must thin out over time, not surge");
            previous = count;
        }
        assertEquals(30, packets, "The six-second afterglow used to send 1800 packets per NPC");
        assertEquals(1, previous, "The last puff should be barely visible");
    }

    @Test
    void finishedOrUnsetTimerSendsNothing() {
        assertEquals(0, NPCTeleportEffects.afterglowCount(0));
        assertEquals(0, NPCTeleportEffects.afterglowCount(-1));
    }
}
