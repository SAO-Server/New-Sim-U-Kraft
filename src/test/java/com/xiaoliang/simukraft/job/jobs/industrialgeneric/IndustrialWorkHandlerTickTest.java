package com.xiaoliang.simukraft.job.jobs.industrialgeneric;

import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IndustrialWorkHandlerTickTest {

    private static final ResourceKey<Level> OVERWORLD = createDimensionKey("overworld");
    private static final ResourceKey<Level> NETHER = createDimensionKey("the_nether");

    @SuppressWarnings("unchecked")
    private static ResourceKey<Level> createDimensionKey(String path) {
        try {
            Constructor<ResourceKey> ctor = ResourceKey.class.getDeclaredConstructor(
                    ResourceLocation.class, ResourceLocation.class
            );
            ctor.setAccessible(true);
            return (ResourceKey<Level>) ctor.newInstance(
                    new ResourceLocation("minecraft", "dimension"),
                    new ResourceLocation("minecraft", path)
            );
        } catch (Exception e) {
            throw new IllegalStateException("Failed to construct test dimension ResourceKey", e);
        }
    }

    @BeforeEach
    void setUp() {
        IndustrialWorkHandler.resetRuntimeState();
    }

    @AfterEach
    void tearDown() {
        IndustrialWorkHandler.resetRuntimeState();
    }

    @Test
    void tracksCheckCooldownIndependentlyPerDimension() {
        assertTrue(IndustrialWorkHandler.shouldRunCheck(OVERWORLD, 100L));
        // Another dimension at the exact same tick must not be starved by overworld's check
        assertTrue(IndustrialWorkHandler.shouldRunCheck(NETHER, 100L));

        // Within 20-tick interval, both are throttled independently
        assertFalse(IndustrialWorkHandler.shouldRunCheck(OVERWORLD, 119L));
        assertFalse(IndustrialWorkHandler.shouldRunCheck(NETHER, 119L));

        // At +20 ticks, each resumes independently
        assertTrue(IndustrialWorkHandler.shouldRunCheck(OVERWORLD, 120L));
        assertFalse(IndustrialWorkHandler.shouldRunCheck(NETHER, 119L));
        assertTrue(IndustrialWorkHandler.shouldRunCheck(NETHER, 120L));
    }

    @Test
    void recoversImmediatelyWhenTimeRollsBackSuchAsTimeSetZero() {
        assertTrue(IndustrialWorkHandler.shouldRunCheck(OVERWORLD, 50_000L));
        assertFalse(IndustrialWorkHandler.shouldRunCheck(OVERWORLD, 50_010L));

        // Simulate /time set 0 (negative delta)
        assertTrue(IndustrialWorkHandler.shouldRunCheck(OVERWORLD, 0L));
        assertFalse(IndustrialWorkHandler.shouldRunCheck(OVERWORLD, 10L));
        assertTrue(IndustrialWorkHandler.shouldRunCheck(OVERWORLD, 20L));
    }

    @Test
    void serverStopResetClearsPerDimensionTicksForNextWorld() {
        assertTrue(IndustrialWorkHandler.shouldRunCheck(OVERWORLD, 100_000L));
        IndustrialWorkHandler.onServerStopping();

        // New world starting at tick 0 must run immediately
        assertTrue(IndustrialWorkHandler.shouldRunCheck(OVERWORLD, 0L));
    }
}
