package com.xiaoliang.simukraft.network;

import com.xiaoliang.simukraft.client.network.ClientPacketHandlers;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 控制盒信息响应网络包（服务器 -> 客户端）
 */
@SuppressWarnings("null")
public class ControlBoxInfoResponsePacket {
    private final BlockPos controlBoxPos;
    private final String buildingName;
    private final boolean homeTeleportToAbove;

    public ControlBoxInfoResponsePacket(BlockPos pos, String buildingName, boolean homeTeleportToAbove) {
        this.controlBoxPos = pos;
        this.buildingName = buildingName;
        this.homeTeleportToAbove = homeTeleportToAbove;
    }

    public ControlBoxInfoResponsePacket(FriendlyByteBuf buf) {
        this.controlBoxPos = buf.readBlockPos();
        this.buildingName = buf.readUtf();
        this.homeTeleportToAbove = buf.readBoolean();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(controlBoxPos);
        buf.writeUtf(buildingName != null ? buildingName : "");
        buf.writeBoolean(homeTeleportToAbove);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleControlBoxInfoResponse(controlBoxPos, buildingName, homeTeleportToAbove)
        ));
        ctx.get().setPacketHandled(true);
    }
}
