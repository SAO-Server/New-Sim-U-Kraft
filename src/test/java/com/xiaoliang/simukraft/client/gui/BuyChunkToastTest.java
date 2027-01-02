package com.xiaoliang.simukraft.client.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BuyChunkToastTest {
    @Test
    void widthFollowsTheTextWithinItsLimits() {
        assertEquals(200, BuyChunkToast.fitWidth(60, 400), "Short results keep the old size");
        assertEquals(250, BuyChunkToast.fitWidth(230, 400));
        assertEquals(280, BuyChunkToast.fitWidth(380, 400), "Longer text wraps instead");
        assertEquals(160, BuyChunkToast.fitWidth(380, 160), "Never wider than the map");
    }
}
