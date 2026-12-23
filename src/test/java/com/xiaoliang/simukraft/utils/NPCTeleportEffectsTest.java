package com.xiaoliang.simukraft.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
        assertEquals(10, packets, "The glow lasts a second and a half and stays cheap");
        assertEquals(1, previous, "The last puff should be barely visible");
    }

    @Test
    void gatheringOnlyGrowsTowardsDeparture() {
        int packets = 0;
        int previous = 0;
        for (int ticksLeft = 59; ticksLeft > 0; ticksLeft--) {
            int count = NPCTeleportEffects.gatherCount(ticksLeft, 60);
            if (count == 0) {
                continue;
            }
            packets++;
            assertTrue(count >= previous, "The warning must build up");
            previous = count;
        }
        assertEquals(14, packets);
        assertTrue(previous >= 8, "The last puff announces the jump");
    }

    @Test
    void finishedOrUnsetTimerSendsNothing() {
        assertEquals(0, NPCTeleportEffects.afterglowCount(0));
        assertEquals(0, NPCTeleportEffects.afterglowCount(-1));
        assertEquals(0, NPCTeleportEffects.gatherCount(0, 60));
        assertEquals(0, NPCTeleportEffects.gatherCount(-1, 60));
        assertEquals(0, NPCTeleportEffects.gatherCount(20, 0));
    }

    @Test
    void aWholeShiftTeleportingAtOnceIsHeardOncePerPlace() {
        assertFalse(NPCTeleportEffects.audible(0, 2.0D));
        assertFalse(NPCTeleportEffects.audible(NPCTeleportEffects.SOUND_GAP_TICKS - 1, 2.0D));
        assertTrue(NPCTeleportEffects.audible(NPCTeleportEffects.SOUND_GAP_TICKS, 2.0D));
        assertTrue(NPCTeleportEffects.audible(0, NPCTeleportEffects.SOUND_GAP_DISTANCE));
        assertTrue(NPCTeleportEffects.audible(-500, 0.0D), "A clock set back must not mute teleports");
    }
}
