package com.xiaoliang.simukraft.network;

import com.xiaoliang.simukraft.client.network.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

public class SyncNPCNamePacket {
    private final UUID npcUuid;
    private final String newName;

    public SyncNPCNamePacket(UUID npcUuid, String newName) {
        this.npcUuid = npcUuid;
        this.newName = newName;
    }

    public static void encode(SyncNPCNamePacket packet, FriendlyByteBuf buffer) {
        buffer.writeUUID(Objects.requireNonNull(packet.npcUuid));
        buffer.writeUtf(Objects.requireNonNull(packet.newName), 32);
    }

    public static SyncNPCNamePacket decode(FriendlyByteBuf buffer) {
        UUID npcUuid = Objects.requireNonNull(buffer.readUUID());
        String newName = Objects.requireNonNull(buffer.readUtf(32));
        return new SyncNPCNamePacket(npcUuid, newName);
    }

    public static void handle(SyncNPCNamePacket packet, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleSyncNPCName(packet.npcUuid, packet.newName)
        ));
        ctx.get().setPacketHandled(true);
    }

    public UUID getNpcUuid() {
        return npcUuid;
    }

    public String getNewName() {
        return newName;
    }
}
