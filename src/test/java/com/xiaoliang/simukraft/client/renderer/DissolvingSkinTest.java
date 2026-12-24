package com.xiaoliang.simukraft.client.renderer;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DissolvingSkinTest {
    @Test
    void skinPixelsKnowHowHighTheySitOnTheBody() {
        assertEquals(31.5F, DissolvingSkin.heightOf(8, 8), "Top row of the face");
        assertEquals(24.5F, DissolvingSkin.heightOf(8, 15), "Chin");
        assertEquals(31.5F, DissolvingSkin.heightOf(40, 8), "The hat layer follows the head");
        assertEquals(23.5F, DissolvingSkin.heightOf(20, 20), "Collar");
        assertEquals(12.5F, DissolvingSkin.heightOf(20, 31), "Waist");
        assertEquals(23.5F, DissolvingSkin.heightOf(44, 20), "Right shoulder");
        assertEquals(23.5F, DissolvingSkin.heightOf(36, 52), "Left shoulder");
        assertEquals(11.5F, DissolvingSkin.heightOf(4, 20), "Right hip");
        assertEquals(0.5F, DissolvingSkin.heightOf(20, 63), "Left foot");
        assertEquals(0.5F, DissolvingSkin.heightOf(4, 47), "Right trouser leg");
    }

    @Test
    void nothingShowsAtTheStartAndEverythingIsDoneAtTheEnd() {
        for (int v = 0; v < 64; v++) {
            for (int u = 0; u < 64; u++) {
                float threshold = DissolvingSkin.threshold(u, v);
                assertTrue(DissolvingSkin.reach(0.0F) <= threshold);
                assertTrue(DissolvingSkin.reach(1.0F) - threshold >= DissolvingSkin.EDGE - 1.0E-4F, "The bright edge must have passed as well");
            }
        }
    }
}
