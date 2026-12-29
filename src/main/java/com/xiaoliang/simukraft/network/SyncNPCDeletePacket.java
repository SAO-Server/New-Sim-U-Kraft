package com.xiaoliang.simukraft.network;

import com.xiaoliang.simukraft.client.network.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

public class SyncNPCDeletePacket {
    private final UUID npcUuid;
    
    public SyncNPCDeletePacket(UUID npcUuid) {
        this.npcUuid = npcUuid;
    }
    
    public SyncNPCDeletePacket(FriendlyByteBuf buf) {
        this.npcUuid = Objects.requireNonNull(buf.readUUID());
    }
    
    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(Objects.requireNonNull(npcUuid));
    }
    
    public static void handle(SyncNPCDeletePacket packet, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleSyncNPCDelete(packet.npcUuid)
        ));
        ctx.get().setPacketHandled(true);
    }
    
    public UUID getNpcUuid() {
        return npcUuid;
    }
}
