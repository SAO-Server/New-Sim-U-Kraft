package com.xiaoliang.simukraft.network;

import com.xiaoliang.simukraft.client.network.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

@SuppressWarnings("null")
public class NPCFamilyInfoResponsePacket {
    private final UUID npcUuid;
    private final String spouseName;
    private final String pregnancyStage;

    public NPCFamilyInfoResponsePacket(UUID npcUuid, String spouseName, String pregnancyStage) {
        this.npcUuid = npcUuid;
        this.spouseName = spouseName;
        this.pregnancyStage = pregnancyStage;
    }

    public NPCFamilyInfoResponsePacket(FriendlyByteBuf buf) {
        this.npcUuid = buf.readUUID();
        this.spouseName = buf.readUtf();
        this.pregnancyStage = buf.readUtf();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(npcUuid);
        buf.writeUtf(spouseName != null ? spouseName : "");
        buf.writeUtf(pregnancyStage != null ? pregnancyStage : "");
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleNPCFamilyInfoResponse(npcUuid, spouseName, pregnancyStage)
        ));
        ctx.get().setPacketHandled(true);
    }
}
