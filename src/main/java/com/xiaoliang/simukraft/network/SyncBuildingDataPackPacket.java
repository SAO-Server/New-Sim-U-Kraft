package com.xiaoliang.simukraft.network;

import com.xiaoliang.simukraft.building.BuildingDataPack;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 同步服务器数据包覆盖的建筑配置。 */
public record SyncBuildingDataPackPacket(byte[] payload) {
    // 限制客户端接受的配置大小。
    public SyncBuildingDataPackPacket(FriendlyByteBuf buffer) {
        this(buffer.readByteArray(BuildingDataPack.maxSyncBytes()));
    }

    // 编码已校验的服务器配置快照。
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeByteArray(payload);
    }

    // 单人游戏的客户端已与整合服务器共享配置。
    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> this::applyClient));
        context.setPacketHandled(true);
    }

    private void applyClient() {
        if (Minecraft.getInstance().getSingleplayerServer() == null) {
            BuildingDataPack.acceptServerSnapshot(payload);
        }
    }
}
