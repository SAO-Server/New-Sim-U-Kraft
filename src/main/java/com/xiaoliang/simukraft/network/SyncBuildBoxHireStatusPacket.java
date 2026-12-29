package com.xiaoliang.simukraft.network;

import com.xiaoliang.simukraft.client.network.ClientPacketHandlers;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 同步建筑盒雇佣状态的网络包
 * 服务器 -> 客户端
 * 用于服务器重启后同步雇佣数据给客户端
 */
public class SyncBuildBoxHireStatusPacket {
    private final BlockPos buildBoxPos;
    private final UUID builderUuid;  // null表示没有雇佣建筑师
    private final UUID plannerUuid;  // null表示没有雇佣规划师
    private final String builderName;
    private final String plannerName;

    public SyncBuildBoxHireStatusPacket(BlockPos pos, UUID builderUuid, UUID plannerUuid, 
                                        String builderName, String plannerName) {
        this.buildBoxPos = pos;
        this.builderUuid = builderUuid;
        this.plannerUuid = plannerUuid;
        this.builderName = builderName;
        this.plannerName = plannerName;
    }

    public SyncBuildBoxHireStatusPacket(FriendlyByteBuf buf) {
        this.buildBoxPos = Objects.requireNonNull(buf.readBlockPos());
        this.builderUuid = buf.readBoolean() ? Objects.requireNonNull(buf.readUUID()) : null;
        this.plannerUuid = buf.readBoolean() ? Objects.requireNonNull(buf.readUUID()) : null;
        this.builderName = Objects.requireNonNull(buf.readUtf());
        this.plannerName = Objects.requireNonNull(buf.readUtf());
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(Objects.requireNonNull(buildBoxPos));
        buf.writeBoolean(builderUuid != null);
        if (builderUuid != null) {
            buf.writeUUID(builderUuid);
        }
        buf.writeBoolean(plannerUuid != null);
        if (plannerUuid != null) {
            buf.writeUUID(plannerUuid);
        }
        buf.writeUtf(builderName != null ? builderName : "");
        buf.writeUtf(plannerName != null ? plannerName : "");
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleSyncBuildBoxHireStatus(buildBoxPos, builderUuid, plannerUuid)
        ));
        ctx.get().setPacketHandled(true);
    }

    public BlockPos getBuildBoxPos() {
        return buildBoxPos;
    }
}
