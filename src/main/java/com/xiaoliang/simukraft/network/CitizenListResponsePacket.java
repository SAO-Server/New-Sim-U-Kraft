package com.xiaoliang.simukraft.network;

import com.xiaoliang.simukraft.client.network.ClientPacketHandlers;
import com.xiaoliang.simukraft.utils.NPCDataManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 城市市民列表响应数据包
 */
@SuppressWarnings({"null", "unused"})
public record CitizenListResponsePacket(List<CitizenInfo> citizenInfos) {

    public CitizenListResponsePacket(FriendlyByteBuf buf) {
        this(createCitizenInfosFromBuffer(buf));
    }

    private static List<CitizenInfo> createCitizenInfosFromBuffer(FriendlyByteBuf buf) {
        int size = buf.readInt();
        List<CitizenInfo> infos = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            UUID uuid = buf.readUUID();
            String name = buf.readUtf();
            int npcId = buf.readInt();
            boolean hasResidence = buf.readBoolean();
            String job = buf.readUtf();
            String skinPath = buf.readUtf();
            int level = buf.readInt();
            int xp = buf.readInt();
            infos.add(new CitizenInfo(uuid, name, npcId, hasResidence, job, skinPath, level, xp));
        }
        return infos;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeInt(citizenInfos.size());
        for (CitizenInfo info : citizenInfos) {
            buf.writeUUID(info.uuid());
            buf.writeUtf(info.name());
            buf.writeInt(info.npcId());
            buf.writeBoolean(info.hasResidence());
            buf.writeUtf(info.job());
            buf.writeUtf(info.skinPath());
            buf.writeInt(info.level());
            buf.writeInt(info.xp());
        }
    }

    public static void handle(CitizenListResponsePacket packet, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleCitizenListResponse(packet.citizenInfos())
        ));
        context.setPacketHandled(true);
    }

    /**
     * 市民信息记录类
     */
    public record CitizenInfo(UUID uuid, String name, int npcId, boolean hasResidence, String job, String skinPath, int level, int xp) {
    }
}
