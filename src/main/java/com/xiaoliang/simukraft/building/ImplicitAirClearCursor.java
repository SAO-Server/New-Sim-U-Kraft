package com.xiaoliang.simukraft.building;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Set;
import java.util.function.Predicate;

/**
 * O(1)-memory lazy cursor for clearing non-air world obstacles at implicit air cells
 * when building from air-stripped NBT schematics.
 */
final class ImplicitAirClearCursor {
    record ClearTarget(@Nonnull BlockPos worldPos, @Nonnull BlockPos nbtPos) {
    }

    record PollResult(@Nullable ClearTarget target, boolean budgetExhausted) {
        static final PollResult NONE = new PollResult(null, false);
        static final PollResult BUDGET_EXHAUSTED = new PollResult(null, true);
    }

    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;
    @Nonnull
    private final BlockPos startPos;
    @Nonnull
    private final Direction facing;
    @Nonnull
    private final Set<BlockPos> occupiedPositions;
    private int currentY;
    private int nextX;
    private int nextZ;
    private boolean finished;

    ImplicitAirClearCursor(@Nonnull Vec3i size,
                           @Nonnull BlockPos startPos,
                           @Nonnull Direction facing,
                           @Nonnull Set<BlockPos> occupiedPositions) {
        this.sizeX = size.getX();
        this.sizeY = size.getY();
        this.sizeZ = size.getZ();
        this.startPos = startPos;
        this.facing = facing;
        this.occupiedPositions = occupiedPositions;
        this.finished = sizeX <= 0 || sizeY <= 0 || sizeZ <= 0;
    }

    @Nonnull
    static BlockPos rotatePosition(int x, int y, int z, @Nonnull Direction facing) {
        return switch (facing) {
            case EAST -> new BlockPos(-z, y, x);     // 顺时针90度
            case SOUTH -> new BlockPos(-x, y, -z);   // 180度
            case WEST -> new BlockPos(z, y, -x);     // 逆时针90度（顺时针270度）
            default -> new BlockPos(x, y, z);        // NORTH 默认朝向，不旋转
        };
    }

    int getMaxLayerY() {
        return sizeY - 1;
    }

    boolean isFinished() {
        return finished;
    }

    boolean hasPendingUpTo(int maxLayerY) {
        return !finished && currentY <= maxLayerY;
    }

    void markFinished() {
        this.finished = true;
        this.currentY = sizeY;
        this.nextX = 0;
        this.nextZ = 0;
    }

    void seekToLayer(int layerY) {
        int clampedY = Math.max(0, layerY);
        if (clampedY >= sizeY) {
            markFinished();
            return;
        }
        this.currentY = clampedY;
        this.nextX = 0;
        this.nextZ = 0;
        this.finished = false;
    }

    @Nonnull
    PollResult pollNext(int maxLayerY,
                        @Nonnull Predicate<BlockPos> isWorldPosLoaded,
                        @Nonnull Predicate<BlockPos> isWorldPosAir,
                        int maxScanSteps) {
        if (finished || maxLayerY < 0) {
            return PollResult.NONE;
        }
        int limitY = Math.min(maxLayerY, sizeY - 1);
        int budget = Math.max(1, maxScanSteps);
        int scanned = 0;

        while (!finished && currentY <= limitY) {
            int x = nextX;
            int y = currentY;
            int z = nextZ;
            advanceCoordinate();

            BlockPos rotated = rotatePosition(x, y, z, facing);
            BlockPos worldPos = startPos.offset(rotated);
            if (occupiedPositions.contains(worldPos)) {
                continue;
            }

            scanned++;
            if (isWorldPosLoaded.test(worldPos) && !isWorldPosAir.test(worldPos)) {
                return new PollResult(new ClearTarget(worldPos, new BlockPos(x, y, z)), false);
            }

            if (scanned >= budget) {
                return PollResult.BUDGET_EXHAUSTED;
            }
        }

        return PollResult.NONE;
    }

    private void advanceCoordinate() {
        nextX++;
        if (nextX >= sizeX) {
            nextX = 0;
            nextZ++;
            if (nextZ >= sizeZ) {
                nextZ = 0;
                currentY++;
                if (currentY >= sizeY) {
                    finished = true;
                }
            }
        }
    }
}
