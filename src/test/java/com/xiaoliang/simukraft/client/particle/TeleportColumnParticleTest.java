package com.xiaoliang.simukraft.client.particle;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TeleportColumnParticleTest {
    @Test
    void departingLightCollapsesAndIsPulledUp() {
        for (float progress = 0.1F; progress <= 1.0F; progress += 0.1F) {
            assertTrue(TeleportColumnParticle.halfWidth(false, progress) < TeleportColumnParticle.halfWidth(false, progress - 0.1F));
            assertTrue(TeleportColumnParticle.stretch(false, progress) > TeleportColumnParticle.stretch(false, progress - 0.1F));
        }
        assertTrue(TeleportColumnParticle.halfWidth(false, 1.0F) < 0.05F, "The column must close, not be cut off");
    }

    @Test
    void arrivingLightDropsAndOpensAtOnce() {
        assertTrue(TeleportColumnParticle.halfWidth(true, 0.0F) < 0.1F);
        assertTrue(TeleportColumnParticle.halfWidth(true, 0.15F) > 0.5F, "Fast attack");
        assertEquals(TeleportColumnParticle.halfWidth(true, 0.3F), TeleportColumnParticle.halfWidth(true, 1.0F), 1.0E-5F);
        assertTrue(TeleportColumnParticle.stretch(true, 0.0F) > 2.0F * TeleportColumnParticle.stretch(true, 1.0F));
    }

    @Test
    void theCitizenFormsOnlyOnceTheLightIsOpen() {
        assertEquals(0.0F, TeleportColumnParticle.formed(0.0F));
        assertEquals(0.0F, TeleportColumnParticle.formed(2.0F), "Hidden until the light has opened");
        assertTrue(TeleportColumnParticle.formed(3.5F) > 0.4F);
        assertEquals(1.0F, TeleportColumnParticle.formed(7.0F));
        assertEquals(1.0F, TeleportColumnParticle.formed(0.0D, 0.0D, 0.0D, 0.0F), "Citizens nobody teleported are untouched");
    }

    @Test
    void everyFrameOfTheColumnExists() throws Exception {
        Path assets = Path.of("src/main/resources/assets/simukraft");
        String listed = Files.readString(assets.resolve("particles/teleport.json"));
        for (int frame = 0; frame < 12; frame++) {
            assertTrue(listed.contains("\"simukraft:teleport_" + frame + "\""));
            assertTrue(Files.exists(assets.resolve("textures/particle/teleport_" + frame + ".png")));
        }
        assertTrue(listed.indexOf("teleport_11\"") < listed.indexOf("teleport_ring\"") && listed.indexOf("teleport_ring\"") < listed.indexOf("teleport_mote\""), "The ring and the mote are picked by position");
        assertTrue(Files.exists(assets.resolve("textures/particle/teleport_ring.png")) && Files.exists(assets.resolve("textures/particle/teleport_mote.png")));
    }
}
