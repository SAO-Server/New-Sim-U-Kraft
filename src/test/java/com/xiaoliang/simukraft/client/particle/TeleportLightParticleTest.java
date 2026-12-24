package com.xiaoliang.simukraft.client.particle;

import net.minecraft.client.ParticleStatus;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TeleportLightParticleTest {
    @Test
    void theRingRisesOnceFromFeetToHead() {
        for (boolean arriving : new boolean[] {true, false}) {
            assertEquals(0.0F, TeleportLightParticle.front(arriving, 0.0F));
            float previous = 0.0F;
            for (float ticks = 0.0F; ticks <= 12.0F; ticks += 0.25F) {
                float now = TeleportLightParticle.front(arriving, ticks);
                assertTrue(now >= previous && now <= 1.0F, "The light must not turn back");
                previous = now;
            }
            assertEquals(1.0F, previous);
        }
    }

    @Test
    void arrivingSettlesAndLeavingAccelerates() {
        assertTrue(TeleportLightParticle.front(true, 4.5F) > 0.45F, "Most of the body is there early");
        assertTrue(TeleportLightParticle.front(false, 3.0F) < 0.25F, "Leaving starts slowly");
    }

    @Test
    void aBeatIsShortAndEndsDark() {
        assertEquals(0.0F, TeleportLightParticle.beat(0.0F, 1.0F, 4.0F));
        assertEquals(1.0F, TeleportLightParticle.beat(1.0F, 1.0F, 4.0F), 1.0E-5F);
        assertTrue(TeleportLightParticle.beat(2.5F, 1.0F, 4.0F) < 0.6F);
        assertEquals(0.0F, TeleportLightParticle.beat(4.0F, 1.0F, 4.0F));
    }

    @Test
    void theLightNeedsNoRegisteredParticleType() {
        Path assets = Path.of("src/main/resources/assets/simukraft");
        assertTrue(Files.exists(assets.resolve("textures/effect/teleport_light.png")));
        assertFalse(Files.exists(assets.resolve("particles/teleport.json")), "A particle definition needs a registry entry, which keeps older clients out");
    }

    @Test
    void fewerMotesWithFewerParticlesOrLowerQuality() {
        assertEquals(16, TeleportLightParticle.motes(16, ParticleStatus.ALL, 2));
        assertEquals(8, TeleportLightParticle.motes(16, ParticleStatus.DECREASED, 2));
        assertEquals(8, TeleportLightParticle.motes(16, ParticleStatus.ALL, 1));
        assertEquals(1, TeleportLightParticle.motes(1, ParticleStatus.ALL, 1));
        assertEquals(0, TeleportLightParticle.motes(16, ParticleStatus.ALL, 0));
        assertEquals(0, TeleportLightParticle.motes(16, ParticleStatus.MINIMAL, 2));
    }
}
