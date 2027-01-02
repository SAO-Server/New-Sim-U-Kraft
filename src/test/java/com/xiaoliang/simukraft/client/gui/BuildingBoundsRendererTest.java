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

    @Test
    void edgeStripsHugTheOutsideOfTheirFace() {
        for (boolean alongV : new boolean[] {true, false}) {
            for (boolean far : new boolean[] {true, false}) {
                double[][] strip = BuildingBoundsRenderer.strip(alongV, far, 0.0, 0.25);
                int across = alongV ? 0 : 1;
                double border = far ? 1.0 : 0.0;
                assertEquals(border, strip[0][across], 1.0E-9);
                assertEquals(border, strip[1][across], 1.0E-9, "The bright end is the outer one");
                assertEquals(0.25, Math.abs(strip[2][across] - border), 1.0E-9);
                assertEquals(1.0, Math.abs(strip[0][1 - across] - strip[1][1 - across]), 1.0E-9, "Neighbouring strips must meet");
            }
        }
    }

    @Test
    void cornersSitAtTheEndOfTheirEdge() {
        for (boolean alongV : new boolean[] {true, false}) {
            for (boolean far : new boolean[] {true, false}) {
                for (boolean end : new boolean[] {true, false}) {
                    double[][] arm = BuildingBoundsRenderer.bracket(alongV, far, end, 0.1, 0.42);
                    int along = alongV ? 1 : 0;
                    double first = Math.min(arm[0][along], arm[1][along]);
                    double last = Math.max(arm[0][along], arm[1][along]);
                    assertEquals(end ? 1.0 : 0.0, end ? last : first, 1.0E-9, "The arm starts in the corner");
                    assertEquals(0.42, last - first, 1.0E-9);
                    assertEquals(far ? 1.0 : 0.0, arm[0][1 - along], 1.0E-9);
                }
            }
        }
    }

    @Test
    void outlineKeepsItsWeightFromAfar() {
        double close = BuildingBoundsRenderer.edgeWidth(2.0);
        assertEquals(close, BuildingBoundsRenderer.edgeWidth(6.0), 1.0E-9);
        assertTrue(BuildingBoundsRenderer.edgeWidth(40.0) > close * 2.0);
        assertEquals(BuildingBoundsRenderer.edgeWidth(200.0), BuildingBoundsRenderer.edgeWidth(400.0), 1.0E-9);
    }

    @Test
    void scanStartsBelowAndLeavesAGapBetweenPasses() {
        double lowest = 64.0;
        double highest = 70.0;
        double previous = BuildingBoundsRenderer.scanHeight(lowest, highest, 0.0);
        assertEquals(lowest, previous, 1.0E-9);
        boolean restarted = false;
        double peak = previous;
        for (double seconds = 0.05; seconds < 5.0; seconds += 0.05) {
            double now = BuildingBoundsRenderer.scanHeight(lowest, highest, seconds);
            assertTrue(now >= lowest);
            restarted |= now < previous;
            peak = Math.max(peak, now);
            previous = now;
        }
        assertTrue(restarted, "The scan repeats");
        assertTrue(peak > highest + 3.0, "The light has left the area before it starts again");
    }
}
