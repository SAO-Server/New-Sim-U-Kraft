package com.xiaoliang.simukraft.building;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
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

class ConstructionTaskImplicitAirClearTest {

    @Test
    void clearsOnlyLoadedNonAirUnoccupiedObstaclesPerLayer() {
        BlockPos start = new BlockPos(10, 64, 20);
        Set<BlockPos> occupied = Set.of(
                new BlockPos(10, 64, 20), // nbt (0,0,0)
                new BlockPos(11, 65, 21)  // nbt (1,1,1)
        );
        Set<BlockPos> obstacles = new HashSet<>(Set.of(
                new BlockPos(10, 64, 20), // occupied -> must NOT clear
                new BlockPos(11, 64, 20), // layer 0 obstacle -> clear
                new BlockPos(10, 64, 21), // layer 0 unloaded -> skip
                new BlockPos(10, 65, 20)  // layer 1 obstacle -> clear only when layer 1 is allowed
        ));
        Set<BlockPos> unloaded = Set.of(new BlockPos(10, 64, 21));

        ImplicitAirClearCursor cursor = new ImplicitAirClearCursor(
                new Vec3i(2, 2, 2),
                start,
                Direction.NORTH,
                occupied
        );

        assertTrue(cursor.hasPendingUpTo(0));
        var first = cursor.pollNext(0, p -> !unloaded.contains(p), p -> !obstacles.contains(p), 64);
        assertNotNull(first.target());
        assertEquals(new BlockPos(11, 64, 20), first.target().worldPos());
        assertEquals(new BlockPos(1, 0, 0), first.target().nbtPos());

        // Even if the obstacle wasn't removed (e.g. blacklisted), cursor must not re-return it.
        var layer0Done = cursor.pollNext(0, p -> !unloaded.contains(p), p -> !obstacles.contains(p), 64);
        assertNull(layer0Done.target());
        assertFalse(layer0Done.budgetExhausted());
        assertFalse(cursor.hasPendingUpTo(0));
        assertFalse(cursor.isFinished());

        // Now allow layer 1 clearing.
        var second = cursor.pollNext(1, p -> !unloaded.contains(p), p -> !obstacles.contains(p), 64);
        assertNotNull(second.target());
        assertEquals(new BlockPos(10, 65, 20), second.target().worldPos());
        assertEquals(new BlockPos(0, 1, 0), second.target().nbtPos());

        var allDone = cursor.pollNext(1, p -> !unloaded.contains(p), p -> !obstacles.contains(p), 64);
        assertNull(allDone.target());
        assertFalse(allDone.budgetExhausted());
        assertTrue(cursor.isFinished());
    }

    @Test
    void respectsHorizontalRotationsIdenticallyToConstructionTask() {
        BlockPos start = new BlockPos(100, 70, 200);
        for (Direction facing : List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)) {
            BlockPos expectedWorldPos = start.offset(ImplicitAirClearCursor.rotatePosition(2, 0, 1, facing));
            ImplicitAirClearCursor cursor = new ImplicitAirClearCursor(
                    new Vec3i(3, 1, 2),
                    start,
                    facing,
                    Set.of()
            );

            var result = cursor.pollNext(0, p -> true, p -> !p.equals(expectedWorldPos), 64);
            assertNotNull(result.target(), "Expected obstacle for facing " + facing);
            assertEquals(expectedWorldPos, result.target().worldPos());
            assertEquals(new BlockPos(2, 0, 1), result.target().nbtPos());
        }
    }

    @Test
    void respectsScanBudgetAndResumesWithoutSkippingPositions() {
        BlockPos start = new BlockPos(0, 0, 0);
        BlockPos lastObstacle = new BlockPos(3, 0, 3);
        ImplicitAirClearCursor cursor = new ImplicitAirClearCursor(
                new Vec3i(4, 1, 4),
                start,
                Direction.NORTH,
                Set.of()
        );

        int exhaustedCalls = 0;
        List<BlockPos> cleared = new ArrayList<>();
        while (!cursor.isFinished()) {
            var res = cursor.pollNext(0, p -> true, p -> !p.equals(lastObstacle), 5);
            if (res.budgetExhausted()) {
                exhaustedCalls++;
            } else if (res.target() != null) {
                cleared.add(res.target().worldPos());
            }
        }

        assertEquals(3, exhaustedCalls);
        assertEquals(List.of(lastObstacle), cleared);
    }

    @Test
    void seekToLayerAndMarkFinishedSupportRestoreAndCancellation() {
        BlockPos start = new BlockPos(0, 64, 0);
        BlockPos layer0Obstacle = new BlockPos(0, 64, 0);
        BlockPos layer2Obstacle = new BlockPos(0, 66, 0);
        Set<BlockPos> obstacles = Set.of(layer0Obstacle, layer2Obstacle);

        ImplicitAirClearCursor cursor = new ImplicitAirClearCursor(
                new Vec3i(1, 3, 1),
                start,
                Direction.NORTH,
                Set.of()
        );

        cursor.seekToLayer(2);
        var res = cursor.pollNext(2, p -> true, p -> !obstacles.contains(p), 16);
        assertNotNull(res.target());
        assertEquals(layer2Obstacle, res.target().worldPos());

        cursor.seekToLayer(0);
        assertFalse(cursor.isFinished());
        cursor.markFinished();
        assertTrue(cursor.isFinished());
        assertFalse(cursor.hasPendingUpTo(2));
    }
}
