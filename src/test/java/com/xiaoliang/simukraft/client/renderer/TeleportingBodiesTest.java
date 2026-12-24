package com.xiaoliang.simukraft.client.renderer;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TeleportingBodiesTest {
    private static TeleportingBodies.Body body(double distance, int age) {
        var body = new TeleportingBodies.Body((int) distance, null, new Vec3(distance, 0.0D, 0.0D));
        body.age = age;
        return body;
    }

    @Test
    void onlyTheNearestBodiesAreDetailed() {
        List<TeleportingBodies.Body> bodies = new ArrayList<>();
        for (int distance = 30; distance > 0; distance--) {
            bodies.add(body(distance, 0));
        }
        TeleportingBodies.choose(bodies, Vec3.ZERO, TeleportingBodies.DETAILED);
        for (var body : bodies) {
            assertEquals(body.at.x <= TeleportingBodies.DETAILED, body.detailed, "Distance " + body.at.x);
        }
    }

    @Test
    void aBodyKeepsItsPlaceUntilItIsDone() {
        var far = body(40.0D, 0);
        List<TeleportingBodies.Body> bodies = new ArrayList<>(List.of(far));
        TeleportingBodies.choose(bodies, Vec3.ZERO, 1);
        assertTrue(far.detailed);

        far.age = 3;
        var near = body(2.0D, 0);
        bodies.add(near);
        TeleportingBodies.choose(bodies, Vec3.ZERO, 1);
        assertTrue(far.detailed, "Changing it halfway would be visible");
        assertFalse(near.detailed);

        // 名额空出来以后，已经开始的身体也不再改。
        bodies.remove(far);
        near.age = 1;
        TeleportingBodies.choose(bodies, Vec3.ZERO, 1);
        assertFalse(near.detailed);
    }

    @Test
    void theLowestQualityHasNoDetailedBodies() {
        var body = body(1.0D, 0);
        TeleportingBodies.choose(List.of(body), Vec3.ZERO, 0);
        assertFalse(body.detailed);
    }
}
