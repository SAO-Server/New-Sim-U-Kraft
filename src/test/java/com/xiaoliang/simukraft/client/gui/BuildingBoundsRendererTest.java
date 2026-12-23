package com.xiaoliang.simukraft.client.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BuildingBoundsRendererTest {
    @Test
    void hatchingStaysOnTheFaceAndContinuesOnTheNextBlock() {
        double[][][] stripes = BuildingBoundsRenderer.hatchStripes(2, 0.13);
        assertEquals(4, stripes.length);
        for (double[][] stripe : stripes) {
            for (double[] corner : stripe) {
                assertTrue(corner[0] >= 0.0 && corner[0] <= 1.0 && corner[1] >= 0.0 && corner[1] <= 1.0, "Stripe leaves the block face");
            }
        }
        // 第 i 条带在左边缘的起点，应与第 i + 2 条带在右边缘的起点等高。
        for (int i = 0; i < 2; i++) {
            assertEquals(stripes[i][3][1], stripes[i + 2][0][1], 1.0E-9);
            assertEquals(stripes[i][2][1], stripes[i + 2][1][1], 1.0E-9);
        }
    }
}
