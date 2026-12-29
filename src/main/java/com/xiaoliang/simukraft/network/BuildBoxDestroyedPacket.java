package com.xiaoliang.simukraft.network;

import com.xiaoliang.simukraft.client.network.ClientPacketHandlers;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 建筑盒被拆除的通知数据包
 * 服务器 -> 客户端
 * 当建筑盒被破坏时，通知所有客户端清除对应的雇佣数据
 */
@SuppressWarnings("null")
public class BuildBoxDestroyedPacket {
    private final BlockPos buildBoxPos;

    public BuildBoxDestroyedPacket(BlockPos pos) {
        this.buildBoxPos = pos;
    }

    public BuildBoxDestroyedPacket(FriendlyByteBuf buf) {
        this.buildBoxPos = buf.readBlockPos();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(buildBoxPos);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleBuildBoxDestroyed(buildBoxPos)
        ));
        ctx.get().setPacketHandled(true);
    }
}
