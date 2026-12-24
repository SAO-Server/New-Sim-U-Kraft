package com.xiaoliang.simukraft.network;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TeleportLightPacketTest {
    @Test
    void survivesTheWire() {
        TeleportLightPacket sent = new TeleportLightPacket(123456, TeleportLightPacket.ARRIVE, new Vec3(-1203.5D, 71.0D, 88.25D), 1.8F, 9);
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        TeleportLightPacket.encode(sent, buffer);
        assertEquals(sent, TeleportLightPacket.decode(buffer));
        assertEquals(0, buffer.readableBytes());
    }
}
