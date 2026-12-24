package com.xiaoliang.simukraft.client.renderer;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TeleportingBodiesTest {
    private static TeleportingBodies.Body body(double distance, int age) {
        var body = body((int) distance, true, distance, 0.0D);
        body.age = age;
        return body;
    }

    private static TeleportingBodies.Body body(int npcId, boolean arriving, double x, double z) {
        return new TeleportingBodies.Body(npcId, arriving, null, new Vec3(x, 0.0D, z), null);
    }

    /** 每排十人，从镜头前往远处排开。 */
    private static List<TeleportingBodies.Body> crowd(int count, double apart) {
        List<TeleportingBodies.Body> bodies = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            bodies.add(body(i, true, (i % 10) * apart, 5.0D + i / 10 * apart));
        }
        return bodies;
    }

    @Test
    void onlyTheNearestBodiesAreDetailed() {
        List<TeleportingBodies.Body> bodies = new ArrayList<>();
        for (int distance = 30; distance > 0; distance--) {
            bodies.add(body(distance, 0));
        }
        TeleportingBodies.settle(bodies, Vec3.ZERO, TeleportingBodies.DETAILED);
        for (var body : bodies) {
            assertEquals(body.at.x <= TeleportingBodies.DETAILED, body.detailed, "Distance " + body.at.x);
        }
    }

    @Test
    void aBodyKeepsItsPlaceUntilItIsDone() {
        var far = body(40.0D, 0);
        List<TeleportingBodies.Body> bodies = new ArrayList<>(List.of(far));
        TeleportingBodies.settle(bodies, Vec3.ZERO, 1);
        assertTrue(far.detailed);

        far.age = 3;
        var near = body(2.0D, 0);
        bodies.add(near);
        TeleportingBodies.settle(bodies, Vec3.ZERO, 1);
        assertTrue(far.detailed, "Changing it halfway would be visible");
        assertFalse(near.detailed);

        // 名额空出来以后，已经开始的身体也不再改。
        bodies.remove(far);
        near.age = 1;
        TeleportingBodies.settle(bodies, Vec3.ZERO, 1);
        assertFalse(near.detailed);
    }

    @Test
    void theLowestQualityHasNoDetailedBodies() {
        var body = body(1.0D, 0);
        TeleportingBodies.settle(List.of(body), Vec3.ZERO, 0);
        assertFalse(body.detailed);
    }

    @Test
    void aFewPeopleKeepTheirWholeLightAndStartAtOnce() {
        List<TeleportingBodies.Body> bodies = crowd(TeleportingBodies.FULL, 1.5D);
        TeleportingBodies.settle(bodies, Vec3.ZERO, TeleportingBodies.DETAILED);
        for (var body : bodies) {
            assertTrue(body.full);
            assertEquals(0, body.age);
        }
        assertNull(TeleportingBodies.crowd(bodies), "They have rings of their own");
    }

    @Test
    void inACrowdOnlyTheNearestKeepTheirWholeLight() {
        List<TeleportingBodies.Body> bodies = crowd(40, 1.5D);
        TeleportingBodies.settle(bodies, Vec3.ZERO, TeleportingBodies.DETAILED);
        double farthest = bodies.stream().filter(body -> body.full).mapToDouble(body -> body.at.length()).max().orElseThrow();
        assertEquals(TeleportingBodies.FULL, bodies.stream().filter(body -> body.full).count());
        Set<Integer> starts = new HashSet<>();
        for (var body : bodies) {
            if (body.full) {
                assertEquals(0, body.age);
            } else {
                assertTrue(body.at.length() >= farthest);
                assertTrue(body.age <= 0 && body.age >= -TeleportingBodies.STAGGER, "Waits " + -body.age);
                assertEquals(0.0F, body.shown(0.9F), "Nobody shows before the light has started");
                starts.add(body.age);
            }
        }
        assertTrue(starts.size() > TeleportingBodies.STAGGER / 2, "Spread over " + starts);
    }

    @Test
    void whoeverLeavesStaysUntilTheLightStarts() {
        List<TeleportingBodies.Body> bodies = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            bodies.add(body(i, false, i, 0.0D));
        }
        TeleportingBodies.settle(bodies, Vec3.ZERO, 0);
        for (var body : bodies) {
            for (; body.age < 0; body.age++) {
                assertEquals(1.0F, body.shown(0.9F));
            }
        }
    }

    @Test
    void bothPlacesOfOnePersonWaitEquallyLong() {
        List<TeleportingBodies.Body> bodies = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            bodies.add(body(i, false, 3.0D + i, 0.0D));
            bodies.add(body(i, true, 60.0D - i, 0.0D));
        }
        TeleportingBodies.settle(bodies, Vec3.ZERO, TeleportingBodies.DETAILED);
        for (int i = 0; i < bodies.size(); i += 2) {
            assertEquals(bodies.get(i).age, bodies.get(i + 1).age, "Person " + i / 2);
        }
    }

    @Test
    void aCrowdSharesOneRingAroundEveryone() {
        List<TeleportingBodies.Body> bodies = crowd(40, 1.5D);
        TeleportingBodies.settle(bodies, Vec3.ZERO, TeleportingBodies.DETAILED);
        var crowd = TeleportingBodies.crowd(bodies);
        assertNotNull(crowd);
        for (var body : bodies) {
            assertTrue(body.at.distanceTo(crowd.at()) < crowd.radius());
        }
        assertNull(TeleportingBodies.crowd(bodies), "One ring for one crowd");
    }

    @Test
    void peopleFarApartDoNotShareARing() {
        List<TeleportingBodies.Body> bodies = crowd(40, 9.0D);
        TeleportingBodies.settle(bodies, Vec3.ZERO, TeleportingBodies.DETAILED);
        assertNull(TeleportingBodies.crowd(bodies));
    }
}
