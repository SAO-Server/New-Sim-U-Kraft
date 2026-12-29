package com.xiaoliang.simukraft.network;

import com.xiaoliang.simukraft.client.network.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * NPC居住信息响应网络包（服务器 -> 客户端）
 */
@SuppressWarnings({"null", "unused"})
public class NPCResidenceResponsePacket {
    private final String npcName;
    private final boolean hasResidence;
    private final String position;

    public NPCResidenceResponsePacket(String npcName, boolean hasResidence, String position) {
        this.npcName = npcName;
        this.hasResidence = hasResidence;
        this.position = position;
    }

    public NPCResidenceResponsePacket(FriendlyByteBuf buf) {
        this.npcName = buf.readUtf();
        this.hasResidence = buf.readBoolean();
        this.position = buf.readUtf();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUtf(npcName);
        buf.writeBoolean(hasResidence);
        buf.writeUtf(position != null ? position : "");
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleNPCResidenceResponse(npcName, hasResidence, position)
        ));
        ctx.get().setPacketHandled(true);
    }

    public String getNpcName() {
        return npcName;
    }

    public boolean hasResidence() {
        return hasResidence;
    }

    public String getPosition() {
        return position;
    }
}
